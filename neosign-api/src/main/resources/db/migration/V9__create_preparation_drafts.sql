CREATE TABLE preparation_drafts (
 tenant_id BIGINT NOT NULL, document_id BIGINT NOT NULL, version_number INT NOT NULL,
 payload JSON NOT NULL, revision INT NOT NULL DEFAULT 1, updated_by BIGINT NOT NULL,
 updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 PRIMARY KEY (tenant_id,document_id,version_number),
 FOREIGN KEY (tenant_id,document_id,version_number) REFERENCES document_versions(tenant_id,document_id,version_number),
 FOREIGN KEY (updated_by) REFERENCES users(id)
);