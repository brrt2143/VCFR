package org.vcfr.android;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Run on the desktop JDK against an ephemeral loopback server with synthetic text. */
public final class ExplanationRequestTest {
    public static void main(String[] args) throws Exception {
        String[] forbidden = {"http://example.org/v1", "http://127.0.0.1.example.org/v1",
                "http://127.0.0.1@remote.example/v1", "https://user:password@remote.example/v1",
                "https://remote.example/v1?token=secret", "https://remote.example/v1#fragment",
                "file:///tmp/phrase", "https://remote.example:99999/v1"};
        for (String value : forbidden) {
            try { ExplanationRequest.endpoint(value); throw new AssertionError(value); }
            catch (IllegalArgumentException expected) { }
        }
        ExplanationRequest.endpoint("https://example.org/v1/chat/completions");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> received = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicInteger count = new AtomicInteger();
        server.createContext("/complete", exchange -> {
            count.incrementAndGet();
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] reply = "respuesta".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/complete");
            exchange.sendResponseHeaders(307, -1);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            URI target = ExplanationRequest.endpoint(base + "/complete");
            String payload = "{\"content\":\"¿Qué significa esta frase?\"}";
            String response = new ExplanationRequest().post(target, "synthetic", payload);
            if (!"respuesta".equals(response) || !payload.equals(received.get())
                    || !"Bearer synthetic".equals(authorization.get())) throw new AssertionError("HTTP request");
            try {
                new ExplanationRequest().post(ExplanationRequest.endpoint(base + "/redirect"), "synthetic", payload);
                throw new AssertionError("Redirect followed");
            } catch (ExplanationRequest.HttpFailure failure) {
                if (failure.status != 307) throw failure;
            }
            ExplanationRequest cancelled = new ExplanationRequest();
            cancelled.cancel();
            try { cancelled.post(target, "", payload); throw new AssertionError("Cancelled request sent"); }
            catch (IOException expected) { }
            if (count.get() != 1) throw new AssertionError("Unexpected requests: " + count.get());
            System.out.println("Explanation endpoint, UTF-8 payload, bearer, redirect and cancellation checks passed.");
        } finally { server.stop(0); }
    }
}
