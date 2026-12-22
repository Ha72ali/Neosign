package com.neotecx.neosign.document;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class PdfUploadValidatorTest {

    private static byte[] pdf(int pages) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                doc.addPage(new PDPage());
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] encryptedPdf() throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            StandardProtectionPolicy policy =
                new StandardProtectionPolicy("owner-secret", "", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            doc.protect(policy);
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void acceptsWellFormedPdfWithinPageLimit() throws Exception {
        PdfUploadValidator validator = new PdfUploadValidator(5);
        assertDoesNotThrow(() -> validator.validate(pdf(2)));
    }

    @Test
    void rejectsPdfExceedingPageLimit() throws Exception {
        PdfUploadValidator validator = new PdfUploadValidator(2);
        byte[] threePages = pdf(3);
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> validator.validate(threePages));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
    }

    @Test
    void rejectsEncryptedPdf() throws Exception {
        PdfUploadValidator validator = new PdfUploadValidator(5);
        byte[] encrypted = encryptedPdf();
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> validator.validate(encrypted));
        assertEquals("Encrypted PDFs are not accepted", e.getReason());
    }

    @Test
    void rejectsMalformedPdfWithGenericMessage() {
        PdfUploadValidator validator = new PdfUploadValidator(5);
        byte[] broken = "%PDF-1.4\n garbage without any structure".getBytes(StandardCharsets.US_ASCII);
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> validator.validate(broken));
        assertEquals("Malformed PDF", e.getReason());
    }
}
