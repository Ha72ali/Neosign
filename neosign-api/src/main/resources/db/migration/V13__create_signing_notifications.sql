CREATE TABLE signing_notifications (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 tenant_id BIGINT NOT NULL, request_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
 event_type VARCHAR(24) NOT NULL, created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), read_at TIMESTAMP(6) NULL,
 UNIQUE (tenant_id,request_id,user_id,event_type),
 FOREIGN KEY (tenant_id,request_id) REFERENCES signing_requests(tenant_id,id),
 FOREIGN KEY (user_id) REFERENCES users(id), INDEX (tenant_id,user_id,read_at,id)
);