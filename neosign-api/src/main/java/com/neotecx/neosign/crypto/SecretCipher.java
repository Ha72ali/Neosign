package com.neotecx.neosign.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM authenticated encryption for values that must be recoverable server-side
 * (webhook signing secrets, temporary invitation-token payloads).
 *
 * <p>Signing secrets must be recoverable server-side to compute HMAC, so they cannot be
 * hashed. The key is supplied externally (NEOSIGN_ENCRYPTION_KEY, base64, 32 bytes).
 * Ciphertext is bound to a context string (tenant and subscription) as AAD so a value
 * copied between rows fails authentication.</p>
 */
public final class SecretCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final String SECRET_PREFIX = "whsec_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    /** @param base64Key base64 of 32 random bytes, or null/blank when encryption is not configured */
    public SecretCipher(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            this.key = null;
            return;
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Encryption key must be base64", ex);
        }
        if (raw.length != 32) {
            throw new IllegalArgumentException("Encryption key must decode to 32 bytes");
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public boolean isConfigured() {
        return key != null;
    }

    public String encrypt(String plaintext, String aadContext) {
        requireConfigured();
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aadContext.getBytes(StandardCharsets.UTF_8));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ciphertext.length)
                .put(iv).put(ciphertext).array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Encryption failed", ex);
        }
    }

    public String decrypt(String stored, String aadContext) {
        requireConfigured();
        try {
            byte[] blob = Base64.getDecoder().decode(stored);
            if (blob.length <= IV_BYTES) {
                throw new IllegalStateException("Malformed ciphertext");
            }
            byte[] iv = new byte[IV_BYTES];
            byte[] ciphertext = new byte[blob.length - IV_BYTES];
            System.arraycopy(blob, 0, iv, 0, IV_BYTES);
            System.arraycopy(blob, IV_BYTES, ciphertext, 0, ciphertext.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aadContext.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("Stored secret could not be decrypted", ex);
        }
    }

    /** Generates a new signing secret: {@code whsec_} plus 32 random bytes in base64url. */
    public static String generateSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return SECRET_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Last four characters, safe to display after the one-time reveal. */
    public static String hint(String secret) {
        return secret.substring(secret.length() - 4);
    }

    private void requireConfigured() {
        if (key == null) {
            throw new IllegalStateException("NEOSIGN_ENCRYPTION_KEY is not configured");
        }
    }
}
