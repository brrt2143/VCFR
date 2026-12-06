package org.vcfr.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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

import java.io.FileNotFoundException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import org.json.JSONException;
import org.json.JSONObject;

/** Android companion: share reader text, control opted-in media sessions, and dictate notes. */
public final class MainActivity extends Activity {
    private static final int REQUEST_AUDIO = 70;
    private static final int REQUEST_NOTE = 71;
    private static final int REQUEST_NOTIFICATION_ACCESS = 72;
    private static final int REQUEST_CREATE_NOTE = 73;
    private static final String PREFS = "vcfr-android";
    private static final String STATE_DRAFT = "draft-text";
    private static final String STATE_SOURCE = "draft-source";
    private static final String STATE_CAPTURE_BODY = "capture-body";
    private static final String STATE_CAPTURE_SOURCE = "capture-source";
    private static final String STATE_CAPTURE_FROM_DRAFT = "capture-from-draft";
    private static final String[] NOTE_MIME_TYPES = {"text/markdown", "text/plain"};
    private static final String NOTE_URI_KEY = "note-uri";
    private static final String PENDING_WRITE = "pending-capture-write";
    private static final String LAST_WRITE_TARGET = "last-capture-target";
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
    private boolean listenAfterPermission;
    private Capture saveAfterPick;
    private boolean saveInFlight;
    private String noteName;
    private String sharedSource = "";
    private BookReader reader;
    private PhraseExplanation explanation;
    private Uri noteUri;
    private SharedPreferences preferences;

    private static final class Capture {
        final String id, timestamp, body, source, draftPrefix;

        Capture(String body, String source, boolean fromDraft) {
            this(UUID.randomUUID().toString(), new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
                    .format(new Date()), body, source, fromDraft ? "" : null);
        }

        Capture(String id, String timestamp, String body, String source, String draftPrefix) {
            this.id = id;
            this.timestamp = timestamp;
            this.body = body;
            this.source = source;
            this.draftPrefix = draftPrefix;
        }

        Capture withDraftPrefix(String prefix) {
            return new Capture(id, timestamp, body, source, prefix);
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        String storedUri = preferences.getString(NOTE_URI_KEY, null);
        if (storedUri != null) noteUri = Uri.parse(storedUri);
        explanation = new PhraseExplanation(this);
        buildScreen(savedInstanceState != null);
        if (savedInstanceState != null) {
            sharedSource = savedInstanceState.getString(STATE_SOURCE, "");
            String draft = savedInstanceState.getString(STATE_DRAFT, "");
            if (noteText != null && !draft.isEmpty()) noteText.setText(draft);
            String pending = savedInstanceState.getString(STATE_CAPTURE_BODY);
            if (pending != null) {
                saveAfterPick = new Capture(pending, savedInstanceState.getString(STATE_CAPTURE_SOURCE, ""),
                        savedInstanceState.getBoolean(STATE_CAPTURE_FROM_DRAFT));
            }
            status.setText("Recuperamos la captura que quedó pendiente.");
        } else {
            receiveSharedText(getIntent());
        }
        if (noteUri == null) {
            String target = preferences.getString(LAST_WRITE_TARGET, null);
            Capture pending = target == null ? null : pendingCapture(Uri.parse(target));
            if (pending != null) {
                restoreDraftForRetry(pending.body);
                status.setText("Se recuperó la captura pendiente. Elige una nota para guardarla.");
            }
        }
        updateNoteLocation();
        updateSpeechAvailability();
        reader.retryPending();
    }

    private void buildScreen(boolean restorePicker) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(24));
        page.setBackgroundColor(0xff101c28);
        scroll.addView(page);
        setContentView(scroll);

        String appLabel = getApplicationInfo().loadLabel(getPackageManager()).toString();
        TextView logo = label(appLabel, 30, 0xfff2f7fa, true);
        page.addView(logo);
        page.addView(label("Voice Command For Readest · Android", 15, 0xffa9c0ce, false));
        page.addView(label("Abre un EPUB para subrayar y explicar frases, o comparte una selección desde tu lector.", 15, 0xffe0e8ee, false), gap(12));

