package com.neotecx.neosign.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLSocketFactory;
import org.junit.jupiter.api.Test;

class PinnedHttpPosterTest {

    private static String readHead(InputStream in) throws IOException {
        StringBuilder head = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            head.append((char) c);
            if (head.length() >= 4 && head.substring(head.length() - 4).equals("\r\n\r\n")) {
                break;
            }
        }
        return head.toString();
    }

    @Test
    void postsOverPinnedAddressAndReturnsStatus() throws Exception {
        AtomicReference<String> captured = new AtomicReference<>("");
        try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            Thread responder = new Thread(() -> {
                try (Socket client = server.accept()) {
                    String head = readHead(client.getInputStream());
                    int length = Integer.parseInt(head.lines()
                        .filter(l -> l.toLowerCase().startsWith("content-length:"))
                        .findFirst().orElse("content-length: 0").split(":")[1].trim());
                    byte[] body = client.getInputStream().readNBytes(length);
                    captured.set(head + "|BODY|" + new String(body, StandardCharsets.UTF_8));
                    client.getOutputStream().write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII));
                    client.getOutputStream().flush();
                } catch (IOException ignored) {
                    // Test server failures surface as assertion failures on the captured value.
                }
            });
            responder.start();

            var target = new WebhookUrlPolicy.ResolvedTarget(
                URI.create("http://127.0.0.1:" + server.getLocalPort() + "/hook?x=1"),
                List.of(InetAddress.getLoopbackAddress()));
            var poster = new PinnedHttpPoster((SSLSocketFactory) SSLSocketFactory.getDefault(), 2000, 2000);
            var result = poster.post(target, Map.of("X-NeoSign-Event-Id", "evt-1"),
                "{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
            responder.join(5000);

            assertEquals(204, result.statusCode());
            String seen = captured.get();
            assertTrue(seen.startsWith("POST /hook?x=1 HTTP/1.1"), seen);
            assertTrue(seen.contains("X-NeoSign-Event-Id: evt-1"), seen);
            assertTrue(seen.endsWith("|BODY|{\"ok\":true}"), seen);
        }
    }

    @Test
    void closedPortIsReportedAsNetworkError() throws Exception {
        int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = probe.getLocalPort();
        }
        var target = new WebhookUrlPolicy.ResolvedTarget(
            URI.create("http://127.0.0.1:" + closedPort + "/hook"), List.of(InetAddress.getLoopbackAddress()));
        var poster = new PinnedHttpPoster((SSLSocketFactory) SSLSocketFactory.getDefault(), 1000, 1000);
        PinnedHttpPoster.TransportException ex = assertThrows(PinnedHttpPoster.TransportException.class,
            () -> poster.post(target, Map.of(), new byte[0]));
        assertEquals("NETWORK_ERROR", ex.outcome());
    }

    @Test
    void headerInjectionIsRejected() {
        var target = new WebhookUrlPolicy.ResolvedTarget(
            URI.create("http://127.0.0.1:1/hook"), List.of(InetAddress.getLoopbackAddress()));
        var poster = new PinnedHttpPoster((SSLSocketFactory) SSLSocketFactory.getDefault(), 500, 500);
        assertThrows(IllegalArgumentException.class,
            () -> poster.post(target, Map.of("X-Bad", "a\r\nInjected: 1"), new byte[0]));
    }
}
