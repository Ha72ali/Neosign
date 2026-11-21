
-- NeoSign Step 2C.3
-- Seed global permissions and default tenant roles.
-- Compatible with MySQL 8.4.
--
-- Permissions are global.
-- Roles and their permission assignments are tenant-specific.
--
-- Do not modify V1-V4 migrations.

-- =========================================================
-- 1. Seed the global permission catalog
-- =========================================================

INSERT INTO permissions (permission_code, description)
VALUES
    ('TENANT_READ', 'View tenant information'),
    ('TENANT_UPDATE', 'Update tenant settings'),
    ('USER_READ', 'View tenant users'),
    ('USER_INVITE', 'Invite users into a tenant'),
    ('USER_MANAGE', 'Manage tenant users'),
    ('ROLE_READ', 'View tenant roles and permissions'),
    ('ROLE_MANAGE', 'Manage tenant roles'),
    ('DOCUMENT_CREATE', 'Create documents'),
    ('DOCUMENT_READ', 'View permitted documents'),
    ('DOCUMENT_MANAGE', 'Manage permitted documents'),
    ('SIGNING_REQUEST_CREATE', 'Create signing requests'),
    ('SIGNING_REQUEST_READ', 'View permitted signing requests')
ON DUPLICATE KEY UPDATE
    permission_code = permission_code;

-- =========================================================
-- 2. Create default roles for all existing tenants
-- =========================================================


-- =========================================================
-- 2. Create default roles for all existing tenants
-- =========================================================


-- =========================================================
-- 2. Create default roles for all existing tenants
-- =========================================================

INSERT INTO roles (
    tenant_id,
    role_code,
    role_name,
    description,
    is_system_role
)
SELECT
    t.id,
    defaults.role_code,
    defaults.role_name,
    defaults.description,
    TRUE
FROM tenants AS t
CROSS JOIN (
    SELECT
        'TENANT_ADMIN' AS role_code,
        'Tenant Administrator' AS role_name,
        'Manages tenant configuration, users and roles' AS description

    UNION ALL

    SELECT
        'MANAGER',
        'Manager',
        'Manages documents and signing requests'

    UNION ALL

    SELECT
        'SIGNER',
        'Signer',
        'Participates in permitted signing workflows'

    UNION ALL

    SELECT
        'VIEWER',
        'Viewer',
        'Views permitted documents and signing requests'
) AS defaults
WHERE NOT EXISTS (
    SELECT 1
    FROM roles AS existing
    WHERE existing.tenant_id = t.id
      AND existing.role_code = defaults.role_code
);

-- =========================================================
-- 3. Assign permissions to TENANT_ADMIN
-- =========================================================

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT
    r.id,
    p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_code = 'TENANT_ADMIN'
  AND p.permission_code IN (
      'TENANT_READ',
      'TENANT_UPDATE',
      'USER_READ',
      'USER_INVITE',
      'USER_MANAGE',
      'ROLE_READ',
      'ROLE_MANAGE',
      'DOCUMENT_CREATE',
      'DOCUMENT_READ',
      'DOCUMENT_MANAGE',
      'SIGNING_REQUEST_CREATE',
      'SIGNING_REQUEST_READ'
  );

-- =========================================================
-- 4. Assign permissions to MANAGER
-- =========================================================

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT
    r.id,
    p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_code = 'MANAGER'
  AND p.permission_code IN (
      'USER_READ',
      'DOCUMENT_CREATE',
      'DOCUMENT_READ',
      'DOCUMENT_MANAGE',
      'SIGNING_REQUEST_CREATE',
      'SIGNING_REQUEST_READ'
  );

-- =========================================================
-- 5. Assign permissions to SIGNER
-- =========================================================

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT
    r.id,
    p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_code = 'SIGNER'
  AND p.permission_code IN (
      'DOCUMENT_READ',
      'SIGNING_REQUEST_READ'
  );

-- =========================================================
-- 6. Assign permissions to VIEWER
-- =========================================================

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT
    r.id,
    p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_code = 'VIEWER'
  AND p.permission_code IN (
      'DOCUMENT_READ',
      'SIGNING_REQUEST_READ'
  );
