CREATE TABLE signing_audit (
 tenant_id BIGINT NOT NULL, request_id BIGINT NOT NULL, seq BIGINT NOT NULL,
 actor_id BIGINT NOT NULL, event_type VARCHAR(32) NOT NULL, event_time VARCHAR(40) NOT NULL,
 previous_hash VARCHAR(64) NOT NULL, event_hash CHAR(64) NOT NULL,
 PRIMARY KEY(tenant_id,request_id,seq),
 FOREIGN KEY(tenant_id,request_id) REFERENCES signing_requests(tenant_id,id),
 FOREIGN KEY(actor_id) REFERENCES users(id)
);