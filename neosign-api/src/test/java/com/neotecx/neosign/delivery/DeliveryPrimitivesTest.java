package com.neotecx.neosign.delivery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.neotecx.neosign.email.EmailTemplates;
import org.junit.jupiter.api.Test;

class DeliveryPrimitivesTest {

    @Test
    void backoffGrowsExponentiallyAndIsCapped() {
        assertEquals(30, RetryBackoff.delaySeconds(1, 30, 3600, 0.5));
        assertEquals(120, RetryBackoff.delaySeconds(3, 30, 3600, 0.5));
        assertEquals(3600, RetryBackoff.delaySeconds(20, 30, 3600, 0.5));
        assertEquals(24, RetryBackoff.delaySeconds(1, 30, 3600, 0.0));
        assertEquals(36, RetryBackoff.delaySeconds(1, 30, 3600, 0.99));
    }

    @Test
    void backoffRejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> RetryBackoff.delaySeconds(0, 30, 3600, 0.5));
        assertThrows(IllegalArgumentException.class, () -> RetryBackoff.delaySeconds(1, 0, 3600, 0.5));
        assertThrows(IllegalArgumentException.class, () -> RetryBackoff.delaySeconds(1, 30, 10, 0.5));
        assertThrows(IllegalArgumentException.class, () -> RetryBackoff.delaySeconds(1, 30, 3600, 1.0));
    }

    @Test
    void sanitizerRedactsSensitiveFragments() {
        String raw = "SMTP failed for alice@example.com via https://smtp.internal.example/x?key=abc "
            + "Authorization: Bearer abc.def.ghi password=hunter2 "
            + "token ZmFrZVRva2VuVmFsdWVUaGF0SXNMb25nRW5vdWdoMTIzNDU2";
        String clean = ErrorSanitizer.sanitize(raw);
        assertFalse(clean.contains("alice@example.com"));
        assertFalse(clean.contains("smtp.internal"));
        assertFalse(clean.contains("hunter2"));
        assertFalse(clean.contains("abc.def.ghi"));
        assertFalse(clean.contains("ZmFrZVRva2Vu"));
        assertTrue(clean.contains("[email]"));
        assertTrue(clean.contains("[url]"));
    }

    @Test
    void sanitizerHandlesNullBlankAndLongInput() {
        assertEquals("Unknown error", ErrorSanitizer.sanitize(null));
        assertEquals("Unknown error", ErrorSanitizer.sanitize("   \n\t"));
        String longText = "lorem ipsum dolor ".repeat(60);
        String clean = ErrorSanitizer.sanitize(longText);
        assertTrue(clean.length() <= ErrorSanitizer.MAX_LENGTH);
        assertTrue(clean.endsWith("..."));
        assertEquals("Line one Line two", ErrorSanitizer.sanitize("Line one\r\nLine two"));
    }

    @Test
    void emailMaskingKeepsDomainOnly() {
        assertEquals("a***@example.com", ErrorSanitizer.maskEmail("Alice@Example.com"));
        assertEquals("***", ErrorSanitizer.maskEmail("not-an-email"));
    }

    @Test
    void templatesEscapeUserControlledTitle() {
        var email = EmailTemplates.render("COMPLETED", "<script>alert(1)</script> & \"Contract\"", "https://sign.example.com");
        assertFalse(email.html().contains("<script>"));
        assertTrue(email.html().contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;Contract&quot;"));
        assertTrue(email.text().contains("<script>alert(1)</script>"));
        assertTrue(email.subject().startsWith("NeoSign: Completed"));
        assertTrue(email.html().contains("https://sign.example.com"));
        assertTrue(email.text().contains("https://sign.example.com"));
    }

    @Test
    void templatesRejectUnknownEventsAndUnsafeLinks() {
        assertThrows(IllegalArgumentException.class,
            () -> EmailTemplates.render("PASSWORD_RESET", "x", "https://sign.example.com"));
        assertThrows(IllegalArgumentException.class,
            () -> EmailTemplates.render("COMPLETED", "x", "javascript:alert(1)"));
        assertThrows(IllegalArgumentException.class,
            () -> EmailTemplates.render("COMPLETED", "x", " "));
    }
}
