-- V24__create_audit_module.sql
-- Phase 9 audit module.
--
-- polar_audit is created in V1 and must not be recreated here.
--
-- audit_events is append-only. It uses the reduced common-column set
-- (created_by, created_at, row_version, remarks) and deliberately has no
-- updated/deleted/is_active columns. A trigger rejects UPDATE and DELETE for
-- every role, matching the att_attendance_history and emp_employee_history
-- append-only pattern.
--
-- tenant_id is NULL only for genuine platform-level events. Tenant events
-- always carry their tenant id. Actor types distinguish a human tenant user,
-- a system/scheduled actor, and a platform administrator.

CREATE TABLE polar_audit.audit_events (
    audit_id        UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID,
    actor_user_id   UUID,
    actor_type      VARCHAR(20)  NOT NULL DEFAULT 'USER',
    action          VARCHAR(80)  NOT NULL,
    entity_type     VARCHAR(60),
    entity_id       UUID,
    request_id      VARCHAR(100),
    ip_address      VARCHAR(45),
    user_agent      VARCHAR(500),
    safe_metadata   JSONB,
    occurred_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by      UUID         NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_audit_events PRIMARY KEY (audit_id),
    CONSTRAINT ck_audit_events_actor_type CHECK (
        actor_type IN ('USER', 'SYSTEM', 'PLATFORM_ADMIN')
    ),
    CONSTRAINT ck_audit_events_action CHECK (
        action IN (
            'TENANT_CREATED',
            'TENANT_SUSPENDED',
            'TENANT_ACTIVATED',
            'TENANT_DELETED',
            'EMPLOYEE_CREATED',
            'EMPLOYEE_UPDATED',
            'EMPLOYEE_DEACTIVATED',
            'EMPLOYEE_USER_PROVISIONED',
            'EMPLOYEE_USER_DEPROVISIONED',
            'ATTENDANCE_MANUAL_ENTRY',
            'ATTENDANCE_CORRECTED',
            'ATTENDANCE_REGULARIZATION_APPROVED',
            'ATTENDANCE_REGULARIZATION_REJECTED',
            'ATTENDANCE_PERIOD_LOCKED',
            'ATTENDANCE_PERIOD_REOPENED',
            'PERIOD_ABSENT_JOB_RUN',
            'LEAVE_TYPE_CREATED',
            'LEAVE_TYPE_UPDATED',
            'LEAVE_TYPE_DELETED',
            'LEAVE_POLICY_CREATED',
            'LEAVE_POLICY_UPDATED',
            'LEAVE_POLICY_DELETED',
            'LEAVE_APPLIED',
            'LEAVE_APPROVED',
            'LEAVE_REJECTED',
            'LEAVE_CANCELLED',
            'LEAVE_BALANCE_ADJUSTED',
            'LEAVE_ACCRUAL_JOB_RUN',
            'SHIFT_CREATED',
            'SHIFT_UPDATED',
            'SHIFT_STATUS_CHANGED',
            'SHIFT_DELETED',
            'SHIFT_ASSIGNED',
            'SHIFT_ASSIGNMENT_ENDED',
            'ORG_SETTINGS_CHANGED',
            'ORG_DEPARTMENT_CREATED',
            'ORG_DEPARTMENT_UPDATED',
            'ORG_DEPARTMENT_DELETED',
            'ORG_DESIGNATION_CREATED',
            'ORG_DESIGNATION_UPDATED',
            'ORG_DESIGNATION_DELETED',
            'ORG_BRANCH_CREATED',
            'ORG_BRANCH_UPDATED',
            'ORG_BRANCH_DELETED',
            'ORG_WORK_LOCATION_CREATED',
            'ORG_WORK_LOCATION_UPDATED',
            'ORG_WORK_LOCATION_DELETED',
            'ORG_EMPLOYMENT_TYPE_CREATED',
            'ORG_EMPLOYMENT_TYPE_UPDATED',
            'ORG_EMPLOYMENT_TYPE_DELETED',
            'HOLIDAY_CREATED',
            'HOLIDAY_UPDATED',
            'HOLIDAY_DELETED',
            'ROLE_CHANGED',
            'SCHEDULER_JOB_TRIGGERED'
        )
    ),
    CONSTRAINT ck_audit_events_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_audit_events_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id)
);

