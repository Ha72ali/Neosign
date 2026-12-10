package com.neotecx.neosign.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionRevocationService {
    private final JdbcTemplate jdbc;
    public SessionRevocationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public boolean isRevoked(String token) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM revoked_access_tokens WHERE token_hash=?", Integer.class, hash(token)) > 0;
    }
    @Transactional
    public void revoke(String token, Instant expiry) {
        jdbc.update("INSERT INTO revoked_access_tokens(token_hash, expires_at) VALUES (?, ?) ON DUPLICATE KEY UPDATE expires_at=GREATEST(expires_at, VALUES(expires_at))", hash(token), Timestamp.from(expiry));
        jdbc.update("DELETE FROM revoked_access_tokens WHERE expires_at < CURRENT_TIMESTAMP(6)");
    }
    static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
