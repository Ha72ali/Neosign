
-- NeoSign Step 2C.1
-- Role-Based Access Control (RBAC)

-- 1. Roles belong to a specific tenant.
CREATE TABLE roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    role_code VARCHAR(60) NOT NULL,
    role_name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    is_system_role BOOLEAN NOT NULL DEFAULT FALSE,

    created_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

    updated_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    CONSTRAINT uk_roles_tenant_code
        UNIQUE (tenant_id, role_code),

    CONSTRAINT uk_roles_tenant_id_id
        UNIQUE (tenant_id, id),

    CONSTRAINT fk_roles_tenant
        FOREIGN KEY (tenant_id)
        REFERENCES tenants(id)
);

-- 2. Permissions are defined globally.
CREATE TABLE permissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    permission_code VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,

    PRIMARY KEY (id),

    CONSTRAINT uk_permissions_code
        UNIQUE (permission_code)
);

-- 3. Assign permissions to roles.
CREATE TABLE role_permissions (
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,

    PRIMARY KEY (role_id, permission_id),

    CONSTRAINT fk_role_permissions_role
        FOREIGN KEY (role_id)
        REFERENCES roles(id),

    CONSTRAINT fk_role_permissions_permission
        FOREIGN KEY (permission_id)
        REFERENCES permissions(id)
);

-- 4. Composite key for tenant-safe membership references.
ALTER TABLE tenant_memberships
    ADD CONSTRAINT uk_tenant_memberships_id_tenant
    UNIQUE (id, tenant_id);

-- 5. Assign tenant roles to tenant memberships.
CREATE TABLE membership_roles (
    membership_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,

    PRIMARY KEY (membership_id, role_id),

    CONSTRAINT fk_membership_roles_membership
        FOREIGN KEY (membership_id, tenant_id)
        REFERENCES tenant_memberships(id, tenant_id),

    CONSTRAINT fk_membership_roles_role
        FOREIGN KEY (tenant_id, role_id)
        REFERENCES roles(tenant_id, id)
);