        status = label("Listo.", 14, 0xff55d6be, false);
        reader = new BookReader(this, page, io, restorePicker, new BookReader.Host() {
            public Uri noteUri() { return MainActivity.this.noteUri; }
            public void chooseNote() { launchNotePicker(false); }
            public void chooseRecoveryNote(Runnable beginPick) { choosePendingNote(beginPick); }
            public String noteDisplayName(Uri note) { return queryDisplayName(note); }
            public void explain(String sentence) { explainPhrase(sentence); }
            public void status(String message) { status.setText(message); }
        });

        if (hasMediaControls()) buildMediaControls(page);

        section(page, "CAPTURA DE TEXTO");
        page.addView(label("En tu lector, usa Compartir y elige «" + appLabel + "» para traer el fragmento seleccionado.",
                14, 0xffcad8e0, false), gap(4));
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
        languagePicker = spinner();
        languagePicker.setContentDescription("Idioma de las órdenes por voz");
        languagePicker.setAdapter(spinnerAdapter(Arrays.asList(LANGUAGE_LABELS)));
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

    private boolean hasMediaControls() {
        ComponentName listener = new ComponentName(this, MediaAccessService.class);
        try {
            return getPackageManager().getServiceInfo(listener, 0).enabled;
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    private void buildMediaControls(LinearLayout page) {
        section(page, "LECTOR Y MEDIOS");
        Button permission = button("Conectar controles multimedia");
        permission.setOnClickListener(v -> requestMediaAccess());
        page.addView(permission, gap(6));
        sessionPicker = spinner();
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
        if (saveAfterPick != null) {
            outState.putString(STATE_CAPTURE_BODY, saveAfterPick.body);
            outState.putString(STATE_CAPTURE_SOURCE, saveAfterPick.source);
            outState.putBoolean(STATE_CAPTURE_FROM_DRAFT, saveAfterPick.draftPrefix != null);
        }
    }

    private void choosePendingNote(Runnable beginPick) {
        if (saveAfterPick != null || saveInFlight) {
            reader.completeNotePick(null);
            status.setText("Termina el guardado del borrador antes de retomar una cita. La cita sigue pendiente.");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Guardar la cita en Markdown")
            .setItems(new String[]{"Añadir a una nota existente…", "Crear una nota con esta cita…"},
                (dialog, choice) -> {
                    beginPick.run();
                    launchNotePicker(choice == 1);
                })
            .setNegativeButton("Cancelar", (dialog, which) -> reader.completeNotePick(null))
            .setOnCancelListener(dialog -> reader.completeNotePick(null)).show();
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
            cancelPendingCapture();
            reader.completeNotePick(null);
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
            cancelPendingCapture();
            reader.completeNotePick(null);
            status.setText("Selección de nota cancelada: tu texto sigue intacto en VCFR.");
            return;
        }
        Uri picked = data.getData();
        int needed = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if ((data.getFlags() & needed) != needed) {
            cancelPendingCapture();
            reader.completeNotePick(null);
            status.setText("La nota requiere permiso de lectura y escritura. Tu contenido se conserva en VCFR.");
            return;
        }
        boolean persisted = true;
        try {
            getContentResolver().takePersistableUriPermission(picked,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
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
        Capture pending = saveAfterPick;
        saveAfterPick = null;
        if (pending != null) saveCapture(pending);
        reader.completeNotePick(noteUri);
        reader.retryPending();
    }

    private void cancelPendingCapture() {
        Capture pending = saveAfterPick;
        saveAfterPick = null;
        if (pending != null && pending.draftPrefix == null) restoreDraftForRetry(pending.body);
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
            Uri target = noteUri;
            submit(() -> {
                String name = queryDisplayName(target);
                if (name == null) return;
                runOnUiThread(() -> {
                    if (!target.equals(noteUri)) return;
                    noteName = name;
                    updateNoteLocation();
                });
            });
        }
    }

    private String fallbackNoteLabel() {
        String segment = noteUri == null ? null : noteUri.getLastPathSegment();
        return segment == null || segment.trim().isEmpty() ? "documento seleccionado" : segment;
    }

    private String queryDisplayName(Uri target) {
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
        saveCapture(new Capture(content.trim(), sharedSource, true));
    }

    private void saveCapture(Capture capture) {
        if (capture.body.isEmpty()) { status.setText("No hay texto para guardar."); return; }
        if (saveInFlight || saveAfterPick != null) {
            if (capture.draftPrefix == null) restoreDraftForRetry(capture.body);
            status.setText("Ya hay un guardado en curso; el borrador se conserva.");
            return;
        }
        if (noteUri == null) {
            saveAfterPick = capture;
            status.setText("Elige o crea tu nota Markdown; el guardado continúa solo al volver.");
            launchNotePicker(false);
            return;
        }
        Capture retry = pendingCapture(noteUri);
        if (retry != null) {
            if (retry.body.equals(capture.body) && capture.draftPrefix != null && retry.draftPrefix == null) {
                retry = retry.withDraftPrefix(capture.draftPrefix);
            } else if (!retry.body.equals(capture.body) && capture.draftPrefix == null) {
                restoreDraftForRetry(capture.body);
            }
            status.setText("Completando la captura que quedó pendiente antes de guardar más texto.");
            startCapture(noteUri, retry);
            return;
        }
        startCapture(noteUri, capture);
    }

    private static String captureKey(Uri target) {
        return PENDING_WRITE + "/" + target;
    }

    private Capture pendingCapture(Uri target) {
        if (target == null) return null;
        Capture capture = decodeCapture(preferences.getString(captureKey(target), null), target);
        return capture != null ? capture : decodeCapture(preferences.getString(PENDING_WRITE, null), target);
    }

    private static Capture decodeCapture(String stored, Uri target) {
        if (stored == null) return null;
        try {
            JSONObject record = new JSONObject(stored);
            if (!target.toString().equals(record.getString("target"))) return null;
            String prefix = record.has("prefix") && !record.isNull("prefix") ? record.getString("prefix")
                    : record.optBoolean("draft") ? "" : null;
            return new Capture(record.getString("id"), record.getString("date"), record.getString("body"),
                    record.getString("source"), prefix);
        } catch (JSONException error) {
            return null;
        }
    }

    private boolean storeCapture(Uri target, Capture capture) {
        try {
            JSONObject record = new JSONObject().put("target", target.toString()).put("id", capture.id)
                    .put("date", capture.timestamp).put("body", capture.body).put("source", capture.source)
                    .put("prefix", capture.draftPrefix == null ? JSONObject.NULL : capture.draftPrefix);
            return preferences.edit().putString(captureKey(target), record.toString())
                    .putString(LAST_WRITE_TARGET, target.toString()).commit();
        } catch (JSONException error) {
            return false;
        }
    }

    private void startCapture(Uri target, Capture capture) {
        if (!storeCapture(target, capture)) {
            restoreDraftForRetry(capture.body);
            status.setText("No se pudo conservar la captura para reintentar. El texto permanece en el editor.");
            return;
        }
        saveInFlight = true;
        submit(() -> appendCapture(target, capture));
    }

    /** Añade o completa una captura identificada sin reescribir la nota. */
    private void appendCapture(Uri destination, Capture capture) {
        try {
            HighlightMarkdown.exportCapture(getContentResolver(), destination, capture.id,
                    capture.timestamp, capture.source, capture.body);
            runOnUiThread(() -> {
                saveInFlight = false;
                if (!visible || isDestroyed() || isFinishing()) return;
                Capture current = pendingCapture(destination);
                if (current == null || !current.id.equals(capture.id)) return;
                SharedPreferences.Editor update = preferences.edit().remove(captureKey(destination));
                if (destination.toString().equals(preferences.getString(LAST_WRITE_TARGET, null))) {
                    update.remove(LAST_WRITE_TARGET);
                }
                Capture legacy = decodeCapture(preferences.getString(PENDING_WRITE, null), destination);
                if (legacy != null && legacy.id.equals(capture.id)) update.remove(PENDING_WRITE);
                update.commit();
                dropSavedBody(capture);
                status.setText("Fragmento añadido a " + (noteName != null ? noteName : fallbackNoteLabel()) + ".");
            });
        } catch (Exception error) {
            runOnUiThread(() -> {
                saveInFlight = false;
                if (visible && !isDestroyed() && !isFinishing()) onAppendFailed(destination, capture, error);
            });
        }
    }

    private void onAppendFailed(Uri target, Capture capture, Exception error) {
        String prefix = restoreDraftForRetry(capture.body);
        Capture current = pendingCapture(target);
        if (prefix != null && current != null && current.id.equals(capture.id)) {
            storeCapture(target, current.withDraftPrefix(prefix));
        }
        boolean revoked = error instanceof SecurityException || error instanceof FileNotFoundException;
        if (revoked) {
            status.setText("La nota elegida ya no es accesible (movida o permiso revocado). Vuelve a elegirla o crea otra; tu texto se conserva aquí.");
        } else {
            status.setText("No se guardó: " + error.getMessage() + " Tu texto se conserva aquí para reintentarlo.");
        }
    }

    /** Devuelve el texto que había que guardar al borrador para que el reintento no lo pierda. */
    private String restoreDraftForRetry(String body) {
        if (noteText == null || body == null || body.isEmpty()) return null;
        String current = noteText.getText().toString().trim();
        if (current.equals(body) || current.startsWith(body + "\n\n") || current.endsWith("\n\n" + body)) return null;
        if (!current.isEmpty()) sharedSource = "";
        noteText.setText(current.isEmpty() ? body : current + "\n\n" + body);
        return current;
    }

    /** Al lograr el guardado, retira del borrador solo el fragmento añadido; el resto del borrador permanece. */
    private void dropSavedBody(Capture capture) {
        String before = noteText.getText().toString();
        String after = MarkdownNoteWriter.removeSavedCapture(before, capture.draftPrefix, capture.body);
        if (!before.equals(after)) noteText.setText(after);
        if (after.isEmpty()) sharedSource = "";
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
    protected void onResume() {
        super.onResume();
        visible = true;
        if (listenAfterPermission) {
            listenAfterPermission = false;
            toggleListening();
        }
        Capture pending = pendingCapture(noteUri);
        if (!saveInFlight && pending != null) startCapture(noteUri, pending);
        refreshSessions();
    }

    private void refreshSessions() {
        if (sessionPicker == null) return;
        ComponentName listener = new ComponentName(this, MediaAccessService.class);
        NotificationManager notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (!notifications.isNotificationListenerAccessGranted(listener)) {
            selectedSession = null;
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
        sessionPicker.setAdapter(spinnerAdapter(sessionLabels));
    }

    private Spinner spinner() {
        Spinner spinner = new Spinner(this);
        spinner.setMinimumHeight(dp(48));
        spinner.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffa9c0ce));
        return spinner;
    }

    private ArrayAdapter<String> spinnerAdapter(List<String> items) {
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int position, View view, ViewGroup parent) {
                TextView selected = (TextView) super.getView(position, view, parent);
                selected.setTextColor(0xfff2f7fa);
                selected.setSingleLine(false);
                selected.setEllipsize(null);
                return selected;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private void showMediaMetadata() {
        if (activeMedia == null) return;
        if (selectedSession == null) { activeMedia.setText("Sin sesión multimedia seleccionada."); return; }
        MediaMetadata metadata = selectedSession.getMetadata();
        CharSequence title = metadata == null ? null : metadata.getText(MediaMetadata.METADATA_KEY_TITLE);
        activeMedia.setText("Reproductor: " + selectedSession.getPackageName() + (title == null ? "" : " · " + title));
    }

    private void sendMediaCommand(String command) {
        if (sessionPicker == null) {
            status.setText("Los controles del reproductor no están disponibles en esta versión. Di «ayuda» para ver las órdenes.");
            return;
        }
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
        if (!visible || !listening) return;
        String language = speechLanguage();
        String command = CommandParser.parse(phrase, language);
        if (dictating) {
            dictating = false;
            saveCapture(new Capture(phrase.trim(), "", false));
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
                if (selectedSession != null && readestSessionPackages.contains(selectedSession.getPackageName())) {
                    status.setText("Comparte la frase desde Readest y confirma el subrayado en el EPUB de VCFR.");
                } else {
                    reader.highlight();
                }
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
                String mediaCommands = sessionPicker == null ? "" : "pausa, continúa, siguiente frase, frase anterior, ";
                status.setText("Órdenes: " + mediaCommands + "guarda nota, dicta una nota, subraya esta frase, explica esta frase.");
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
        if (requestCode != REQUEST_AUDIO) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (visible) toggleListening();
            else listenAfterPermission = true;
        } else {
            status.setText("Sin permiso de micrófono no se inicia la escucha; puedes usar notas escritas.");
        }
    }

    @Override
    protected void onPause() {
        visible = false;
        if (listening) stopListening();
        explanation.cancel();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopListening();
        reader.close();
        explanation.close();
        io.shutdown();
        super.onDestroy();
    }

}
