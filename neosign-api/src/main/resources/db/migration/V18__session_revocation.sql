CREATE TABLE revoked_access_tokens (
 token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 expires_at TIMESTAMP(6) NOT NULL,
 INDEX idx_revoked_token_expiry (expires_at)
);
