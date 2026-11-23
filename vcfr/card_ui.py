"""Review a citation before exporting a two-field Anki text file."""
import html
from pathlib import Path
import tkinter as tk
from tkinter import filedialog, messagebox, ttk


def format_card(question, answer, source):
    def field(text):
        return "<br>".join(html.escape(line).replace("\t", "    ") for line in text.strip().splitlines())

    if not question.strip() or not answer.strip():
        raise ValueError("Escribe una pregunta y una respuesta.")
    return ("#separator:Tab\n#html:true\n" + field(question) + "\t" + field(answer)
            + "<br><br>Fuente: " + field(source) + "\n")


def review_card(parent, excerpt, source):
    dialog = tk.Toplevel(parent)
    dialog.title("Revisar tarjeta para Anki")
    dialog.transient(parent)
    ttk.Label(dialog, text="Pregunta").pack(anchor="w")
    question = tk.Text(dialog, width=62, height=3, wrap="word")
    question.pack(fill="both", expand=True)
    ttk.Label(dialog, text="Respuesta").pack(anchor="w")
    answer = tk.Text(dialog, width=62, height=7, wrap="word")
    answer.insert("1.0", excerpt)
    answer.pack(fill="both", expand=True)
    ttk.Label(dialog, text="Fuente: " + source, wraplength=520).pack(anchor="w")

    def export():
        try:
            content = format_card(question.get("1.0", "end-1c"), answer.get("1.0", "end-1c"), source)
        except ValueError as error:
            messagebox.showinfo("Revisar tarjeta", str(error), parent=dialog)
            return
        filename = filedialog.asksaveasfilename(parent=dialog, defaultextension=".tsv",
                                               filetypes=[("Archivo para Anki", "*.tsv")])
        if filename:
            try:
                from tempfile import NamedTemporaryFile
                destination = Path(filename)
                with NamedTemporaryFile(mode="w", encoding="utf-8", dir=destination.parent,
                                       delete=False) as output:
                    temporary = Path(output.name)
                    try:
                        output.write(content)
                        output.close()
                        temporary.replace(destination)
                    finally:
                        temporary.unlink(missing_ok=True)
            except OSError as error:
                messagebox.showerror("Exportar tarjeta", str(error), parent=dialog)
                return
            dialog.destroy()

    ttk.Button(dialog, text="Exportar tarjeta revisada…", command=export).pack(anchor="e")
    question.focus_set()
