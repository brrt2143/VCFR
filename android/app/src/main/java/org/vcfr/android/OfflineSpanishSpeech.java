package org.vcfr.android;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.StorageService;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

/** One foreground microphone session using the Spanish model bundled in the APK. */
final class OfflineSpanishSpeech implements AutoCloseable {
    interface Listener {
        void onReady();
        void onPhrase(String text);
        boolean isDictating();
        void onFailure(String message);
    }

    // Serial sessions prevent racing asset extraction or opening two microphones on a rapid restart.
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final int SAMPLE_RATE = 16000;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private volatile boolean closed;
    private boolean started;
    private AudioRecord recorder;

    OfflineSpanishSpeech(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    void start() {
        if (started || closed) return;
        started = true;
        WORKER.execute(this::listen);
    }

    private void listen() {
        if (closed) return;
        try {
            String path = StorageService.sync(context, "model-es", "vcfr-speech");
            if (closed) return;
            try (Model model = new Model(path);
                 Recognizer commands = new Recognizer(model, SAMPLE_RATE, CommandParser.spanishGrammar());
                 Recognizer dictation = new Recognizer(model, SAMPLE_RATE)) {
                capture(commands, dictation);
            }
        } catch (Exception | LinkageError error) {
            String reason = error.getLocalizedMessage();
            main.post(() -> {
                if (!closed) listener.onFailure("No se pudo iniciar o mantener la escucha en español. "
                        + (reason == null ? "Revisa el permiso de micrófono y el espacio disponible." : reason));
            });
        }
    }

    @SuppressLint("MissingPermission") // MainActivity obtains RECORD_AUDIO before starting this session.
    private void capture(Recognizer commands, Recognizer dictation) throws Exception {
        int channel = AudioFormat.CHANNEL_IN_MONO;
        int format = AudioFormat.ENCODING_PCM_16BIT;
        int minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, channel, format);
        if (minimum <= 0) throw new IOException("El micrófono no admite audio mono a 16 kHz.");
        short[] samples = new short[SAMPLE_RATE / 10];
        synchronized (this) {
            if (closed) return;
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                    channel, format, Math.max(minimum, SAMPLE_RATE * 4));
        }
        try {
            synchronized (this) {
                if (closed) return;
                if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                    throw new IOException("No se pudo abrir el micrófono.");
                }
                recorder.startRecording();
                if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    throw new IOException("El micrófono está ocupado o bloqueado.");
                }
            }
            main.post(() -> { if (!closed) listener.onReady(); });
            Recognizer decoder = commands;
            while (!closed) {
                int count = recorder.read(samples, 0, samples.length);
                if (closed) return;
                if (count <= 0) throw new IOException("No se pudo leer el micrófono (" + count + ").");
                if (decoder.acceptWaveForm(samples, count)) {
                    String phrase = new JSONObject(decoder.getResult()).getString("text").trim();
                    if (!phrase.isEmpty()) {
                        // The command updates dictation state on the UI thread. Keep subsequent audio
                        // buffered in AudioRecord until we know which decoder should consume it.
                        FutureTask<Boolean> deliver = new FutureTask<>(() -> {
                            if (closed) return false;
                            listener.onPhrase(phrase);
                            return !closed && listener.isDictating();
                        });
                        main.post(deliver);
                        decoder = deliver.get() ? dictation : commands;
                    }
                }
            }
        } finally {
            synchronized (this) {
                recorder.release();
                recorder = null;
            }
        }
    }

    @Override public synchronized void close() {
        closed = true;
        listener = null;
        // Wake a blocked read. The worker owns the release of the recorder and both native handles.
        if (recorder != null && recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
            try { recorder.stop(); } catch (IllegalStateException ignored) { }
        }
    }
}
