-- V18__create_attendance_workflow.sql
-- Phase 6 attendance workflow schema.
--
-- Tenant-owned tables (RLS policies are created in V19):
--   att_regularization_requests
--   att_period_locks
--
-- A regularization request is the employee-facing correction workflow. It is
-- reviewed by HR or an authorized manager. Approval updates (or creates) the
-- attendance record and writes an append-only history row in the same
-- transaction.
--
-- Period locks are stored as lock episodes. Each row records one lock action;
-- reopening ends the episode and a later re-lock inserts a new episode. This
-- keeps the lock/reopen audit trail without an extra table, while the partial
-- unique index guarantees at most one active lock per tenant per month.

CREATE TABLE polar_att.att_regularization_requests (
    regularization_request_id UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                 UUID         NOT NULL,
    employee_id               UUID         NOT NULL,
    attendance_date           DATE         NOT NULL,
    requested_check_in_at     TIMESTAMPTZ,
    requested_check_out_at    TIMESTAMPTZ,
    request_status            VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    reason                    TEXT         NOT NULL,
    reviewed_by               UUID,
    reviewed_at               TIMESTAMPTZ,
    review_remarks            TEXT,
    attendance_id             UUID,
    status                    SMALLINT     NOT NULL DEFAULT 1,
    is_active                 BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted                BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by                UUID         NOT NULL,
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                UUID         NOT NULL,
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                UUID,
    deleted_at                TIMESTAMPTZ,
    row_version               BIGINT       NOT NULL DEFAULT 1,
    remarks                   TEXT,
    CONSTRAINT pk_att_regularization_requests PRIMARY KEY (regularization_request_id),
    CONSTRAINT ck_att_regularization_requests_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_regularization_requests_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_att_regularization_requests_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_regularization_requests_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_regularization_requests_request_status CHECK (
        request_status IN ('PENDING', 'APPROVED', 'REJECTED')
    ),
    CONSTRAINT ck_att_regularization_requests_times CHECK (
        requested_check_in_at IS NOT NULL OR requested_check_out_at IS NOT NULL
    ),
    CONSTRAINT ck_att_regularization_requests_time_order CHECK (
        requested_check_in_at IS NULL
        OR requested_check_out_at IS NULL
        OR requested_check_out_at > requested_check_in_at
    ),
    CONSTRAINT ck_att_regularization_requests_reason CHECK (
        length(trim(reason)) BETWEEN 5 AND 2000
    ),
    -- Pending requests have no review outcome. Approved requests must point at
    -- the attendance record they applied to; rejected requests never do.
    CONSTRAINT ck_att_regularization_requests_review_state CHECK (
        (
            request_status IN ('PENDING', 'REJECTED')
            AND attendance_id IS NULL
        )
        OR
        (
            request_status = 'APPROVED'
            AND attendance_id IS NOT NULL
        )
    ),
    CONSTRAINT ck_att_regularization_requests_reviewed CHECK (
        (request_status = 'PENDING' AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR
        (
            request_status IN ('APPROVED', 'REJECTED')
            AND reviewed_by IS NOT NULL
            AND reviewed_at IS NOT NULL
        )
    ),
    CONSTRAINT fk_att_regularization_requests_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_regularization_requests_employee
        FOREIGN KEY (tenant_id, employee_id)
        REFERENCES polar_emp.emp_employees (tenant_id, employee_id),
    CONSTRAINT fk_att_regularization_requests_reviewed_by
        FOREIGN KEY (tenant_id, reviewed_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT fk_att_regularization_requests_attendance
        FOREIGN KEY (tenant_id, attendance_id)
        REFERENCES polar_att.att_records (tenant_id, attendance_id)
);

-- At most one pending request per employee per attendance date.
CREATE UNIQUE INDEX uq_att_regularization_requests_pending
    ON polar_att.att_regularization_requests (tenant_id, employee_id, attendance_date)
    WHERE request_status = 'PENDING' AND is_deleted = FALSE;

CREATE INDEX ix_att_regularization_requests_tenant_status_date
    ON polar_att.att_regularization_requests
        (tenant_id, request_status, attendance_date DESC, created_at DESC);

CREATE INDEX ix_att_regularization_requests_tenant_employee_date
    ON polar_att.att_regularization_requests
        (tenant_id, employee_id, attendance_date DESC, created_at DESC);

CREATE TABLE polar_att.att_period_locks (
    period_lock_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID        NOT NULL,
    lock_year      SMALLINT    NOT NULL,
    lock_month     SMALLINT    NOT NULL,
    locked         BOOLEAN     NOT NULL DEFAULT TRUE,
    locked_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    locked_by      UUID        NOT NULL,
    reopened_at    TIMESTAMPTZ,
    reopened_by    UUID,
    status         SMALLINT    NOT NULL DEFAULT 1,
    is_active      BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted     BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by     UUID        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by     UUID        NOT NULL,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by     UUID,
    deleted_at     TIMESTAMPTZ,
    row_version    BIGINT      NOT NULL DEFAULT 1,
    remarks        TEXT,
    CONSTRAINT pk_att_period_locks PRIMARY KEY (period_lock_id),
    CONSTRAINT ck_att_period_locks_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_att_period_locks_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_att_period_locks_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_att_period_locks_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_att_period_locks_year CHECK (lock_year BETWEEN 2000 AND 2100),
    CONSTRAINT ck_att_period_locks_month CHECK (lock_month BETWEEN 1 AND 12),
    CONSTRAINT ck_att_period_locks_reopen_state CHECK (
        (locked = TRUE AND reopened_at IS NULL AND reopened_by IS NULL)
        OR
        (locked = FALSE AND reopened_at IS NOT NULL AND reopened_by IS NOT NULL
            AND reopened_at >= locked_at)
    ),
    CONSTRAINT fk_att_period_locks_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_att_period_locks_locked_by
        FOREIGN KEY (tenant_id, locked_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id),
    CONSTRAINT fk_att_period_locks_reopened_by
        FOREIGN KEY (tenant_id, reopened_by)
        REFERENCES polar_tenant.tenant_users (tenant_id, tenant_user_id)
);

-- At most one active lock per tenant per month. Reopened episodes remain in
-- the table as history.
CREATE UNIQUE INDEX uq_att_period_locks_active_month
    ON polar_att.att_period_locks (tenant_id, lock_year, lock_month)
    WHERE locked = TRUE AND is_deleted = FALSE;

CREATE INDEX ix_att_period_locks_tenant_month
    ON polar_att.att_period_locks
        (tenant_id, lock_year DESC, lock_month DESC, locked_at DESC);
