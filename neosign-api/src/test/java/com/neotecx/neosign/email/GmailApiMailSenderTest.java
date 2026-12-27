package com.neotecx.neosign.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class GmailApiMailSenderTest {

    @Test
    void sendsMimeMessageWithAttachment() throws Exception {

        ObjectMapper mapper = new ObjectMapper();

        AtomicReference<String> requestBody =
            new AtomicReference<>();

        AtomicReference<String> authorization =
            new AtomicReference<>();

        HttpServer server = HttpServer.create(
            new InetSocketAddress("127.0.0.1", 0), 0
        );

        server.createContext("/token", exchange -> {
            exchange.getRequestBody().readAllBytes();

            byte[] body = """
                {"access_token":"test-access-token","expires_in":3600}
                """.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders()
                .set("Content-Type", "application/json");

            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.createContext("/send", exchange -> {
            authorization.set(
                exchange.getRequestHeaders()
                    .getFirst("Authorization")
            );

            requestBody.set(new String(
                exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8
            ));

            byte[] body = "{\"id\":\"test-message\"}"
                .getBytes(StandardCharsets.UTF_8);

            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.start();

        try {
            String base = "http://127.0.0.1:"
                + server.getAddress().getPort();

            var sender = new GmailApiMailConfiguration.GmailSender(
                mapper,
                "test-client",
                "test-secret",
                "test-refresh-token",
                URI.create(base + "/token"),
                URI.create(base + "/send")
            );

            MimeMessage message = sender.createMimeMessage();

            MimeMessageHelper helper =
                new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom("sender@example.test");
            helper.setTo("recipient@example.test");
            helper.setSubject("NeoSign test");
            helper.setText("Please sign", "<p>Please sign</p>");

            byte[] pdf = "%PDF-1.4\nTest document"
                .getBytes(StandardCharsets.UTF_8);

            helper.addAttachment(
                "document.pdf",
                new ByteArrayResource(pdf)
            );

            sender.send(message);

            assertEquals(
                "Bearer test-access-token",
                authorization.get()
            );

            assertNotNull(requestBody.get());

            byte[] decoded = Base64.getUrlDecoder().decode(
                mapper.readTree(requestBody.get())
                    .path("raw").asText()
            );

            MimeMessage received = new MimeMessage(
                Session.getInstance(new Properties()),
                new ByteArrayInputStream(decoded)
            );

            assertEquals("NeoSign test", received.getSubject());

            Part attachment = findAttachment(received);
            assertNotNull(attachment);

            assertArrayEquals(
                pdf,
                attachment.getInputStream().readAllBytes()
            );

        } finally {
            server.stop(0);
        }
    }

    private Part findAttachment(Part part) throws Exception {
        if ("document.pdf".equals(part.getFileName())) {
            return part;
        }

        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();

            for (int i = 0; i < multipart.getCount(); i++) {
                Part result = findAttachment(
                    multipart.getBodyPart(i)
                );

                if (result != null) {
                    return result;
                }
            }
        }

        return null;
    }
}