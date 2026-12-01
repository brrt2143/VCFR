package org.vcfr.android;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Android companion: share reader text, control opted-in media sessions, and dictate notes. */
public final class MainActivity extends Activity {
    private static final int REQUEST_AUDIO = 70;
    private static final int REQUEST_NOTE = 71;
    private static final int REQUEST_NOTIFICATION_ACCESS = 72;
    private static final int REQUEST_CREATE_NOTE = 73;
    private static final String PREFS = "vcfr-android";
    private static final String STATE_DRAFT = "draft-text";
    private static final String STATE_SOURCE = "draft-source";
    private static final String[] NOTE_MIME_TYPES = {"text/markdown", "text/plain"};
    private static final String NOTE_URI_KEY = "note-uri";
    private static final String LANG_KEY = "speech-recognition-choice";
    private static final String[] LANGUAGES = {"es", "es-MX", "es-ES", "en-US", "fr-FR", "pt-BR"};
    private static final String[] LANGUAGE_LABELS = {"Español (incluido en VCFR)", "Español de México (Android)", "Español de España (Android)", "English", "Français", "Português"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<MediaController> sessions = new ArrayList<>();
    private final List<String> sessionLabels = new ArrayList<>();
    private final List<String> readestSessionPackages = new ArrayList<>();
    private TextView status;
    private TextView activeMedia;
    private TextView noteLocation;
    private TextView speechAvailability;
    private Spinner sessionPicker;
    private Spinner languagePicker;
    private EditText noteText;
    private Button listenButton;
    private MediaController selectedSession;
    private SpeechRecognizer recognizer;
    private OfflineSpanishSpeech spanishSpeech;
    private boolean visible;
    private boolean listening;
    private boolean dictating;
    private boolean saveAfterPick;
    private boolean saveInFlight;
    private String noteName;
    private String sharedSource = "";
    private BookReader reader;
    private PhraseExplanation explanation;
    private Uri noteUri;
    private SharedPreferences preferences;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        String storedUri = preferences.getString(NOTE_URI_KEY, null);
        if (storedUri != null) noteUri = Uri.parse(storedUri);
        explanation = new PhraseExplanation(this);
        buildScreen();
        if (savedInstanceState != null) {
            sharedSource = savedInstanceState.getString(STATE_SOURCE, "");
            String draft = savedInstanceState.getString(STATE_DRAFT, "");
            if (noteText != null && !draft.isEmpty()) noteText.setText(draft);
            status.setText("Recuperamos la captura que quedó pendiente.");
        } else {
            receiveSharedText(getIntent());
        }
        updateNoteLocation();
        updateSpeechAvailability();
        reader.retryPending();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(24));
        page.setBackgroundColor(0xff101c28);
        scroll.addView(page);
        setContentView(scroll);

        TextView logo = label("VCFR", 30, 0xfff2f7fa, true);
        page.addView(logo);
        page.addView(label("Voice Command For Readest · Android", 15, 0xffa9c0ce, false));
        page.addView(label("Abre un EPUB para subrayar y explicar frases, o comparte una selección desde tu lector.", 15, 0xffe0e8ee, false), gap(12));

        status = label("Listo.", 14, 0xff55d6be, false);
        reader = new BookReader(this, page, io, new BookReader.Host() {
            public Uri noteUri() { return MainActivity.this.noteUri; }
            public void chooseNote() { launchNotePicker(false); }
            public void explain(String sentence) { explainPhrase(sentence); }
            public void status(String message) { status.setText(message); }
        });

