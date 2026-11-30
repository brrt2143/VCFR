"""Extract EPUB paragraphs into a private paragraph index; never bypasses DRM."""

import argparse
import json
import posixpath
import re
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path
from urllib.parse import quote, unquote, urlsplit


def local_tag(element):
    return element.tag.rsplit("}", 1)[-1]


def own_text(element):
    """Avoid duplicating nested block paragraphs in unusual but parseable XHTML."""
    value = element.text or ""
    for child in element:
        if local_tag(child) not in {"p", "div", "h1", "h2", "h3"}:
            value += "".join(child.itertext())
        value += child.tail or ""
    return " ".join(value.split())


def spine_items(archive):
    root = ET.fromstring(archive.read("META-INF/container.xml"))
    package_path = next(
        e.attrib["full-path"] for e in root.iter() if local_tag(e) == "rootfile"
    )
    package = ET.fromstring(archive.read(package_path))
    manifest = {
        e.attrib["id"]: e.attrib["href"]
        for e in package.iter()
        if local_tag(e) == "item"
    }
    return [
        posixpath.normpath(
            posixpath.join(
                posixpath.dirname(package_path),
                unquote(manifest[e.attrib["idref"]].split("#")[0]),
            )
        )
        for e in package.iter()
        if local_tag(e) == "itemref"
    ]


EPUB_TYPE = "{http://www.idpf.org/2007/ops}type"
XML_ID = "{http://www.w3.org/XML/1998/namespace}id"
NOTE_TYPES = {"footnote", "endnote", "doc-footnote", "doc-endnote"}
REF_TYPES = {"noteref", "doc-noteref", "fnanchor", "footnoteref", "footnote-ref"}
BACK_TYPES = {"backlink", "doc-backlink"}


def types(element):
    return set(" ".join(element.get(key, "") for key in (EPUB_TYPE, "role", "class")).lower().split())


def element_id(element):
    return element.get("id") or element.get(XML_ID) or element.get("name")


def local_target(path, anchor):
    """Resolve archive members only. EPUB fragments never require network access."""
    href = anchor.get("href", "")
    if "#" not in href:
        return None
    try:
        url = urlsplit(href)
    except ValueError:
        return None
    relative = unquote(url.path)
    if url.scheme or url.netloc or url.query or relative.startswith("/") or not url.fragment:
        return None
    target = posixpath.normpath(posixpath.join(posixpath.dirname(path), relative)) if relative else path
    if target == ".." or target.startswith("../"):
        return None
    return target, unquote(url.fragment)


def note_container(node, parents):
    # EPUB2 destinations can be an inline anchor at the start of a note.
    while local_tag(node) in {"a", "span", "sup"} and node in parents:
        parent = parents[node]
        if local_tag(parent) not in {"p", "li", "aside", "span", "sup"}:
            break
        node = parent
    return node


def epub2_targets(documents, links, parents):
    """Infer untyped notes only from a superscript marker and a local round trip."""
    fragments = {(path, element_id(node)): node for path, root in documents.items()
                 for node in root.iter() if element_id(node)}
    candidates = {}
    for path, link, target in links:
        if target not in fragments:
            continue
        parent = parents.get(link)
        has_sup = ((parent is not None and local_tag(parent) == "sup")
                   or any(local_tag(child) == "sup" for child in link))
        if not has_sup or not re.fullmatch(r"\s*[\[(]?(?:\d+|[ivxlcdm]+|[*†‡§]+)[\])]?[.]?\s*",
                                            "".join(link.itertext()), re.I):
            continue
        body = note_container(fragments[target], parents)
        source = note_container(link, parents)
        if source is body or local_tag(body) not in {"p", "aside", "li"}:
            continue
        # The marker itself, its superscript or its paragraph can name the
        # return location. Ordinary reciprocal prose links remain untouched.
        sources = {(path, element_id(el)) for el in (link, parent, source)
                   if el is not None and element_id(el)}
        for backlink in body.iter():
            if local_tag(backlink) == "a" and local_target(target[0], backlink) in sources:
                candidates[link] = (target, backlink)
                break
    # If both ends meet exactly the same evidence there is no reliable way to
    # decide which is the reference. Leave both readable as ordinary text.
    return {target for target, backlink in candidates.values() if backlink not in candidates}


