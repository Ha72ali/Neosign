package com.neotecx.neosign.email;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = "neosign.email.transport",
    havingValue = "gmail-api"
)
public class GmailApiMailConfiguration {

    @Bean
    JavaMailSender gmailApiMailSender(
        ObjectMapper mapper,
        @Value("${NEOSIGN_GMAIL_CLIENT_ID}") String clientId,
        @Value("${NEOSIGN_GMAIL_CLIENT_SECRET}") String clientSecret,
        @Value("${NEOSIGN_GMAIL_REFRESH_TOKEN}") String refreshToken
    ) {
        return new GmailSender(
            mapper,
            clientId,
            clientSecret,
            refreshToken,
            URI.create("https://oauth2.googleapis.com/token"),
            URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send")
        );
    }

    static final class GmailSender extends JavaMailSenderImpl {

        private final ObjectMapper mapper;
        private final String clientId;
        private final String clientSecret;
        private final String refreshToken;
        private final URI tokenEndpoint;
        private final URI sendEndpoint;

        private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

        private String cachedToken;
        private Instant expiresAt = Instant.EPOCH;

        GmailSender(
            ObjectMapper mapper,
            String clientId,
            String clientSecret,
            String refreshToken,
            URI tokenEndpoint,
            URI sendEndpoint
        ) {
            this.mapper = mapper;
            this.clientId = required(clientId);
            this.clientSecret = required(clientSecret);
            this.refreshToken = required(refreshToken);
            this.tokenEndpoint = tokenEndpoint;
            this.sendEndpoint = sendEndpoint;

            setDefaultEncoding("UTF-8");
        }

        private static String required(String value) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(
                    "Missing Gmail OAuth configuration"
                );
            }
            return value;
        }

        private static String encode(String value) {
            return URLEncoder.encode(
                value, StandardCharsets.UTF_8
            );
        }

        private synchronized String accessToken()
                throws IOException, InterruptedException {

            if (cachedToken != null &&
                Instant.now().isBefore(expiresAt)) {
                return cachedToken;
            }

            String form =
                "grant_type=refresh_token"
                + "&client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&refresh_token=" + encode(refreshToken);

            HttpRequest request = HttpRequest.newBuilder(tokenEndpoint)
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type",
                        "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();

            HttpResponse<String> response = http.send(
                request,
                HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() / 100 != 2) {
                throw new MailSendException(
                    "Gmail OAuth failed: HTTP "
                    + response.statusCode()
                );
            }

            JsonNode json;

            try {
                json = mapper.readTree(response.body());
            } catch (IOException ex) {
                throw new MailSendException(
                    "Invalid Gmail OAuth response"
                );
            }

            cachedToken = json.path("access_token").asText("");

            if (cachedToken.isBlank()) {
                throw new MailSendException(
                    "Gmail access token missing"
                );
            }

            long lifetime = json.path("expires_in").asLong(3600);

            expiresAt = Instant.now().plusSeconds(
                Math.max(1, lifetime - 60)
            );

            return cachedToken;
        }

        private synchronized void invalidateToken(String used) {
            if (used.equals(cachedToken)) {
                cachedToken = null;
                expiresAt = Instant.EPOCH;
            }
        }

        private int submit(String payload, String token)
                throws IOException, InterruptedException {

            HttpRequest request = HttpRequest.newBuilder(sendEndpoint)
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

            return http.send(
                request,
                HttpResponse.BodyHandlers.discarding()
            ).statusCode();
        }

        @Override
        protected void doSend(
            MimeMessage[] messages,
            Object[] originalMessages
        ) {
            for (MimeMessage message : messages) {
                try {
                    message.saveChanges();

                    ByteArrayOutputStream output =
                        new ByteArrayOutputStream();

                    message.writeTo(output);

                    String raw = Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(output.toByteArray());

                    String payload = mapper.writeValueAsString(
                        Map.of("raw", raw)
                    );

                    String token = accessToken();
                    int status = submit(payload, token);

                    if (status == 401) {
                        invalidateToken(token);
                        status = submit(payload, accessToken());
                    }

                    if (status / 100 != 2) {
                        throw new MailSendException(
                            "Gmail delivery failed: HTTP " + status
                        );
                    }

                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new MailSendException(
                        "Gmail delivery interrupted"
                    );
                } catch (IOException | MessagingException ex) {
                    throw new MailSendException(
                        "Gmail message delivery failed"
                    );
                }
            }
        }
    }
}