        section(page, "LECTOR Y MEDIOS");
        Button permission = button("Conectar controles multimedia");
        permission.setOnClickListener(v -> requestMediaAccess());
        page.addView(permission, gap(6));
        sessionPicker = new Spinner(this);
        sessionPicker.setContentDescription("Elige el reproductor multimedia activo");
        page.addView(sessionPicker, gap(4));
        sessionPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                selectedSession = position >= 0 && position < sessions.size() ? sessions.get(position) : null;
                showMediaMetadata();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { selectedSession = null; }
        });
        activeMedia = label("Sin sesión multimedia seleccionada.", 14, 0xffcad8e0, false);
        page.addView(activeMedia, gap(4));
        LinearLayout mediaButtons = row(page);
        addButton(mediaButtons, "⏮", "Anterior", v -> sendMediaCommand("previous"));
        addButton(mediaButtons, "▶", "Reproducir", v -> sendMediaCommand("play"));
        addButton(mediaButtons, "⏸", "Pausar", v -> sendMediaCommand("pause"));
        addButton(mediaButtons, "⏭", "Siguiente", v -> sendMediaCommand("next"));
        Button refresh = button("Actualizar reproductores");
        refresh.setOnClickListener(v -> refreshSessions());
        page.addView(refresh, gap(4));

        section(page, "CAPTURA DE TEXTO");
        page.addView(label("En Readest, ReadEra, Kindle u otra app, usa Compartir y elige VCFR para traer el fragmento seleccionado.", 14, 0xffcad8e0, false), gap(4));
        noteText = new EditText(this);
        noteText.setMinLines(5);
        noteText.setGravity(Gravity.TOP | Gravity.START);
        noteText.setHint("Texto compartido o nota dictada…");
        noteText.setTextColor(0xfff2f7fa);
        noteText.setHintTextColor(0xff91a5b3);
        noteText.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff55d6be));
        page.addView(noteText, gap(6));
        Button save = button("Guardar texto en la nota");
        save.setOnClickListener(v -> saveNote(noteText.getText().toString()));
        page.addView(save, gap(4));

        Button explainSelection = button("Explicar selección del borrador");
        explainSelection.setOnClickListener(v -> explainDraftSelection());
        page.addView(explainSelection, gap(4));

        section(page, "NOTA MARKDOWN");
        Button choose = button("Elegir nota Markdown de mi bóveda…");
        choose.setOnClickListener(v -> launchNotePicker(false));
        page.addView(choose, gap(4));
        Button create = button("Crear nota nueva en mi bóveda…");
        create.setOnClickListener(v -> launchNotePicker(true));
        page.addView(create, gap(4));
        noteLocation = label("Elige o crea una nota Markdown para guardar.", 13, 0xffa9c0ce, false);
        page.addView(noteLocation, gap(4));

        section(page, "ÓRDENES DE VOZ LOCALES");
        languagePicker = new Spinner(this);
        ArrayAdapter<String> languageAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, LANGUAGE_LABELS);
        languageAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        languagePicker.setAdapter(languageAdapter);
        String lang = speechLanguage();
        for (int i = 0; i < LANGUAGES.length; i++) if (LANGUAGES[i].equals(lang)) languagePicker.setSelection(i);
        languagePicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= LANGUAGES.length || LANGUAGES[position].equals(speechLanguage())) return;
                if (listening) stopListening();
                preferences.edit().putString(LANG_KEY, LANGUAGES[position]).apply();
                updateSpeechAvailability();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        page.addView(languagePicker, gap(4));
        speechAvailability = label("", 13, 0xffa9c0ce, false);
        page.addView(speechAvailability, gap(4));
        listenButton = button("Activar micrófono mientras VCFR está abierto");
        listenButton.setOnClickListener(v -> toggleListening());
        page.addView(listenButton, gap(6));
        page.addView(label("Di «ayuda» para consultar las órdenes. Con una frase seleccionada en el EPUB, di «subraya esta frase» o «explica esta frase».", 14, 0xffcad8e0, false), gap(4));


        page.addView(status, gap(12));
    }

    private void section(LinearLayout parent, String text) {
        TextView title = label(text, 13, 0xff55d6be, true);
        title.setPadding(0, dp(18), 0, dp(4));
        parent.addView(title);
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(row, gap(4));
        return row;
    }

    private void addButton(LinearLayout parent, String glyph, String description, View.OnClickListener action) {
        Button item = button(glyph);
        item.setContentDescription(description);
        item.setOnClickListener(action);
        parent.addView(item, new LinearLayout.LayoutParams(0, dp(52), 1));
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private Button button(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(0xfff2f7fa);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff1f3947));
        return button;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        return params;
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private void receiveSharedText(Intent intent) {
        if (intent == null || noteText == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String incoming = shared == null ? "" : shared.toString().trim();
        if (incoming.isEmpty()) {
            CharSequence subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
            incoming = subject == null ? "" : subject.toString().trim();
        }
        if (incoming.isEmpty()) {
            status.setText("La otra app no envió texto legible; no se tocó tu borrador.");
            return;
        }
        reader.selectShared(incoming);
        String current = noteText.getText().toString();
        if (current.trim().equals(incoming)) {
            status.setText("Ese texto ya estaba en el borrador.");
            return;
        }
        if (current.trim().isEmpty()) {
            noteText.setText(incoming);
            String title = intent.getStringExtra(Intent.EXTRA_TITLE);
            sharedSource = title == null || title.trim().isEmpty() ? "" : title.trim();
            status.setText("Texto recibido. Revisa el fragmento y guárdalo cuando quieras.");
            return;
        }
        sharedSource = ""; // El borrador combina capturas que pueden tener fuentes distintas.
        noteText.setText(current.replaceAll("\\s+$", "") + "\n\n" + incoming);
        status.setText("Texto añadido al borrador pendiente; guárdalo cuando quieras.");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        receiveSharedText(intent);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (noteText != null) outState.putString(STATE_DRAFT, noteText.getText().toString());
        outState.putString(STATE_SOURCE, sharedSource);
    }

    /** Selector SAF: abrir una nota existente o crear una nueva junto a la bóveda. */
    private void launchNotePicker(boolean createNew) {
        Intent picker = new Intent(createNew ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        if (createNew) {
            picker.setType("text/markdown");
            picker.putExtra(Intent.EXTRA_TITLE, "VCFR-Capturas.md");
        } else {
            // "text/*" solo oculta los .md en muchos proveedores; */* + la lista extra los muestra.
            picker.setType("*/*");
        }
        picker.putExtra(Intent.EXTRA_MIME_TYPES, NOTE_MIME_TYPES);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(picker, createNew ? REQUEST_CREATE_NOTE : REQUEST_NOTE);
        } catch (android.content.ActivityNotFoundException error) {
            saveAfterPick = false;
            status.setText("Este dispositivo no ofrece el selector de documentos de Android.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (reader.onActivityResult(requestCode, resultCode, data)) return;
        if (requestCode == REQUEST_NOTIFICATION_ACCESS) return; // onResume refresca las sesiones.
        if (requestCode != REQUEST_NOTE && requestCode != REQUEST_CREATE_NOTE) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            saveAfterPick = false;
            status.setText("Selección de nota cancelada: tu texto sigue intacto en VCFR.");
            return;
        }
        Uri picked = data.getData();
        int grantFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        boolean persisted = true;
        try {
            getContentResolver().takePersistableUriPermission(picked, grantFlags);
        } catch (SecurityException error) {
            persisted = false;
        }
        if (noteUri != null && !picked.equals(noteUri)) releasePreviousNote(noteUri);
        noteUri = picked;
        noteName = null;
        if (persisted) preferences.edit().putString(NOTE_URI_KEY, noteUri.toString()).apply();
        else preferences.edit().remove(NOTE_URI_KEY).apply();
        updateNoteLocation();
        status.setText(persisted
            ? "Nota seleccionada. VCFR solo escribirá cuando lo ordenes."
            : "El proveedor no permitió conservar el acceso; vuelve a elegir la nota si reinicias VCFR.");
        boolean continueSave = saveAfterPick;
        saveAfterPick = false;
        if (continueSave) saveNote(noteText.getText().toString());
        reader.retryPending();
    }

    /** Libera el permiso persistente anterior para no agotar la cuota de URIs de Android. */
    private void releasePreviousNote(Uri previous) {
        try {
            getContentResolver().releasePersistableUriPermission(previous, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
            // El permiso pudo haberse perdido ya; dejarlo ir no marca error.
        }
    }

    private void updateNoteLocation() {
        if (noteLocation == null) return;
        if (noteUri == null) {
            noteLocation.setText("Elige o crea una nota Markdown para guardar.");
            return;
        }
        noteLocation.setText("Nota elegida: " + (noteName != null ? noteName : fallbackNoteLabel()));
        if (noteName == null) {
            submit(() -> {
                String name = queryDisplayName();
                if (name == null) return;
                noteName = name;
                runOnUiThread(this::updateNoteLocation);
            });
        }
    }

    private String fallbackNoteLabel() {
        String segment = noteUri == null ? null : noteUri.getLastPathSegment();
        return segment == null || segment.trim().isEmpty() ? "documento seleccionado" : segment;
    }

    private String queryDisplayName() {
        Uri target = noteUri;
        if (target == null) return null;
        try (Cursor cursor = getContentResolver().query(target, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                String name = cursor.getString(0);
                return name == null || name.trim().isEmpty() ? null : name;
            }
        } catch (Exception ignored) {
            // Sin nombre legible se conserva la ruta del árbol de documentos.
        }
        return null;
    }

    private void submit(Runnable task) {
        try {
            io.execute(task);
        } catch (RejectedExecutionException rejected) {
            // VCFR solo procesa contenido cuando la persona realiza la acción; nada pendiente al cerrar.
        }
    }

    private void saveNote(String content) {
        if (noteText == null || status == null) return;
        String clean = content == null ? "" : content.trim();
        if (clean.isEmpty()) { status.setText("No hay texto para guardar."); return; }
        if (saveInFlight) { status.setText("Ya se está guardando un fragmento; espera un instante."); return; }
        if (noteUri == null) {
            saveAfterPick = true;
            status.setText("Elige o crea tu nota Markdown; el guardado continúa solo al volver.");
            launchNotePicker(false);
            return;
        }
        saveInFlight = true;
        final String body = clean;
        final String source = sharedSource;
        final String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date());
        final Uri destination = noteUri;
        submit(() -> appendCapture(destination, body, source, timestamp));
    }

    /** Añade la captura al final de la nota sin reescribir el contenido previo. */
    private void appendCapture(Uri destination, String body, String source, String timestamp) {
        try {
            int leading = leadingPolicyFor(destination);
            try (OutputStream output = getContentResolver().openOutputStream(destination, "wa")) {
                if (output == null) throw new IllegalStateException("El proveedor no abrió la nota para añadir texto.");
                // Algunos proveedores ignoran "wa" y abren al inicio; seek al final evita machacar la nota.
                if (output instanceof FileOutputStream) {
                    FileChannel channel = ((FileOutputStream) output).getChannel();
                    if (channel.size() > 0) channel.position(channel.size());
                }
                byte[] block = MarkdownNoteWriter.buildCaptureBlock(timestamp, source, body, leading).getBytes(StandardCharsets.UTF_8);
                output.write(block);
            }
            runOnUiThread(() -> {
                saveInFlight = false;
                dropSavedBody(body);
                status.setText("Fragmento añadido a " + (noteName != null ? noteName : fallbackNoteLabel()) + ".");
            });
        } catch (Exception error) {
            runOnUiThread(() -> onAppendFailed(body, error));
        }
    }

    /** Comprueba el final de la nota (servidor externo incluido) para colocar la cabecera sin pegarla al texto previo. */
    private int leadingPolicyFor(Uri destination) {
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                 new ParcelFileDescriptor.AutoCloseInputStream(getContentResolver().openFileDescriptor(destination, "r"))) {
            FileChannel channel = input.getChannel();
            long size = channel.size();
            boolean endsWithNewline = false;
            if (size > 0) {
                ByteBuffer lastByte = ByteBuffer.allocate(1);
                channel.position(size - 1);
                endsWithNewline = channel.read(lastByte) == 1 && lastByte.get(0) == '\n';
            }
            return MarkdownNoteWriter.leadingNewlines(size == 0, endsWithNewline);
        } catch (Exception tailError) {
            return MarkdownNoteWriter.leadingNewlines(false, false);
        }
    }

    private void onAppendFailed(String body, Exception error) {
        saveInFlight = false;
        restoreDraftForRetry(body);
        boolean revoked = error instanceof SecurityException || error instanceof FileNotFoundException;
        if (revoked) {
            status.setText("La nota elegida ya no es accesible (movida o permiso revocado). Vuelve a elegirla o crea otra; tu texto se conserva aquí.");
        } else {
            status.setText("No se guardó: " + error.getMessage() + " Tu texto se conserva aquí para reintentarlo.");
        }
    }

    /** Devuelve el texto que había que guardar al borrador para que el reintento no lo pierda. */
    private void restoreDraftForRetry(String body) {
        if (noteText == null || body == null || body.isEmpty()) return;
        String current = noteText.getText().toString();
        if (current.trim().isEmpty()) { noteText.setText(body); return; }
        if (current.contains(body)) return;
        noteText.setText(current.replaceAll("\\s+$", "") + "\n\n" + body);
    }

    /** Al lograr el guardado, retira del borrador solo el fragmento añadido; el resto del borrador permanece. */
    private void dropSavedBody(String body) {
        if (noteText == null || body == null || body.isEmpty()) return;
        String current = noteText.getText().toString();
        String trimmed = current.trim();
        if (trimmed.isEmpty()) return;
        if (trimmed.equals(body)) {
            noteText.setText("");
            sharedSource = "";
            return;
        }
        int base = current.lastIndexOf(body);
        if (base > 0 && trimmed.endsWith(body)) {
            String head = current.substring(0, base).replaceAll("\\s+$", "");
            if (!head.isEmpty()) noteText.setText(head);
            return;
        }
        // El fragmento vino por dictado y nunca entró al editor; el borrador no se toca.
    }

    private void requestMediaAccess() {
        ComponentName listener = new ComponentName(this, MediaAccessService.class);
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager.isNotificationListenerAccessGranted(listener)) {
            refreshSessions();
            return;
        }
        startActivityForResult(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), REQUEST_NOTIFICATION_ACCESS);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSessions();
    }

    private void refreshSessions() {
        if (sessionPicker == null) return;
        ComponentName listener = new ComponentName(this, MediaAccessService.class);
        NotificationManager notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (!notifications.isNotificationListenerAccessGranted(listener)) {
            sessions.clear();
            sessionLabels.clear();
            readestSessionPackages.clear();
            sessionLabels.add("Concede acceso a notificaciones para ver reproductores");
            updateSessionAdapter();
            return;
        }
        try {
            MediaSessionManager manager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> active = manager.getActiveSessions(listener);
            MediaController oldSelection = selectedSession;
            sessions.clear();
            sessionLabels.clear();
            readestSessionPackages.clear();
            if (active != null) {
                for (MediaController controller : active) {
                    sessions.add(controller);
                    MediaMetadata metadata = controller.getMetadata();
                    CharSequence title = metadata == null ? null : metadata.getText(MediaMetadata.METADATA_KEY_TITLE);
                    String app = controller.getPackageName();
                    sessionLabels.add(app + (title == null ? "" : " · " + title));
                    if (app.startsWith("com.bilingify.readest")) {
                        readestSessionPackages.add(app);
                    }
                }
            }
            if (sessions.isEmpty()) sessionLabels.add("No hay una sesión activa; inicia la lectura primero");
            updateSessionAdapter();
            int selected = sessions.indexOf(oldSelection);
            if (selected < 0) selected = 0;
            if (!sessions.isEmpty()) sessionPicker.setSelection(selected);
            selectedSession = sessions.isEmpty() ? null : sessions.get(selected);
            showMediaMetadata();
        } catch (SecurityException error) {
            status.setText("Android todavía no habilitó el acceso multimedia. Vuelve a conectar los controles.");
        }
    }

    private void updateSessionAdapter() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, sessionLabels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sessionPicker.setAdapter(adapter);
    }

    private void showMediaMetadata() {
        if (activeMedia == null) return;
        if (selectedSession == null) { activeMedia.setText("Sin sesión multimedia seleccionada."); return; }
        MediaMetadata metadata = selectedSession.getMetadata();
        CharSequence title = metadata == null ? null : metadata.getText(MediaMetadata.METADATA_KEY_TITLE);
        activeMedia.setText("Reproductor: " + selectedSession.getPackageName() + (title == null ? "" : " · " + title));
    }

    /** Lee el texto de la frase actual desde la sesión multimedia (Readest lo publica en METADATA_KEY_TITLE). */
    private String readCurrentSentence() {
        if (selectedSession == null) return null;
        try {
            MediaMetadata metadata = selectedSession.getMetadata();
            if (metadata == null) return null;
            CharSequence title = metadata.getText(MediaMetadata.METADATA_KEY_TITLE);
            if (title == null || title.toString().trim().isEmpty()) return null;
            return title.toString().trim();
        } catch (RuntimeException error) {
            status.setText("No se pudo leer la frase de la sesión multimedia: " + error.getMessage());
            return null;
        }
    }

    /** Lee la frase actual de la sesión multimedia solo si es Readest; vacío en otro caso. */
    private String readestSentenceIfReadest(boolean isReadest) {
        if (!isReadest) return null;
        return readCurrentSentence();
    }

    private void sendMediaCommand(String command) {
        if (selectedSession == null) { status.setText("No hay un reproductor disponible; comprueba los permisos y actualiza la lista."); return; }
        MediaController.TransportControls controls = selectedSession.getTransportControls();
        try {
            switch (command) {
                case "pause": controls.pause(); break;
                case "play": controls.play(); break;
                case "next": controls.skipToNext(); break;
                case "previous": controls.skipToPrevious(); break;
                default: return;
            }
            status.setText("Orden enviada a " + selectedSession.getPackageName() + ". El reproductor puede no admitirla.");
        } catch (RuntimeException error) {
            status.setText("El reproductor rechazó esa orden: " + error.getMessage());
        }
    }

    private String speechLanguage() {
        String previous = preferences.getString("speech-language", "es");
        return preferences.getString(LANG_KEY, previous.startsWith("es") ? "es" : previous);
    }

    private void updateSpeechAvailability() {
        if (speechAvailability == null) return;
        if ("es".equals(speechLanguage())) {
            speechAvailability.setText("Modelo español incluido en VCFR. Funciona sin red ni paquetes de voz de Android.");
            listenButton.setEnabled(true);
        } else if (!hasNativeSpeech()) {
            speechAvailability.setText("Android no ofrece reconocimiento local para esta opción. Puedes elegir Español (incluido en VCFR).");
            if (listenButton != null) listenButton.setEnabled(false);
        } else {
            speechAvailability.setText("Reconocimiento integrado del dispositivo; VCFR pide permiso de micrófono al activarlo.");
            if (listenButton != null) listenButton.setEnabled(true);
        }
    }

    private boolean hasNativeSpeech() {
        return android.os.Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
    }

    private void toggleListening() {
        if (listening) { stopListening(); return; }
        if (!visible) return;
        boolean bundledSpanish = "es".equals(speechLanguage());
        if (!bundledSpanish && !hasNativeSpeech()) { updateSpeechAvailability(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_AUDIO);
            return;
        }
        listening = true;
        listenButton.setText("Desactivar micrófono");
        if (bundledSpanish) {
            speechAvailability.setText("Preparando el reconocimiento local en español…");
            spanishSpeech = new OfflineSpanishSpeech(this, new OfflineSpanishSpeech.Listener() {
                @Override public void onReady() { speechAvailability.setText("Escuchando en español. Prueba diciendo «ayuda»."); }
                @Override public void onPhrase(String phrase) { handleSpeech(phrase); }
                @Override public boolean isDictating() { return dictating; }
                @Override public void onFailure(String message) {
                    stopListening();
                    status.setText(message);
                }
            });
            spanishSpeech.start();
            return;
        }
        final SpeechRecognizer session;
        try {
            session = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
        } catch (RuntimeException unavailable) {
            stopListening();
            status.setText("Android no pudo abrir el reconocedor local. Comprueba el servicio de voz sin conexión.");
            return;
        }
        recognizer = session;
        speechAvailability.setText("Abriendo el micrófono…");
        session.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {
                if (recognizer == session) speechAvailability.setText("Escuchando en " + speechLanguage() + "…");
            }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onError(int error) {
                if (recognizer != session) return;
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    status.setText("No se distinguió la frase. Prueba diciendo «ayuda».");
                    handler.postDelayed(MainActivity.this::startRecognition, 450);
                    return;
                }
                stopListening();
                String reason;
                switch (error) {
                    case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                        reason = "Descarga el paquete de voz sin conexión para " + speechLanguage() + " o selecciona un idioma instalado.";
                        break;
                    case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                        reason = "El reconocedor local no admite " + speechLanguage() + ". Selecciona otra variante de idioma.";
                        break;
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                        reason = "Concede el permiso de micrófono a VCFR en los ajustes de Android.";
                        break;
                    case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                    case SpeechRecognizer.ERROR_AUDIO:
                        reason = "Comprueba el acceso al micrófono y cierra otras aplicaciones que lo estén usando.";
                        break;
                    default:
                        reason = "Comprueba el servicio de voz sin conexión y vuelve a activar el micrófono.";
                }
                status.setText("Error de voz " + error + ". " + reason);
            }
            @Override public void onResults(Bundle results) {
                if (recognizer != session) return;
                List<String> phrases = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String phrase = CommandParser.selectHypothesis(phrases, speechLanguage(), dictating);
                if (!phrase.isEmpty()) handleSpeech(phrase);
                else status.setText("El reconocedor no devolvió texto. Prueba diciendo «ayuda».");
                if (recognizer == session) handler.postDelayed(MainActivity.this::startRecognition, 450);
            }
            @Override public void onPartialResults(Bundle partialResults) { }
            @Override public void onEvent(int eventType, Bundle params) { }
        });
        startRecognition();
    }

    private void startRecognition() {
        if (!listening || recognizer == null || isFinishing()) return;
        String language = speechLanguage();
        Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        request.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        request.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        try { recognizer.startListening(request); }
        catch (RuntimeException unavailable) {
            stopListening();
            status.setText("El servicio de voz local no pudo iniciar la escucha. Comprueba el permiso del micrófono y el idioma instalado.");
        }
    }

    private void explainDraftSelection() {
        int start = noteText.getSelectionStart(), end = noteText.getSelectionEnd();
        if (start < 0 || end < 0 || start == end) {
            noteText.setError("Selecciona en el borrador la frase que quieres explicar o abre un EPUB.");
            return;
        }
        explainPhrase(noteText.getText().subSequence(Math.min(start, end), Math.max(start, end)).toString());
    }

    private void explainPhrase(String sentence) {
        if (listening) stopListening();
        explanation.explain(sentence);
    }

    private void handleSpeech(String phrase) {
        String language = speechLanguage();
        String command = CommandParser.parse(phrase, language);
        if (dictating) {
            dictating = false;
            saveNote(phrase);
            return;
        }
        switch (command) {
            case "pause": sendMediaCommand("pause"); break;
            case "play": sendMediaCommand("play"); break;
            case "next": sendMediaCommand("next"); break;
            case "previous": sendMediaCommand("previous"); break;
            case "save": saveNote(noteText.getText().toString()); break;
            case "dictate":
                dictating = true;
                status.setText("Di ahora el texto de tu nota; se guardará en cuanto termine la frase.");
                break;
            case "highlight_sentence":
                // Mantener la escucha: Readest puede estar en primer plano y el usuario puede
                // decir «subraya esta frase» mientras la lectura en voz alta está activa.
                if (selectedSession == null) {
                    status.setText("Sin sesión multimedia activa. Conecta un reproductor y actualiza la lista.");
                    reader.highlight();
                    break;
                }
                boolean isReadest = readestSessionPackages.contains(selectedSession.getPackageName());
                String readestSentence = readestSentenceIfReadest(isReadest);
                if (isReadest) {
                    if (readestSentence == null || readestSentence.isEmpty()) {
                        status.setText("Readest no estaba pronunciando una frase. Asegúrate de que la lectura en voz alta esté activa.");
                        break;
                    }
                    String bookKey = reader != null ? reader.bookKey() : "";
                    String cfi = findCFIInBook(bookKey, readestSentence);
                    if (cfi != null) {
                        openReadestAtCfi(cfi);
                        // La frase llegó de Readest: no exportar una selección anterior de VCFR.
                        break;
                    } else {
                        status.setText("Frase leída pero no se pudo localizar en el libro. Revisa la posición.");
                        break;
                    }
                }
                // Sesión no es Readest: el comando funciona con el libro de VCFR.
                reader.highlight();
                break;
            case "explain_sentence":
                if (reader.hasBook()) reader.explain();
                else explainDraftSelection();
                break;
            case "desktop_reader":
                dictating = false;
                status.setText("Abre el libro en el lector de escritorio de VCFR para oír notas al pie "
                        + "o explicar el último párrafo leído. Aquí puedes guardar el texto que compartas.");
                break;
            case "help":
                status.setText("Órdenes: pausa, continúa, siguiente frase, frase anterior, guarda nota, dicta una nota, subraya esta frase, explica esta frase.");
                break;
            default:
                status.setText("No reconocí una orden. Di «ayuda» para ver la lista.");
        }
    }

    private void stopListening() {
        listening = false;
        dictating = false;
        handler.removeCallbacksAndMessages(null);
        if (spanishSpeech != null) {
            spanishSpeech.close();
            spanishSpeech = null;
        }
        if (recognizer != null) {
            SpeechRecognizer previous = recognizer;
            recognizer = null;
            previous.destroy();
        }
        updateSpeechAvailability();
        if (listenButton != null) listenButton.setText("Activar micrófono mientras VCFR está abierto");
        if (status != null) status.setText("Micrófono apagado.");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_AUDIO && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) toggleListening();
        else if (requestCode == REQUEST_AUDIO) status.setText("Sin permiso de micrófono no se inicia la escucha; puedes usar notas escritas.");
    }

    @Override
    protected void onStop() {
        visible = false;
        // MANTENER la escucha activa cuando Readest está en primer plano: el usuario puede decir
        // «subraya esta frase» sin cerrar VCFR. onDestroy() sigue apagando al terminar la app.
        if (listening) {
            // No apagar: el usuario puede volver a usar el micrófono sin volver a activarlo.
            // La escucha se detiene explícitamente con el botón o al destruir la actividad.
        }
        explanation.cancel();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopListening();
        reader.close();
        explanation.close();
        io.shutdown();
        super.onDestroy();
    }

    /** Busca el CFI del libro VCFR en el texto de la frase leída por Readest. */
    private String findCFIInBook(String bookKey, String readestSentence) {
        if (bookKey == null || bookKey.isEmpty()) {
            status.setText("Abre un EPUB antes de usar «subraya esta frase».");
            return null;
        }
        if (readestSentence == null || readestSentence.isEmpty()) {
            status.setText("La frase leída por Readest está vacía.");
            return null;
        }
        try {
            File book = reader.bookFile(bookKey);
            if (!book.isFile()) {
                status.setText("El libro en VCFR no existe aún. Abre un EPUB.");
                return null;
            }
            EpubBook bookDoc = EpubBook.open(book);
            List<String> chapters = bookDoc.chapterTitles();
            for (int n = 0; n < chapters.size(); n++) {
                String chapterText = bookDoc.chapterText(n);
                if (chapterText.contains(readestSentence)) {
                    // Conservar un ancla inequívoco: regresar la frase y el capítulo.
                    return "vcfr:" + bookKey + ":" + n + ":" + sha1(readestSentence);
                }
            }
            status.setText("La frase leída por Readest no fue encontrada en el libro de VCFR. Verifica la lectura.");
            return null;
        } catch (Exception error) {
            status.setText("No se pudo localizar la frase en el libro: " + error.getMessage());
            return null;
        }
    }

    /** Abre Readest en la posición CFI indicada usando un deep link. */
    private void openReadestAtCfi(String cfi) {
        if (cfi == null || cfi.isEmpty()) {
            status.setText("No hay una posición para abrir en Readest.");
            return;
        }
        String bookKey = reader != null ? reader.bookKey() : "";
        // La URI de Readest: readest://book/{hash}?cfi=... (cfi es la ancla interna VCFR)
        String deepLink = "readest://book/" + (bookKey.isEmpty() ? "" : bookKey) + "/?cfi=" + cfi;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(deepLink));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            status.setText("Leyendo la frase marcada en Readest en su propia app.");
        } catch (Exception error) {
            status.setText("No se pudo abrir Readest en la ubicación: " + error.getMessage());
        }
    }

    /** SHA-1 simple para generar un ancla inequívoco. */
    private String sha1(String input) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
    }
}
