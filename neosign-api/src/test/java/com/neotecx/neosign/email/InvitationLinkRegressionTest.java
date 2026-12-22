package com.neotecx.neosign.email;

import org.junit.jupiter.api.Test;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

class InvitationLinkRegressionTest {

    private static final String TOKEN = "A".repeat(43);

    private static final String LINK =
        "https://sign.example.com/guest-sign#" + TOKEN;

    @Test
    void invitationPreservesTokenInPlainText() {
        var email = EmailTemplates.render(
            "INVITATION", "Test document", LINK);

        assertTrue(email.text().contains(LINK));
    }

    @Test
    void invitationPreservesTokenInHtmlButton() {
        var email = EmailTemplates.render(
            "INVITATION", "Test document", LINK);

        assertTrue(email.html().contains(
            "href=\"" + LINK + "\""));
    }

    @Test
    void resendPreservesToken() {
        var email = EmailTemplates.render(
            "INVITATION_RESEND", "Test document", LINK);

        assertTrue(email.text().contains(LINK));
        assertTrue(email.html().contains(LINK));
    }

    @Test
    void reminderPreservesToken() {
        var email = EmailTemplates.render(
            "INVITATION_REMINDER", "Test document", LINK);

        assertTrue(email.text().contains(LINK));
        assertTrue(email.html().contains(LINK));
    }

    @Test
    void urlSanitizationPreservesFragment() {
        String result = EmailTemplates.safeLink(LINK);

        assertEquals(TOKEN, URI.create(result).getFragment());
        assertEquals(LINK, result);
    }
}
