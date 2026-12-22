CREATE TABLE signing_submissions (
 tenant_id BIGINT NOT NULL, request_id BIGINT NOT NULL, participant_id BIGINT NOT NULL PRIMARY KEY,
 values_json JSON NOT NULL, consent_text VARCHAR(255) NOT NULL, submitted_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY (tenant_id,request_id) REFERENCES signing_requests(tenant_id,id), FOREIGN KEY (participant_id) REFERENCES signing_participants(id)
);
CREATE TABLE signing_outputs (
 tenant_id BIGINT NOT NULL, request_id BIGINT NOT NULL, pdf_bytes LONGBLOB NOT NULL, sha256 CHAR(64) NOT NULL,
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), PRIMARY KEY(tenant_id,request_id),
 FOREIGN KEY (tenant_id,request_id) REFERENCES signing_requests(tenant_id,id)
);