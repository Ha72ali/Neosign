
-- NeoSign Step 2D.4.19
-- V6: Platform-level role-based access control
-- Platform roles are independent of tenant roles.
-- MySQL 8.4 compatible.

-- 1. Define platform-wide roles
CREATE TABLE platform_roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(60) NOT NULL,
    role_name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,

    created_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

    updated_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),

    CONSTRAINT uk_platform_roles_code
        UNIQUE (role_code)
);

-- 2. Assign platform roles to global users
CREATE TABLE user_platform_roles (
    user_id BIGINT NOT NULL,
    platform_role_id BIGINT NOT NULL,

    assigned_at TIMESTAMP(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (user_id, platform_role_id),

    CONSTRAINT fk_user_platform_roles_user
        FOREIGN KEY (user_id)
        REFERENCES users(id),

    CONSTRAINT fk_user_platform_roles_role
        FOREIGN KEY (platform_role_id)
        REFERENCES platform_roles(id)
);

-- 3. Seed the initial platform administrator role
-- This creates the role, not an administrator account.
INSERT INTO platform_roles (
    role_code,
    role_name,
    description
)
VALUES (
    'PLATFORM_ADMIN',
    'Platform Administrator',
    'Manages NeoSign platform-level operations and tenants'
);
