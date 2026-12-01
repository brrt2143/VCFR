package org.vcfr.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.UnderlineSpan;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;

/** SAF entry points and private annotated reading copies, one per original EPUB. */
final class BookReader {
    interface Host {
        Uri noteUri();
        void chooseNote();
        void explain(String sentence);
        void status(String message);
    }

    private static final int OPEN = 82, EXPORT = 83;
    private static final long MAX_INPUT = 128L * 1024 * 1024;
    // An activity can be recreated before its previous worker finishes an atomic edit.
    private static final Object STORAGE = new Object();

    private final Activity activity;
    private final ExecutorService io;
    private final Host host;
    private final File shelf;
    private final SharedPreferences prefs;
    private final TextView heading, sentence;
    private final Button chapters, previous, next, phrasePicker, mark, explain, export;
    private final LinearLayout controls;
    private String id = "", title = "", text = "", queuedShared;
    private int sharedGeneration;
    private List<String> titles = Collections.emptyList();
    private List<int[]> ranges = Collections.emptyList(), marks = Collections.emptyList();
    private int chapter, index, start, end;
    private boolean busy, closed;

    BookReader(Activity activity, LinearLayout page, ExecutorService io, Host host) {
        this.activity = activity;
        this.io = io;
        this.host = host;
        shelf = new File(activity.getFilesDir(), "reading-copies");
        prefs = activity.getSharedPreferences("epub-reader", Activity.MODE_PRIVATE);
        heading = label(page, "Libro EPUB", 19);
        button(page, "Abrir un EPUB…", v -> pick(false));
        controls = new LinearLayout(activity);
        controls.setOrientation(LinearLayout.VERTICAL);
        page.addView(controls);
        chapters = button(controls, "Elegir capítulo", v -> chooseChapter());
        sentence = label(controls, "", 18);
        sentence.setTextIsSelectable(true);
        LinearLayout nav = new LinearLayout(activity);
        controls.addView(nav);
        previous = button(nav, "‹", v -> showIndex(index - 1));
        previous.setContentDescription("Frase anterior del libro");
        phrasePicker = button(nav, "Elegir frase", v -> chooseSentence());
        next = button(nav, "›", v -> showIndex(index + 1));
        next.setContentDescription("Frase siguiente del libro");
        mark = button(controls, "Subrayar y guardar en Markdown", v -> highlight());
        explain = button(controls, "Explicar esta frase", v -> explain());
        export = button(controls, "Guardar una copia del EPUB subrayado…", v -> pick(true));
        render();
        String last = prefs.getString("current", "");
        if (last.matches("[0-9a-f]{64}") && bookFile(last).isFile()) openExisting(last);
    }

