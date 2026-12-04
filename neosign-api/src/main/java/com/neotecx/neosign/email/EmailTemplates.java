package com.neotecx.neosign.email;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Professional HTML and plain-text templates for NeoSign e-mail.
 * Pure functions: user-controlled values are HTML-escaped and links are restricted to http(s).
 */
public final class EmailTemplates {

    public static final Set<String> INTERNAL_EVENTS = Set.of(
        "SIGN_READY", "APPROVE_READY", "COMPLETED", "CANCELLED", "REJECTED"
    );
    public static final Set<String> INVITATION_EVENTS = Set.of(
        "INVITATION", "INVITATION_RESEND", "INVITATION_REMINDER"
    );

    private static final String NAVY = "#0B1F3A";
    private static final String BLUE = "#2F6FB3";
    private static final String SOFT = "#EEF4FB";

    public record Email(String subject, String text, String html) {
    }

    private record Copy(String subjectPrefix, String heading, String body, String action, String buttonLabel) {
    }

    private EmailTemplates() {
    }

    /**
     * @param eventType one of the internal or invitation event names, or REMIND_n for reminders
     * @param link      absolute http(s) link to open (the workspace, or the guest review link with
     *                  the token in the fragment)
     */
    public static Email render(String eventType, String requestTitle, String link) {
        Copy copy = copyFor(eventType);
        String title = requestTitle == null || requestTitle.isBlank() ? "Signing request" : requestTitle.trim();
        String safeLink = safeLink(link);
        String subject = "NeoSign: " + copy.subjectPrefix() + " - " + title;
        String text = """
            %s

            %s

            Request: %s
            %s

            Open: %s

            This is an automated message from NeoSign. Please do not reply to this e-mail.
            """.formatted(copy.heading(), copy.body(), title, copy.action(), safeLink);
        String html = """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head>
            <body style="margin:0;padding:0;background:%s;font-family:Segoe UI,Arial,sans-serif;color:%s;">
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:%s;padding:24px 12px;">
            <tr><td align="center">
            <table role="presentation" width="560" cellpadding="0" cellspacing="0" style="max-width:560px;width:100%%;background:#ffffff;border-radius:8px;overflow:hidden;">
            <tr><td style="background:%s;color:#ffffff;padding:20px 28px;font-size:20px;font-weight:600;">NeoSign</td></tr>
            <tr><td style="padding:28px;">
            <h1 style="margin:0 0 12px 0;font-size:20px;color:%s;">%s</h1>
            <p style="margin:0 0 16px 0;font-size:15px;line-height:1.55;">%s</p>
            <p style="margin:0 0 20px 0;font-size:14px;color:#334155;"><strong>Request:</strong> %s</p>
            <p style="margin:0 0 24px 0;font-size:14px;color:#334155;">%s</p>
            <a href="%s" style="display:inline-block;background:%s;color:#ffffff;text-decoration:none;padding:12px 22px;border-radius:6px;font-weight:600;">%s</a>
            </td></tr>
            <tr><td style="padding:16px 28px;font-size:12px;color:#64748b;border-top:1px solid #e2e8f0;">
            This is an automated message from NeoSign. Please do not reply to this e-mail.
            </td></tr>
            </table>
            </td></tr></table>
            </body></html>
            """.formatted(SOFT, NAVY, SOFT, NAVY, NAVY, escape(copy.heading()), escape(copy.body()),
                escape(title), escape(copy.action()), escape(safeLink), BLUE, escape(copy.buttonLabel()));
        return new Email(subject, text, html);
    }

    static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    static String safeLink(String link) {
        if (link == null || link.isBlank() || link.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Link is missing or contains whitespace");
        }
        URI uri = URI.create(link.trim());
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            throw new IllegalArgumentException("Link must be http or https");
        }
        return uri.toString();
    }

    private static Copy copyFor(String eventType) {
        if (eventType != null && eventType.startsWith("REMIND_") && eventType.length() == 8
                && Character.isDigit(eventType.charAt(7))) {
            return new Copy("Reminder", "A signing task is waiting for you",
                "This is a reminder that a document needs your attention. Sign in to review and complete your task.",
                "Action required: open the task in NeoSign.", "Open NeoSign");
        }
        if (eventType == null) {
            throw new IllegalArgumentException("Unsupported notification type: null");
        }
        return switch (eventType) {
            case "SIGN_READY" -> new Copy("Action required", "Your signature is requested",
                "A document is ready for your signature. Sign in to review and complete your task.",
                "Action: sign the document in your task list.", "Open NeoSign");
            case "APPROVE_READY" -> new Copy("Approval required", "Your approval is requested",
                "A signing request is waiting for your approval. Sign in to review it.",
                "Action: review and approve or reject the request.", "Open NeoSign");
            case "COMPLETED" -> new Copy("Completed", "The signing request is complete",
                "All required signatures and approvals have been collected. The completed PDF and evidence are available in NeoSign.",
                "Status: completed.", "Open NeoSign");
            case "CANCELLED" -> new Copy("Cancelled", "The signing request was cancelled",
                "The signing request was cancelled by its owner. No further action is required.",
                "Status: cancelled.", "Open NeoSign");
            case "REJECTED" -> new Copy("Rejected", "The signing request was rejected",
                "A participant rejected the signing request. Sign in to review the details.",
                "Status: rejected.", "Open NeoSign");
            case "INVITATION" -> new Copy("Document for review", "You have been invited to review a document",
                "You have been asked to review and sign a document using NeoSign. The secure link below opens the document. It can be used once and expires in 48 hours.",
                "Action: review the document and respond.", "Review document");
            case "INVITATION_RESEND" -> new Copy("Document for review", "A new secure link to your document",
                "A new secure link was issued for your pending review. Your previous link no longer works. The new link can be used once and expires in 48 hours.",
                "Action: review the document and respond.", "Review document");
            case "INVITATION_REMINDER" -> new Copy("Reminder", "Your review is still pending",
                "A document is still waiting for your response. A new secure link is included. The link can be used once and expires in 48 hours.",
                "Action: review the document and respond.", "Review document");
            default -> throw new IllegalArgumentException("Unsupported notification type: " + eventType);
        };
    }
}
