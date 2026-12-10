package com.neotecx.neosign.security;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class SessionRevocationServiceTest {
 @Test void revokedTokenIsDetected() {
  JdbcTemplate jdbc = mock(JdbcTemplate.class);
  String token = "sample-token";
  when(jdbc.queryForObject("SELECT COUNT(*) FROM revoked_access_tokens WHERE token_hash=?", Integer.class, SessionRevocationService.hash(token))).thenReturn(1);
  assertTrue(new SessionRevocationService(jdbc).isRevoked(token));
 }
 @Test void tokenHashIsStableAndDistinct() {
  assertEquals(64, SessionRevocationService.hash("a").length());
  assertEquals(SessionRevocationService.hash("a"), SessionRevocationService.hash("a"));
  assertNotEquals(SessionRevocationService.hash("a"), SessionRevocationService.hash("b"));
 }
}
