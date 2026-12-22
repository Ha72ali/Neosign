CREATE TABLE signing_requests (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, document_id BIGINT NOT NULL,
 version_number INT NOT NULL, created_by BIGINT NOT NULL, title VARCHAR(200) NOT NULL,
 draft_payload JSON NOT NULL, draft_revision INT NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'DRAFT', created_at TIMESTAMP(6) DEFAULT CURRENT_TIMESTAMP(6),
 UNIQUE (tenant_id,id), FOREIGN KEY (tenant_id,document_id,version_number) REFERENCES document_versions(tenant_id,document_id,version_number),
 FOREIGN KEY (created_by) REFERENCES users(id), CHECK (status IN ('DRAFT','SENT','COMPLETED','REJECTED','CANCELLED'))
);
CREATE TABLE signing_participants (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, request_id BIGINT NOT NULL,
 user_id BIGINT NOT NULL, recipient_key VARCHAR(64) NOT NULL, action_type VARCHAR(12) NOT NULL,
 routing_order INT NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'WAITING', acted_at TIMESTAMP(6) NULL,
 UNIQUE (request_id,user_id), FOREIGN KEY (tenant_id,request_id) REFERENCES signing_requests(tenant_id,id),
 FOREIGN KEY (user_id) REFERENCES users(id), CHECK (action_type IN ('SIGN','APPROVE')),
 CHECK (routing_order BETWEEN 1 AND 50), CHECK (status IN ('WAITING','READY','COMPLETED','REJECTED','CANCELLED')),
 INDEX (tenant_id,user_id,status)
);