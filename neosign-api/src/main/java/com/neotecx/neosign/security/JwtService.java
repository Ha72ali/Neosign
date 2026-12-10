
package com.neotecx.neosign.security;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationSeconds;

    public JwtService(
            @Value("${neosign.security.jwt.secret}")
            String base64Secret,

            @Value("${neosign.security.jwt.access-token-expiration-seconds}")
            long expirationSeconds) {

        byte[] keyBytes;

        try {
            keyBytes = Base64.getDecoder().decode(base64Secret);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                "JWT secret must be valid Base64",
                exception
            );
        }

        if (keyBytes.length != 32) {
            throw new IllegalStateException(
                "JWT secret must decode to exactly 32 bytes"
            );
        }

        if (expirationSeconds <= 0) {
            throw new IllegalStateException(
                "JWT expiration must be positive"
            );
        }

        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.expirationSeconds = expirationSeconds;
    }

    public String generateAccessToken(Long userId) {

        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException(
                "Valid user ID is required"
            );
        }

        Instant issuedAt = Instant.now();
        Instant expiresAt =
            issuedAt.plusSeconds(expirationSeconds);

        return Jwts.builder()
            .subject(userId.toString())
            .id(java.util.UUID.randomUUID().toString())
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(expiresAt))
            .signWith(signingKey, Jwts.SIG.HS256)
            .compact();
    }

    public Long extractUserId(String token) {

        Claims claims = parseClaims(token);

        try {
            long userId = Long.parseLong(claims.getSubject());

            if (userId <= 0) {
                throw new IllegalArgumentException(
                    "Invalid JWT subject"
                );
            }

            return userId;

        } catch (IllegalArgumentException exception) {
            throw new JwtException(
                "Invalid JWT subject",
                exception
            );
        }
    }

    public Instant extractExpiration(String token) {
        return parseClaims(token).getExpiration().toInstant();
    }

    public boolean isTokenValid(String token) {

        try {
            extractUserId(token);
            return true;

        } catch (JwtException | IllegalArgumentException exception) {
            return false;
        }
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }

    private Claims parseClaims(String token) {

        return Jwts.parser()
            .verifyWith(signingKey)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }
}
