package com.neotecx.neosign.document;

import java.io.IOException;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Full structural validation of uploaded PDFs using Apache PDFBox.
 * Rejects malformed files, encrypted files (policy: encrypted PDFs are not accepted because the
 * signing pipeline must be able to read and flatten the content) and files exceeding the
 * configured page limit. Error messages are deliberately generic and never include parser detail.
 */
@Component
public class PdfUploadValidator {

    private final int maxPages;

    public PdfUploadValidator(@Value("${neosign.documents.max-pages:500}") int maxPages) {
        this.maxPages = maxPages;
    }

    public void validate(byte[] bytes) {
        String violation;
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            if (pdf.isEncrypted()) {
                violation = "Encrypted PDFs are not accepted";
            } else {
                int pages = pdf.getNumberOfPages();
                if (pages < 1) {
                    violation = "PDF contains no pages";
                } else if (pages > maxPages) {
                    violation = "PDF exceeds the maximum page count of " + maxPages;
                } else {
                    violation = null;
                }
            }
        } catch (InvalidPasswordException e) {
            violation = "Encrypted PDFs are not accepted";
        } catch (IOException | RuntimeException e) {
            violation = "Malformed PDF";
        }
        if (violation != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, violation);
        }
    }
}
