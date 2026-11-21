
package com.neotecx.neosign.security;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {

        byte[] testKey = new byte[32];

        for (int i = 0; i < testKey.length; i++) {
            testKey[i] = (byte) (i + 1);
        }

        String base64Key =
            Base64.getEncoder().encodeToString(testKey);

        jwtService = new JwtService(base64Key, 900);
    }

    @Test
    void shouldGenerateValidToken() {

        String token = jwtService.generateAccessToken(1L);

        assertNotNull(token);
        assertTrue(jwtService.isTokenValid(token));
        assertEquals(1L, jwtService.extractUserId(token));
    }

    @Test
void shouldRejectTamperedToken() {

    String token = jwtService.generateAccessToken(1L);

    String[] parts = token.split("\\.");

    // Change the first character of the payload.
    char original = parts[1].charAt(0);
    char replacement = original == 'A' ? 'B' : 'A';

    String modifiedPayload =
        replacement + parts[1].substring(1);

    String tamperedToken =
        parts[0] + "." + modifiedPayload + "." + parts[2];

    assertFalse(jwtService.isTokenValid(tamperedToken));
}

    @Test
    void shouldRejectExpiredToken() throws Exception {

        JwtService shortLivedService =
            new JwtService(
                Base64.getEncoder().encodeToString(
                    new byte[32]
                ),
                1
            );

        String token =
            shortLivedService.generateAccessToken(1L);

        Thread.sleep(1500);

        assertFalse(shortLivedService.isTokenValid(token));
    }

    @Test
    void shouldRejectInvalidUserId() {

        assertThrows(
            IllegalArgumentException.class,
            () -> jwtService.generateAccessToken(0L)
        );
    }

    @Test
    void shouldRejectInvalidSigningKey() {

        assertThrows(
            IllegalStateException.class,
            () -> new JwtService("invalid-base64!", 900)
        );
    }

    @Test
    void shouldRejectInvalidExpiration() {

        String key = Base64.getEncoder()
            .encodeToString(new byte[32]);

        assertThrows(
            IllegalStateException.class,
            () -> new JwtService(key, 0)
        );
    }
}
