package com.neotecx.neosign.webhook;

import com.neotecx.neosign.crypto.SecretCipher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class WebhookSecurityTest {

    private static final WebhookUrlPolicy.HostResolver NO_DNS = host -> {
        throw new UnknownHostException(host);
    };

    private static WebhookUrlPolicy.HostResolver resolvingTo(String host, String ip) {
        return requested -> {
            if (!requested.equals(host)) {
                throw new UnknownHostException(requested);
            }
            return new InetAddress[] {InetAddress.getByName(ip)};
        };
    }

    private static void rejects(String url) {
        assertThrows(WebhookUrlPolicy.UnsafeDestinationException.class,
            () -> WebhookUrlPolicy.validate(url, false, NO_DNS), url);
    }

    @Test
    void acceptsPublicHttpsLiteral() {
        var target = WebhookUrlPolicy.validate("https://8.8.8.8/hook", false, NO_DNS);
        assertEquals(1, target.addresses().size());
    }

    @Test
    void acceptsPublicHostnameResolvingToPublicAddress() {
        var target = WebhookUrlPolicy.validate("https://hooks.example.com/neosign", false,
            resolvingTo("hooks.example.com", "93.184.216.34"));
        assertEquals("93.184.216.34", target.addresses().get(0).getHostAddress());
    }

    @Test
    void rejectsPlainHttpByDefault() {
        rejects("http://8.8.8.8/hook");
        assertNotNull(WebhookUrlPolicy.validate("http://8.8.8.8/hook", true, NO_DNS));
    }

    @Test
    void rejectsUnsafeSchemesCredentialsAndPorts() {
        rejects("ftp://8.8.8.8/hook");
        rejects("file:///etc/passwd");
        rejects("https://user:pass@8.8.8.8/hook");
        rejects("https://8.8.8.8:8080/hook");
        rejects("https://8.8.8.8:22/hook");
    }

    @Test
    void rejectsLocalhostAndInternalNames() {
        rejects("https://localhost/hook");
        rejects("https://api.localhost/hook");
        rejects("https://printer.local/hook");
        rejects("https://metadata/hook");
        rejects("https://service.internal/hook");
    }

    @Test
    void rejectsLoopbackPrivateLinkLocalAndMetadataLiterals() {
        rejects("https://127.0.0.1/hook");
        rejects("https://127.8.9.10/hook");
        rejects("https://10.0.0.5/hook");
        rejects("https://172.16.4.4/hook");
        rejects("https://192.168.1.10/hook");
        rejects("https://169.254.169.254/latest/meta-data");
        rejects("https://0.0.0.0/hook");
        rejects("https://100.64.0.1/hook");
        rejects("https://100.100.100.200/hook");
        rejects("https://224.0.0.1/hook");
        rejects("https://240.0.0.1/hook");
    }

    @Test
    void rejectsUnsafeIpv6AndMappedAddresses() {
        rejects("https://[::1]/hook");
        rejects("https://[fe80::1]/hook");
        rejects("https://[fd00:ec2::254]/hook");
        rejects("https://[::ffff:127.0.0.1]/hook");
        rejects("https://[::ffff:10.1.2.3]/hook");
        rejects("https://[64:ff9b::a9fe:a9fe]/hook");
    }

    @Test
    void rejectsHostnameResolvingToLoopback() {
        assertThrows(WebhookUrlPolicy.UnsafeDestinationException.class,
            () -> WebhookUrlPolicy.validate("https://rebind.example.com/hook", false,
                resolvingTo("rebind.example.com", "127.0.0.1")));
    }

    @Test
    void rejectsMixedPublicAndPrivateAnswers() {
        WebhookUrlPolicy.HostResolver mixed = host -> new InetAddress[] {
            InetAddress.getByName("93.184.216.34"), InetAddress.getByName("10.0.0.7")};
        assertThrows(WebhookUrlPolicy.UnsafeDestinationException.class,
            () -> WebhookUrlPolicy.validate("https://split.example.com/hook", false, mixed));
    }

    @Test
    void rejectsMalformedAndWhitespaceUrls() {
        rejects(null);
        rejects("");
        rejects("https://exa mple.com/hook");
        rejects("https://8.8.8.8\\evil");
        rejects("not a url");
    }

    @Test
    void signatureRoundTripAndTamperDetection() {
        byte[] body = "{\"id\":\"e1\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String header = WebhookSigner.signatureHeader("whsec_test", 1_700_000_000L, body);
        assertTrue(WebhookSigner.verify("whsec_test", header, body, 1_700_000_100L, 300L));
        assertFalse(WebhookSigner.verify("whsec_other", header, body, 1_700_000_100L, 300L));
        byte[] tampered = "{\"id\":\"e2\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(WebhookSigner.verify("whsec_test", header, tampered, 1_700_000_100L, 300L));
        assertFalse(WebhookSigner.verify("whsec_test", header, body, 1_700_001_000L, 300L));
        assertFalse(WebhookSigner.verify("whsec_test", "t=abc,v1=00", body, 1_700_000_000L, 300L));
    }

    @Test
    void cipherRoundTripBindsContext() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        SecretCipher cipher = new SecretCipher(key);
        String stored = cipher.encrypt("whsec_secret_value", "tenant:1:subscription:9");
        assertFalse(stored.contains("whsec_secret_value"));
        assertEquals("whsec_secret_value", cipher.decrypt(stored, "tenant:1:subscription:9"));
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(stored, "tenant:2:subscription:9"));
    }

    @Test
    void cipherRejectsTamperingAndMissingKey() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        SecretCipher cipher = new SecretCipher(key);
        String stored = cipher.encrypt("value", "ctx");
        byte[] blob = Base64.getDecoder().decode(stored);
        blob[blob.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(blob);
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered, "ctx"));

        SecretCipher unconfigured = new SecretCipher("");
        assertFalse(unconfigured.isConfigured());
        assertThrows(IllegalStateException.class, () -> unconfigured.encrypt("value", "ctx"));
        assertThrows(IllegalArgumentException.class,
            () -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16])));
    }

    @Test
    void generatedSecretsAreUniquePrefixedAndHinted() {
        String first = SecretCipher.generateSecret();
        String second = SecretCipher.generateSecret();
        assertTrue(first.startsWith("whsec_"));
        assertFalse(first.equals(second));
        assertEquals(first.substring(first.length() - 4), SecretCipher.hint(first));
    }

    @Test
    void eventFilterIsValidatedAndNormalised() {
        assertEquals("invitation.issued,recipient.signed",
            WebhookEventTypes.normalizeFilter(java.util.List.of("recipient.signed", "invitation.issued", "recipient.signed")));
        assertThrows(IllegalArgumentException.class,
            () -> WebhookEventTypes.normalizeFilter(java.util.List.of("recipient.signed", "drop.table")));
        assertThrows(IllegalArgumentException.class, () -> WebhookEventTypes.normalizeFilter(java.util.List.of()));
    }
}