-- Append-only trigger. The same function name convention as the attendance
-- and employee history tables: a single generic guard per module.
CREATE OR REPLACE FUNCTION polar_audit.fn_audit_events_append_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'UPDATE' OR TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'polar_audit.audit_events is append-only; % is not permitted', TG_OP
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_audit_events_append_only
    BEFORE UPDATE OR DELETE ON polar_audit.audit_events
    FOR EACH ROW
    EXECUTE FUNCTION polar_audit.fn_audit_events_append_only();

-- Admin viewer: newest first inside a tenant.
CREATE INDEX ix_audit_events_tenant_occurred
    ON polar_audit.audit_events (tenant_id, occurred_at DESC);

-- Filtered viewer: action within a tenant over a date range.
CREATE INDEX ix_audit_events_tenant_action_occurred
    ON polar_audit.audit_events (tenant_id, action, occurred_at DESC);

-- Entity history lookup.
CREATE INDEX ix_audit_events_tenant_entity
    ON polar_audit.audit_events (tenant_id, entity_type, entity_id);

-- Platform event listing (tenant_id IS NULL).
CREATE INDEX ix_audit_events_platform_occurred
    ON polar_audit.audit_events (occurred_at DESC)
    WHERE tenant_id IS NULL;

-- ---------------------------------------------------------------------------
-- Runtime grants
-- ---------------------------------------------------------------------------
-- polar_runtime remains NOBYPASSRLS. These grants allow DML only; the RLS
-- policies below still decide which rows are visible and writable.

GRANT USAGE ON SCHEMA polar_audit TO polar_runtime;

GRANT SELECT, INSERT ON polar_audit.audit_events TO polar_runtime;

GRANT EXECUTE
    ON FUNCTION polar_audit.fn_audit_events_append_only()
    TO polar_runtime;

ALTER DEFAULT PRIVILEGES IN SCHEMA polar_audit
    GRANT SELECT, INSERT ON TABLES TO polar_runtime;

-- ---------------------------------------------------------------------------
-- Row-level security
-- ---------------------------------------------------------------------------
-- Two policies keep the tenant and platform audiences separate:
--   * tenant rows (tenant_id NOT NULL) require the caller's tenant context;
--   * platform rows (tenant_id IS NULL) are visible without a tenant context.
-- The application layer enforces the audience split: the tenant endpoint
-- filters tenant_id explicitly and requires AUDIT_LOG_READ, while the platform
-- endpoint is restricted to PLATFORM_ADMIN and filters tenant_id IS NULL.
-- With FORCE enabled, the table owner is subject to the same policies.

ALTER TABLE polar_audit.audit_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_audit.audit_events FORCE ROW LEVEL SECURITY;

CREATE POLICY audit_events_tenant_policy ON polar_audit.audit_events
    FOR ALL
    USING (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        tenant_id IS NOT NULL
        AND tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

CREATE POLICY audit_events_platform_policy ON polar_audit.audit_events
    FOR ALL
    USING (tenant_id IS NULL)
    WITH CHECK (tenant_id IS NULL);

-- ---------------------------------------------------------------------------
-- Phase 9 permission catalog (audit)
-- ---------------------------------------------------------------------------
-- AUDIT_LOG_READ is granted to the two tenant administration roles. MANAGER
-- and EMPLOYEE never receive it. PLATFORM_ADMIN uses its role, not this code.

WITH new_permissions (permission_id, code, description) AS (
    VALUES
        ('00000000-0000-0000-0000-000000000271'::UUID,
         'AUDIT_LOG_READ', 'View the tenant audit log')
)
INSERT INTO polar_iam.iam_permissions
    (permission_id, code, description, created_by, updated_by)
SELECT np.permission_id, np.code, np.description,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM new_permissions np
WHERE NOT EXISTS (
    SELECT 1 FROM polar_iam.iam_permissions p
    WHERE p.code = np.code AND p.is_deleted = FALSE
);

INSERT INTO polar_iam.iam_role_permissions
    (role_id, permission_id, created_by, updated_by)
SELECT r.role_id, p.permission_id,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_iam.iam_roles r
JOIN polar_iam.iam_permissions p ON p.code = 'AUDIT_LOG_READ'
WHERE r.tenant_id IS NULL
  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
  AND p.is_deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM polar_iam.iam_role_permissions rp
      WHERE rp.role_id = r.role_id
        AND rp.permission_id = p.permission_id
        AND rp.is_deleted = FALSE
  );