class NoteIndex:
    def __init__(self, archive, paths):
        self.documents = {path: ET.fromstring(archive.read(path)) for path in paths}
        # Notes can be in a different XHTML document outside the spine.
        extra = set()
        members = set(archive.namelist())
        for path, root in self.documents.items():
            for link in root.iter():
                target = local_target(path, link)
                if (target and target[0] in members and target[0] not in self.documents
                        and (target[0].lower().endswith((".xhtml", ".html", ".htm"))
                             or types(link) & REF_TYPES)):
                    extra.add(target[0])
        for path in sorted(extra):
            try:
                self.documents[path] = ET.fromstring(archive.read(path))
            except ET.ParseError:
                continue

        self.blocks = set()
        self.target_ids = {}
        self.reference_anchors = set()
        parents = {child: parent for root in self.documents.values()
                   for parent in root.iter() for child in parent}
        links = [(path, node, local_target(path, node))
                 for path, root in self.documents.items() for node in root.iter()
                 if local_tag(node) == "a"]
        explicit = {target for _, node, target in links if target and
                    (types(node) & REF_TYPES or
                     (node in parents and types(parents[node]) & REF_TYPES))}
        explicit.update(epub2_targets(self.documents, links, parents))
        note_bodies = {}
        for path, root in self.documents.items():
            self.index_document(path, root, parents, explicit, note_bodies)
        for path, node, target in links:
            if target in self.target_ids:
                for anchor in (node, parents.get(node), note_container(node, parents)):
                    if anchor is not None and element_id(anchor):
                        self.reference_anchors.add((path, element_id(anchor)))
        self.footnotes = {key: self.note_text(path, owner)
                          for key, (path, owner) in note_bodies.items()}

    def index_document(self, path, root, parents, explicit, note_bodies):
        # Multiple fragment identifiers inside the same note share its spoken body.
        owners = {}
        note_lists = set()
        keys = {}
        for node in root.iter():
            parent = parents.get(node)
            semantics = types(node)
            if parent in note_lists or semantics & {"footnotes", "endnotes", "doc-endnotes"}:
                note_lists.add(node)
            owner = owners.get(parent)
            if semantics & NOTE_TYPES or (node in note_lists and local_tag(node) == "li" and owner is None):
                owner = node
                self.blocks.add(owner)
            key = element_id(node)
            if owner is None and key and (path, key) in explicit:
                owner = note_container(node, parents)
                self.blocks.add(owner)
            owners[node] = owner
            if owner is not None and key:
                if owner not in keys:
                    keys[owner] = quote(path, safe="/") + "#" + quote(element_id(owner) or key, safe="")
                self.target_ids[path, key] = keys[owner]
                note_bodies[keys[owner]] = (path, owner)

    def note_text(self, path, owner):
        def pieces(node):
            if node is not owner and (types(node) & BACK_TYPES or
                    local_target(path, node) in self.reference_anchors):
                return
            if local_tag(node) in {"p", "div", "li", "br"}:
                yield " "
            yield node.text or ""
            for child in node:
                yield from pieces(child)
                yield child.tail or ""
            if local_tag(node) in {"p", "div", "li"}:
                yield " "

        return " ".join("".join(pieces(owner)).split())

    def paragraph(self, path, element):
        chars, refs = [], []
        seen = set()
        pending_space = False

        def add(text):
            nonlocal pending_space
            for char in text or "":
                if char.isspace():
                    pending_space = True
                else:
                    if chars and pending_space:
                        chars.append(" ")
                    chars.append(char)
                    pending_space = False

        def visit(node):
            if node in self.blocks:
                return
            target = self.target_ids.get(local_target(path, node)) if local_tag(node) == "a" else None
            if target and self.footnotes[target]:
                if target not in seen:
                    refs.append({"offset": len(chars), "id": target})
                    seen.add(target)
                return
            if node is not element and local_tag(node) in {"p", "div", "h1", "h2", "h3"}:
                return
            if local_tag(node) == "br":
                add(" ")
            add(node.text)
            for child in node:
                visit(child)
                add(child.tail)

        visit(element)
        return "".join(chars), refs

    def chapter(self, path):
        root = self.documents[path]

        def main_nodes(node):
            if node not in self.blocks:
                yield node
                for child in node:
                    yield from main_nodes(child)

        paragraphs, references = [], []
        title = None
        for node in main_nodes(root):
            if title is None and local_tag(node) in {"h1", "h2"}:
                title = own_text(node) or None
            if local_tag(node) == "p":
                text, refs = self.paragraph(path, node)
                if text and (not paragraphs or (paragraphs[-1], references[-1]) != (text, refs)):
                    paragraphs.append(text)
                    references.append(refs)
        return title or "Capítulo", paragraphs, references


def extract_all(archive, paths):
    paths = list(paths)
    notes = NoteIndex(archive, paths)
    paragraphs, chapters, references, skipped = [], [], [], []
    for path in paths:
        title, texts, refs = notes.chapter(path)
        if not texts:
            skipped.append(path)
            continue
        paragraphs.extend(texts)
        chapters.extend([title] * len(texts))
        references.extend(refs)
    if not paragraphs:
        raise ValueError("No se encontraron párrafos en el EPUB.")
    used = {ref["id"]: notes.footnotes[ref["id"]] for refs in references for ref in refs}
    return {"paragraphs": paragraphs, "chapters": chapters, "skipped_items": skipped,
            "footnotes": used, "references": references}


def extract(archive, path):
    data = extract_all(archive, [path])
    return {"chapter_title": data["chapters"][0], "paragraphs": data["paragraphs"],
            "references": data["references"], "footnotes": data["footnotes"]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("epub", type=Path)
    parser.add_argument(
        "--list",
        action="store_true",
        help="Listar elementos del índice interno, desde 1",
    )
    parser.add_argument("--spine-index", type=int)
    parser.add_argument("--all", action="store_true", help="Indexar todos los elementos del EPUB")
    parser.add_argument("--output", type=Path, default=Path("data/book.json"))
    args = parser.parse_args()
    with zipfile.ZipFile(args.epub) as archive:
        paths = spine_items(archive)
        if args.list:
            for index, path in enumerate(paths, 1):
                print(f"{index}: {path}")
            return
        if args.all:
            data = extract_all(archive, paths)
        else:
            if args.spine_index is None or not 1 <= args.spine_index <= len(paths):
                parser.error("Elige --all o --spine-index después de consultar --list.")
            data = extract(archive, paths[args.spine_index - 1])
    data["book_title"] = args.epub.stem
    args.output.parent.mkdir(parents=True, exist_ok=True)
    # Never overwrite an existing index without an explicit new destination.
    with args.output.open("x", encoding="utf-8") as target:
        json.dump(data, target, ensure_ascii=False, indent=2)
    print("Índice creado. Configura book_path y chapter_title en config.json.")


if __name__ == "__main__":
    main()
