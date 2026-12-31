-- V39__create_sys_workflows.sql
-- Phase 11 platform workflow templates and their ordered steps.
-- PLATFORM-owned; NO row-level security.

CREATE TABLE polar_sys.sys_workflow_templates (
    template_id   UUID         NOT NULL DEFAULT gen_random_uuid(),
    template_code VARCHAR(80)  NOT NULL,
    name          VARCHAR(150) NOT NULL,
    entity_type   VARCHAR(40)  NOT NULL,
    version       INTEGER      NOT NULL DEFAULT 1,
    description   VARCHAR(255),
    is_default    BOOLEAN      NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_sys_workflow_templates PRIMARY KEY (template_id),
    CONSTRAINT ck_sys_workflow_templates_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_workflow_templates_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_workflow_templates_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_workflow_templates_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_workflow_templates_version CHECK (version >= 1),
    CONSTRAINT ck_sys_workflow_templates_entity CHECK (entity_type IN ('LEAVE_REQUEST', 'ATTENDANCE_REGULARIZATION')),
    CONSTRAINT ck_sys_workflow_templates_code_format CHECK (template_code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_workflow_templates_code_version
    ON polar_sys.sys_workflow_templates (template_code, version)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_sys.sys_workflow_steps (
    step_id                   UUID        NOT NULL DEFAULT gen_random_uuid(),
    template_id               UUID        NOT NULL,
    step_order                INTEGER     NOT NULL,
    step_name                 VARCHAR(120) NOT NULL,
    approver_type             VARCHAR(40) NOT NULL,
    approver_resolver_config  JSONB       NOT NULL DEFAULT '{}'::JSONB,
    is_mandatory              BOOLEAN     NOT NULL DEFAULT TRUE,
    escalation_hours          INTEGER,
    status                    SMALLINT    NOT NULL DEFAULT 1,
    is_active                 BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted                BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by                UUID        NOT NULL,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by                UUID        NOT NULL,
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by                UUID,
    deleted_at                TIMESTAMPTZ,
    row_version               BIGINT      NOT NULL DEFAULT 1,
    remarks                   TEXT,
    CONSTRAINT pk_sys_workflow_steps PRIMARY KEY (step_id),
    CONSTRAINT fk_sys_workflow_steps_template FOREIGN KEY (template_id)
        REFERENCES polar_sys.sys_workflow_templates (template_id) ON DELETE CASCADE,
    CONSTRAINT ck_sys_workflow_steps_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_workflow_steps_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_workflow_steps_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_workflow_steps_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_workflow_steps_order CHECK (step_order >= 1),
    CONSTRAINT ck_sys_workflow_steps_approver CHECK (
        approver_type IN ('MANAGER', 'SKIP_LEVEL', 'HR', 'DESIGNATION', 'USER_GROUP')
    ),
    CONSTRAINT ck_sys_workflow_steps_escalation CHECK (escalation_hours IS NULL OR escalation_hours > 0)
);

CREATE UNIQUE INDEX uq_sys_workflow_steps_order
    ON polar_sys.sys_workflow_steps (template_id, step_order)
    WHERE is_deleted = FALSE;
CREATE INDEX idx_sys_workflow_steps_template_id ON polar_sys.sys_workflow_steps (template_id);

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_workflow_templates
    (template_code, name, entity_type, version, description, is_default, created_by, updated_by)
VALUES
    ('LEAVE_APPROVAL_STANDARD', 'Standard leave approval', 'LEAVE_REQUEST', 1,
     'Single reporting-manager approval stage', TRUE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_APPROVAL_MULTI_STAGE', 'Multi-stage leave approval', 'LEAVE_REQUEST', 1,
     'Manager approval followed by optional HR approval', FALSE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_STANDARD', 'Standard attendance correction approval', 'ATTENDANCE_REGULARIZATION', 1,
     'Single reporting-manager or HR approval stage', TRUE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_workflow_steps
    (template_id, step_order, step_name, approver_type, approver_resolver_config, is_mandatory, escalation_hours, created_by, updated_by)
SELECT t.template_id, s.step_order, s.step_name, s.approver_type, s.config::JSONB, s.is_mandatory, s.escalation_hours,
       '00000000-0000-0000-0000-000000000000',
       '00000000-0000-0000-0000-000000000000'
FROM polar_sys.sys_workflow_templates t
JOIN (VALUES
    ('LEAVE_APPROVAL_STANDARD', 1, 'Reporting manager approval', 'MANAGER', '{}', TRUE, 48),
    ('LEAVE_APPROVAL_MULTI_STAGE', 1, 'Reporting manager approval', 'MANAGER', '{}', TRUE, 48),
    ('LEAVE_APPROVAL_MULTI_STAGE', 2, 'HR approval', 'HR', '{}', FALSE, 48),
    ('ATTENDANCE_REGULARIZATION_STANDARD', 1, 'Reporting manager approval', 'MANAGER', '{}', TRUE, 24)
) AS s(template_code, step_order, step_name, approver_type, config, is_mandatory, escalation_hours)
  ON s.template_code = t.template_code
ON CONFLICT DO NOTHING;