    private TextView label(LinearLayout box, String text, int size) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(0xffe0e8ee);
        box.addView(view);
        return view;
    }

    private Button button(LinearLayout box, String text, View.OnClickListener listener) {
        Button b = new Button(activity);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(listener);
        box.addView(b);
        return b;
    }

    File bookFile(String key) { return new File(new File(shelf, key), "book.epub"); }

    private void pick(boolean output) {
        if (busy) { host.status("Espera a que termine la operación del libro."); return; }
        Intent intent = new Intent(output ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if (output) {
            prefs.edit().putString("export-book", id).apply();
            intent.setType("application/epub+zip");
            String filename = title.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
            intent.putExtra(Intent.EXTRA_TITLE, (filename.isEmpty() ? "Libro" : filename) + "-subrayado.epub");
        } else {
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/epub+zip", "application/zip", "application/octet-stream"});
        }
        try { activity.startActivityForResult(intent, output ? EXPORT : OPEN); }
        catch (android.content.ActivityNotFoundException error) { host.status("Android no ofrece un selector de documentos."); }
    }

    boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != OPEN && requestCode != EXPORT) return false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri uri = data.getData();
        if (requestCode == OPEN) {
            run(() -> {
                String key = importBook(uri);
                restore(key);
            });
        } else {
            String key = prefs.getString("export-book", "");
            run(() -> {
                if (!key.matches("[0-9a-f]{64}") || !bookFile(key).isFile()) throw new IOException("Vuelve a abrir el EPUB.");
                if (prefs.getBoolean("opened-uri/" + uri, false)) {
                    throw new IOException("Elige otro archivo para conservar el original.");
                }
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (InputStream in = Files.newInputStream(bookFile(key).toPath());
                     OutputStream out = activity.getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException("El proveedor no abrió la copia para escritura.");
                    copy(in, out, digest, Long.MAX_VALUE);
                }
                prefs.edit().putString("exported/" + hex(digest.digest()), key).apply();
                report("Se guardó la copia EPUB con los subrayados.");
            });
        }
        return true;
    }

    private String importBook(Uri uri) throws Exception {
        Files.createDirectories(shelf.toPath());
        File staging = File.createTempFile("import-", ".epub", shelf);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = activity.getContentResolver().openInputStream(uri);
                 OutputStream out = Files.newOutputStream(staging.toPath())) {
                if (in == null) throw new IOException("El proveedor no pudo abrir el EPUB.");
                copy(in, out, digest, MAX_INPUT);
            }
            String checksum = hex(digest.digest());
            String key = prefs.getString("exported/" + checksum, checksum);
            File target = bookFile(key);
            if (!target.exists()) {
                EpubBook.open(staging);
                Files.createDirectories(target.getParentFile().toPath());
                Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            }
            prefs.edit().putBoolean("opened-uri/" + uri, true).apply();
            return key;
        } finally { Files.deleteIfExists(staging.toPath()); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", b));
        return result.toString();
    }

    private static void copy(InputStream in, OutputStream out, MessageDigest digest, long limit) throws IOException {
        byte[] buffer = new byte[32768];
        long total = 0;
        for (int count; (count = in.read(buffer)) != -1;) {
            total += count;
            if (total > limit) throw new IOException("El EPUB supera el límite de 128 MiB.");
            out.write(buffer, 0, count);
            if (digest != null) digest.update(buffer, 0, count);
        }
    }

    private interface Work { void perform() throws Exception; }

    private void run(Work work) {
        busy = true;
        render();
        io.execute(() -> {
            try { synchronized (STORAGE) { work.perform(); } }
            catch (Exception error) { report("Libro EPUB: " + (error.getMessage() == null ? "no se completó la operación." : error.getMessage())); }
            finally {
                ui(() -> {
                    busy = false;
                    render();
                    if (queuedShared != null && !id.isEmpty()) {
                        String query = queuedShared;
                        queuedShared = null;
                        selectShared(query);
                    }
                });
            }
        });
    }

    private void ui(Runnable update) { activity.runOnUiThread(() -> { if (!closed) update.run(); }); }
    private void report(String message) { ui(() -> host.status(message)); }

    private void openExisting(String key) {
        run(() -> restore(key));
    }

    private void restore(String key) throws IOException {
        load(key, prefs.getInt(key + "/chapter", 0), prefs.getInt(key + "/offset", 0), prefs.getInt(key + "/end", -1));
    }

    private void load(String key, int desired, int from, int to) throws IOException {
        EpubBook book = EpubBook.open(bookFile(key));
        List<String> names = book.chapterTitles();
        if (names.isEmpty()) throw new IOException("El EPUB no contiene capítulos legibles.");
        int n = Math.max(0, Math.min(names.size() - 1, desired));
        String body = book.chapterText(n), name = book.title();
        List<int[]> splits = SentenceRanges.split(body), highlighted = book.highlights(n);
        ui(() -> {
            id = key; chapter = n; titles = names; title = name; text = body;
            marks = highlighted; ranges = splits;
            index = SentenceRanges.containing(splits, from);
            if (from < 0) { start = 0; end = 0; }
            else if (to > from && to <= text.length()) { start = from; end = to; }
            else if (!splits.isEmpty()) { start = splits.get(index)[0]; end = splits.get(index)[1]; }
            else { start = 0; end = 0; }
            prefs.edit().putString("current", id).apply();
            remember();
            render();
        });
    }

    private void remember() {
        prefs.edit().putInt(id + "/chapter", chapter).putInt(id + "/offset", end > start ? start : -1).putInt(id + "/end", end).apply();
    }

    private void chooseChapter() {
        if (busy || titles.isEmpty()) return;
        new AlertDialog.Builder(activity).setTitle("Elegir capítulo")
            .setSingleChoiceItems(titles.toArray(new String[0]), chapter, (dialog, n) -> {
                dialog.dismiss();
                String key = id;
                run(() -> load(key, n, 0, -1));
            }).setNegativeButton("Cancelar", null).show();
    }

    private void chooseSentence() {
        if (busy || ranges.isEmpty()) return;
        android.widget.ArrayAdapter<int[]> adapter = new android.widget.ArrayAdapter<int[]>(activity,
                android.R.layout.simple_list_item_1, ranges) {
            @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
                TextView view = (TextView) super.getView(position, recycled, parent);
                int[] r = getItem(position);
                view.setText(text.substring(r[0], Math.min(r[1], r[0] + 180)));
                return view;
            }
        };
        new AlertDialog.Builder(activity).setTitle("Elegir frase").setAdapter(adapter, (dialog, n) -> showIndex(n))
            .setNegativeButton("Cancelar", null).show();
    }

    private void showIndex(int n) {
        if (busy || n < 0 || n >= ranges.size()) return;
        index = n;
        start = ranges.get(n)[0];
        end = ranges.get(n)[1];
        remember();
        render();
    }

    private void render() {
        controls.setVisibility(id.isEmpty() ? View.GONE : View.VISIBLE);
        heading.setText(id.isEmpty() ? "Libro EPUB" : title);
        if (id.isEmpty()) return;
        chapters.setText(titles.get(chapter) + " ▾");
        phrasePicker.setText("Frase " + (ranges.isEmpty() ? 0 : index + 1) + " de " + ranges.size());
        SpannableString shown = new SpannableString(text.substring(start, end));
        for (int[] r : marks) {
            int left = Math.max(start, r[0]), right = Math.min(end, r[1]);
            if (left < right) shown.setSpan(new UnderlineSpan(), left - start, right - start, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        sentence.setText(shown.length() == 0 ? "Selecciona una frase del capítulo." : shown);
        previous.setEnabled(!busy && index > 0);
        next.setEnabled(!busy && index + 1 < ranges.size());
        phrasePicker.setEnabled(!busy && !ranges.isEmpty());
        chapters.setEnabled(!busy); export.setEnabled(!busy);
        mark.setEnabled(!busy && end > start); explain.setEnabled(!busy && end > start);
    }

    private int[] selection() {
        if (busy || end <= start) {
            host.status(busy ? "Espera a que termine la operación del libro." : "Abre un EPUB y selecciona la frase.");
            return null;
        }
        int a = sentence.getSelectionStart(), b = sentence.getSelectionEnd();
        if (a >= 0 && b >= 0 && a != b && Math.max(a, b) <= end - start) {
            int left = start + Math.min(a, b), right = start + Math.max(a, b);
            if (text.substring(left, right).trim().isEmpty() || Character.isLowSurrogate(text.charAt(left))
                    || Character.isHighSurrogate(text.charAt(right - 1))) {
                host.status("Selecciona una frase completa para continuar.");
                return null;
            }
            return new int[]{left, right};
        }
        return new int[]{start, end};
    }

    void explain() {
        int[] s = selection();
        if (s != null) host.explain(text.substring(s[0], s[1]));
    }

    boolean hasBook() { return !id.isEmpty(); }

    void selectShared(String query) {
        if (query == null || query.trim().isEmpty()) return;
        int generation = ++sharedGeneration;
        if (busy || id.isEmpty()) { queuedShared = query; return; }
        start = end = 0;
        remember();
        final String key = id, exact = query.trim();
        run(() -> {
            EpubBook book = EpubBook.open(bookFile(key));
            int foundChapter = -1, offset = -1;
            boolean multiple = false;
            for (int n = 0; n < book.chapterTitles().size(); n++) {
                String body = book.chapterText(n);
                int pos = body.indexOf(exact);
                if (pos < 0) continue;
                if (foundChapter >= 0 || body.indexOf(exact, pos + 1) >= 0) { multiple = true; break; }
                foundChapter = n; offset = pos;
            }
            if (!multiple && foundChapter >= 0) {
                load(key, foundChapter, offset, offset + exact.length());
                report("Frase compartida localizada en el EPUB.");
            } else {
                ui(() -> { if (generation == sharedGeneration) { start = end = 0; remember(); render(); } });
                report(multiple ? "La frase aparece varias veces. Elige la aparición en el libro."
                        : "La frase compartida no se encontró en el EPUB. Elige la frase en el libro.");
            }
        });
    }

    void highlight() {
        int[] s = selection();
        if (s == null) return;
        String key = id;
        int n = chapter, left = s[0], right = s[1];
        Uri note = host.noteUri();
        run(() -> {
            File journal = pendingFile(key, n, left, right);
            journal.createNewFile();
            applyMark(key, n, left, right);
            load(key, n, left, right);
            if (note == null) {
                report("Frase subrayada en el libro. Elige la nota para completar la exportación.");
                ui(host::chooseNote);
            } else {
                sendPending(note, key, journal, n, left, right);
                report("Frase subrayada en el libro y guardada en Markdown.");
            }
        });
    }

    private File pendingFile(String key, int n, int left, int right) {
        return new File(bookFile(key).getParentFile(), n + "-" + left + "-" + right + ".pending");
    }

    private void applyMark(String key, int n, int left, int right) throws IOException {
        File current = bookFile(key);
        EpubBook book = EpubBook.open(current);
        for (int[] range : book.highlights(n)) if (range[0] <= left && range[1] >= right) return;
        File stage = File.createTempFile("annotation-", ".tmp", current.getParentFile());
        try {
            try (FileOutputStream out = new FileOutputStream(stage)) {
                book.writeHighlighted(n, left, right, out);
                out.getFD().sync();
            }
            Files.move(stage.toPath(), current.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(stage.toPath()); }
    }

    private void sendPending(Uri note, String key, File journal, int n, int left, int right) throws IOException {
        EpubBook book = EpubBook.open(bookFile(key));
        String source = book.title() + " · " + book.chapterTitles().get(n);
        try {
            HighlightMarkdown.export(activity.getContentResolver(), note, key + ":" + n + ":" + left + ":" + right,
                    source, book.chapterText(n).substring(left, right));
            Files.deleteIfExists(journal.toPath());
        } catch (IOException | SecurityException error) {
            throw new IOException("Subrayado conservado. Exportación Markdown pendiente. Vuelve a elegir la nota. " + error.getMessage(), error);
        }
    }

    void retryPending() {
        Uri note = host.noteUri();
        if (note == null || closed) return;
        io.execute(() -> {
            synchronized (STORAGE) {
                File[] books = shelf.listFiles(File::isDirectory);
                if (books == null) return;
                int done = 0;
                for (File dir : books) {
                    File[] entries = dir.listFiles((parent, name) -> name.endsWith(".pending"));
                    if (entries == null) continue;
                    for (File item : entries) {
                        String[] fields = item.getName().replace(".pending", "").split("-");
                        try {
                            int n = Integer.parseInt(fields[0]), left = Integer.parseInt(fields[1]), right = Integer.parseInt(fields[2]);
                            applyMark(dir.getName(), n, left, right);
                            sendPending(note, dir.getName(), item, n, left, right);
                            done++;
                        } catch (Exception error) {
                            report("Subrayado pendiente: " + error.getMessage());
                            return;
                        }
                    }
                }
                if (done > 0) {
                    report("Subrayados pendientes guardados en Markdown: " + done + ".");
                    ui(() -> { if (!busy && !id.isEmpty()) openExisting(id); });
                }
            }
        });
    }

    void close() { closed = true; }

    /** Devuelve la clave (SHA-256) del libro cargado actualmente. */
    String bookKey() { return id; }
}
