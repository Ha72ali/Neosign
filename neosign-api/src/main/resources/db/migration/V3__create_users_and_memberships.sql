
-- NeoSign Step 2B.1
-- Global user identities and tenant memberships

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,

    email VARCHAR(254) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    password_hash VARCHAR(255) NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    email_verified_at TIMESTAMP(6) NULL,
    last_login_at TIMESTAMP(6) NULL,

    created_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

    updated_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    CONSTRAINT uk_users_email UNIQUE (email),

    CONSTRAINT chk_users_status
        CHECK (status IN (
            'PENDING',
            'ACTIVE',
            'SUSPENDED',
            'DISABLED'
        ))
);

CREATE TABLE tenant_memberships (
    id BIGINT NOT NULL AUTO_INCREMENT,

    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'INVITED',

    joined_at TIMESTAMP(6) NULL,

    created_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

    updated_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    CONSTRAINT uk_tenant_memberships_tenant_user
        UNIQUE (tenant_id, user_id),

    CONSTRAINT fk_tenant_memberships_tenant
        FOREIGN KEY (tenant_id)
        REFERENCES tenants(id),

    CONSTRAINT fk_tenant_memberships_user
        FOREIGN KEY (user_id)
        REFERENCES users(id),

    CONSTRAINT chk_tenant_memberships_status
        CHECK (status IN (
            'INVITED',
            'ACTIVE',
            'SUSPENDED',
            'REMOVED'
        )),

    INDEX idx_tenant_memberships_user (user_id)
);
