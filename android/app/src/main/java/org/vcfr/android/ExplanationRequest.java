package org.vcfr.android;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** One consented request. Redirects must never forward the text or bearer credential. */
final class ExplanationRequest {
    private HttpURLConnection connection;
    private boolean cancelled;

    static URI endpoint(String value) {
        URI uri;
        try {
            uri = URI.create(value.trim());
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Introduce la URL completa de la API.");
        }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getRawQuery() != null
                || uri.getFragment() != null || uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new IllegalArgumentException("Introduce una URL de API sin clave, consulta ni fragmento.");
        }
        boolean loopback = "127.0.0.1".equals(uri.getHost()) && "http".equalsIgnoreCase(uri.getScheme());
        if (!loopback && !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("Usa HTTPS o HTTP en 127.0.0.1 para un servidor local.");
        }
        return uri;
    }

    synchronized void cancel() {
        cancelled = true;
        if (connection != null) connection.disconnect();
    }

    String post(URI endpoint, String token, String json) throws IOException {
        HttpURLConnection conn;
        synchronized (this) {
            if (cancelled) throw new IOException("Solicitud cancelada.");
            conn = (HttpURLConnection) endpoint.toURL().openConnection();
            connection = conn;
        }
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(45000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            if (!token.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + token);
            byte[] payload = json.getBytes(StandardCharsets.UTF_8);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = conn.getOutputStream()) {
                // Cancellation can arrive while DNS or the TLS handshake is in progress.
                synchronized (this) {
                    if (cancelled) throw new IOException("Solicitud cancelada.");
                }
                out.write(payload);
            }
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new HttpFailure(status);
            }
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[4096];
                int count;
                while ((count = in.read(chunk)) != -1) {
                    if (data.size() + count > 256 * 1024) throw new IOException("Respuesta demasiado larga.");
                    data.write(chunk, 0, count);
                }
                return data.toString("UTF-8");
            }
        } finally {
            synchronized (this) { connection = null; }
            conn.disconnect();
        }
    }

    static final class HttpFailure extends IOException {
        final int status;
        HttpFailure(int status) {
            super("HTTP " + status);
            this.status = status;
        }
    }
}
