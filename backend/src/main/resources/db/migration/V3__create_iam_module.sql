-- V3__create_iam_module.sql
-- Phase 2 IAM catalog, permissions, and tenant-scoped role assignments.
--
-- The role and permission catalogs are global reference data in Phase 2. The
-- iam_roles.tenant_id column is nullable and reserved for tenant-owned custom
-- roles in later phases; the seeded rows are global (tenant_id IS NULL).
-- iam_permissions and iam_role_permissions have no tenant_id and are global.

CREATE TABLE polar_iam.iam_roles (
    role_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID,
    code        VARCHAR(50)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    status      SMALLINT     NOT NULL DEFAULT 1,
    is_active   BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by  UUID         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by  UUID         NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by  UUID,
    deleted_at  TIMESTAMPTZ,
    row_version BIGINT       NOT NULL DEFAULT 1,
    remarks     TEXT,
    CONSTRAINT pk_iam_roles PRIMARY KEY (role_id),
    CONSTRAINT ck_iam_roles_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_iam_roles_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_iam_roles_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_iam_roles_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_iam_roles_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

CREATE UNIQUE INDEX uq_iam_roles_global_code
    ON polar_iam.iam_roles (code)
    WHERE tenant_id IS NULL AND is_deleted = FALSE;

CREATE INDEX idx_iam_roles_tenant_id
    ON polar_iam.iam_roles (tenant_id);

CREATE TABLE polar_iam.iam_permissions (
    permission_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    code          VARCHAR(80)  NOT NULL,
    description   VARCHAR(255),
    status        SMALLINT     NOT NULL DEFAULT 1,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by    UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by    UUID         NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by    UUID,
    deleted_at    TIMESTAMPTZ,
    row_version   BIGINT       NOT NULL DEFAULT 1,
    remarks       TEXT,
    CONSTRAINT pk_iam_permissions PRIMARY KEY (permission_id),
    CONSTRAINT ck_iam_permissions_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_iam_permissions_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_iam_permissions_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_iam_permissions_row_version CHECK (row_version >= 1)
);

CREATE UNIQUE INDEX uq_iam_permissions_code
    ON polar_iam.iam_permissions (code)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_iam.iam_role_permissions (
    role_permission_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    role_id            UUID        NOT NULL,
    permission_id      UUID        NOT NULL,
    status             SMALLINT    NOT NULL DEFAULT 1,
    is_active          BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted         BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by         UUID        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by         UUID        NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by         UUID,
    deleted_at         TIMESTAMPTZ,
    row_version        BIGINT      NOT NULL DEFAULT 1,
    remarks            TEXT,
    CONSTRAINT pk_iam_role_permissions PRIMARY KEY (role_permission_id),
    CONSTRAINT ck_iam_role_permissions_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_iam_role_permissions_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_iam_role_permissions_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_iam_role_permissions_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_iam_role_permissions_role FOREIGN KEY (role_id)
        REFERENCES polar_iam.iam_roles (role_id),
    CONSTRAINT fk_iam_role_permissions_permission FOREIGN KEY (permission_id)
        REFERENCES polar_iam.iam_permissions (permission_id)
);

CREATE UNIQUE INDEX uq_iam_role_permissions_role_permission
    ON polar_iam.iam_role_permissions (role_id, permission_id)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_iam.iam_user_role_assignments (
    user_role_assignment_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id               UUID        NOT NULL,
    tenant_user_id          UUID        NOT NULL,
    role_id                 UUID        NOT NULL,
    status                  SMALLINT    NOT NULL DEFAULT 1,
    is_active               BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted              BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by              UUID        NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by              UUID        NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by              UUID,
    deleted_at              TIMESTAMPTZ,
    row_version             BIGINT      NOT NULL DEFAULT 1,
    remarks                 TEXT,
    CONSTRAINT pk_iam_user_role_assignments PRIMARY KEY (user_role_assignment_id),
    CONSTRAINT ck_iam_user_role_assignments_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_iam_user_role_assignments_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_iam_user_role_assignments_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_iam_user_role_assignments_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_iam_user_role_assignments_user FOREIGN KEY (tenant_id, tenant_user_id)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT fk_iam_user_role_assignments_role FOREIGN KEY (role_id)
        REFERENCES polar_iam.iam_roles (role_id)
);

CREATE UNIQUE INDEX uq_iam_user_role_assignments_user_role
    ON polar_iam.iam_user_role_assignments (tenant_id, tenant_user_id, role_id)
    WHERE is_deleted = FALSE;

CREATE INDEX idx_iam_user_role_assignments_tenant_id
    ON polar_iam.iam_user_role_assignments (tenant_id);

-- System actor used only for migration-owned reference data. No real user or
-- login exists for this UUID.
-- Platform administration role plus the four tenant roles from README section 5.2.
INSERT INTO polar_iam.iam_roles
    (role_id, tenant_id, code, name, created_by, updated_by)
VALUES
    ('00000000-0000-0000-0000-000000000101', NULL, 'PLATFORM_ADMIN', 'Platform Administrator',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000102', NULL, 'TENANT_ADMIN', 'Tenant Administrator',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', NULL, 'HR_ADMIN', 'HR Administrator',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000104', NULL, 'MANAGER', 'Manager',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000105', NULL, 'EMPLOYEE', 'Employee',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000');

-- Permissions for the four tenant roles defined in README section 5.3.
INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
VALUES
    ('00000000-0000-0000-0000-000000000201', 'TENANT_SETTINGS_MANAGE', 'Manage organization settings',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000202', 'TENANT_USER_MANAGE', 'Manage tenant users and HR administrators',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000203', 'TENANT_HR_MODULE_ACCESS', 'Access all permitted tenant HR modules',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000204', 'EMPLOYEE_MANAGE', 'Manage employees',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000205', 'DEPARTMENT_MANAGE', 'Manage departments',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000206', 'DESIGNATION_MANAGE', 'Manage designations',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000207', 'ATTENDANCE_MANAGE', 'Manage attendance',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000208', 'LEAVE_POLICY_MANAGE', 'Manage leave policies',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000209', 'SHIFT_MANAGE', 'Manage shifts',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000210', 'TEAM_MEMBER_VIEW', 'View authorized team members',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000211', 'LEAVE_REQUEST_APPROVE', 'Approve or reject assigned leave requests',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000212', 'TEAM_ATTENDANCE_VIEW', 'Review team attendance',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000213', 'OWN_PROFILE_VIEW', 'View own profile',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000214', 'OWN_ATTENDANCE_VIEW', 'View own attendance',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000215', 'LEAVE_REQUEST_APPLY', 'Apply for leave',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000216', 'OWN_LEAVE_BALANCE_VIEW', 'View own leave balances',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000217', 'OWN_SHIFT_VIEW', 'View assigned shift',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000');

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
VALUES
    ('00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000201', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000202', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000203', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000204', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000205', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000206', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000207', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000208', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000209', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000104', '00000000-0000-0000-0000-000000000210', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000104', '00000000-0000-0000-0000-000000000211', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000104', '00000000-0000-0000-0000-000000000212', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000105', '00000000-0000-0000-0000-000000000213', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000105', '00000000-0000-0000-0000-000000000214', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000105', '00000000-0000-0000-0000-000000000215', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000105', '00000000-0000-0000-0000-000000000216', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('00000000-0000-0000-0000-000000000105', '00000000-0000-0000-0000-000000000217', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000');
