CREATE TABLE documents (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 tenant_id BIGINT NOT NULL,
 department_id BIGINT NULL,
 owner_id BIGINT NOT NULL,
 title VARCHAR(200) NOT NULL,
 description VARCHAR(500) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 current_version INT NOT NULL DEFAULT 1,
 UNIQUE (tenant_id,id),
 FOREIGN KEY (tenant_id) REFERENCES tenants(id),
 FOREIGN KEY (tenant_id,department_id) REFERENCES departments(tenant_id,id),
 FOREIGN KEY (owner_id) REFERENCES users(id),
 CHECK (status IN ('ACTIVE','ARCHIVED'))
);
CREATE TABLE document_versions (
 tenant_id BIGINT NOT NULL,
 document_id BIGINT NOT NULL,
 version_number INT NOT NULL,
 filename VARCHAR(255) NOT NULL,
 storage_key VARCHAR(36) NOT NULL UNIQUE,
 size_bytes BIGINT NOT NULL,
 sha256 CHAR(64) NOT NULL,
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY (tenant_id,document_id,version_number),
 FOREIGN KEY (tenant_id,document_id) REFERENCES documents(tenant_id,id)
);
