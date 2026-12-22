package com.neotecx.neosign.delivery;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reduces error text to a short, log-safe summary before it is persisted.
 * Removes e-mail addresses, URLs, bearer credentials and long token-like strings.
 */
public final class ErrorSanitizer {

    public static final int MAX_LENGTH = 255;

    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}]");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern URL = Pattern.compile("(?i)https?://\\S+");
    private static final Pattern BEARER = Pattern.compile("(?i)bearer\\s+\\S+");
    private static final Pattern SECRET_PAIR = Pattern.compile("(?i)(password|passwd|secret|token|key)\\s*[=:]\\s*\\S+");
    private static final Pattern LONG_TOKEN = Pattern.compile("[A-Za-z0-9_\\-]{32,}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private ErrorSanitizer() {
    }

    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Unknown error";
        }
        String text = CONTROL.matcher(raw).replaceAll(" ");
        text = EMAIL.matcher(text).replaceAll("[email]");
        text = URL.matcher(text).replaceAll("[url]");
        text = BEARER.matcher(text).replaceAll("Bearer [redacted]");
        text = SECRET_PAIR.matcher(text).replaceAll("$1=[redacted]");
        text = LONG_TOKEN.matcher(text).replaceAll("[token]");
        text = WHITESPACE.matcher(text).replaceAll(" ").trim();
        if (text.isEmpty()) {
            return "Unknown error";
        }
        if (text.length() > MAX_LENGTH) {
            return text.substring(0, MAX_LENGTH - 3) + "...";
        }
        return text;
    }

    /** Masks an e-mail address for administrative display: a***@example.com. */
    public static String maskEmail(String email) {
        if (email == null) {
            return null;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        String first = String.valueOf(email.charAt(0)).toLowerCase(Locale.ROOT);
        return first + "***" + email.substring(at).toLowerCase(Locale.ROOT);
    }
}
