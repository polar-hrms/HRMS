-- V61__create_lev_approval_workflows.sql
-- Phase 13 multi-stage leave approval.
--
-- A workflow binds one leave policy to a platform workflow template (V39) and
-- owns ordered stages. Stages sharing the same stage_order are a parallel
-- approval group: every mandatory stage in the group must approve before the
-- request advances. escalation_hours measures from the moment the request
-- entered the current stage.

ALTER TABLE polar_lev.lev_leave_policies
    ADD CONSTRAINT uq_lev_leave_policies_tenant_policy
    UNIQUE (tenant_id, leave_policy_id);

CREATE TABLE polar_lev.lev_leave_approval_workflows (
    workflow_id          UUID        NOT NULL DEFAULT gen_random_uuid(),
    tenant_id            UUID        NOT NULL,
    leave_policy_id      UUID        NOT NULL,
    workflow_template_id UUID        NOT NULL,
    version              INT         NOT NULL DEFAULT 1,
    status               SMALLINT    NOT NULL DEFAULT 1,
    is_active            BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted           BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by           UUID        NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by           UUID        NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by           UUID,
    deleted_at           TIMESTAMPTZ,
    row_version          BIGINT      NOT NULL DEFAULT 1,
    remarks              TEXT,
    CONSTRAINT pk_lev_leave_approval_workflows PRIMARY KEY (workflow_id),
    CONSTRAINT ck_lev_leave_approval_workflows_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_approval_workflows_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_approval_workflows_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_approval_workflows_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_approval_workflows_version CHECK (version >= 1),
    CONSTRAINT fk_lev_leave_approval_workflows_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_approval_workflows_policy
        FOREIGN KEY (tenant_id, leave_policy_id)
        REFERENCES polar_lev.lev_leave_policies (tenant_id, leave_policy_id),
    CONSTRAINT fk_lev_leave_approval_workflows_template
        FOREIGN KEY (workflow_template_id)
        REFERENCES polar_sys.sys_workflow_templates (template_id),
    CONSTRAINT uq_lev_leave_approval_workflows_tenant_workflow
        UNIQUE (tenant_id, workflow_id)
);

CREATE UNIQUE INDEX uq_lev_leave_approval_workflows_policy_active
    ON polar_lev.lev_leave_approval_workflows (tenant_id, leave_policy_id)
    WHERE is_deleted = FALSE AND is_active = TRUE;

CREATE TABLE polar_lev.lev_leave_approval_stages (
    stage_id                  UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id                 UUID         NOT NULL,
    workflow_id               UUID         NOT NULL,
    stage_order               INT          NOT NULL,
    stage_name                VARCHAR(120) NOT NULL,
    approver_type             VARCHAR(20)  NOT NULL,
    approver_config           JSONB        NOT NULL DEFAULT '{}'::JSONB,
    is_mandatory              BOOLEAN      NOT NULL DEFAULT TRUE,
    escalation_hours          INT,
    auto_approve_on_escalation BOOLEAN     NOT NULL DEFAULT FALSE,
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
    CONSTRAINT pk_lev_leave_approval_stages PRIMARY KEY (stage_id),
    CONSTRAINT ck_lev_leave_approval_stages_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_lev_leave_approval_stages_active CHECK (
        is_active = (status = 1 AND is_deleted = FALSE)
    ),
    CONSTRAINT ck_lev_leave_approval_stages_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_lev_leave_approval_stages_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_lev_leave_approval_stages_order CHECK (stage_order >= 1),
    CONSTRAINT ck_lev_leave_approval_stages_approver CHECK (
        approver_type IN ('MANAGER', 'SKIP_LEVEL', 'HR', 'DESIGNATION', 'USER_GROUP')
    ),
    CONSTRAINT ck_lev_leave_approval_stages_escalation CHECK (
        escalation_hours IS NULL OR escalation_hours > 0
    ),
    CONSTRAINT fk_lev_leave_approval_stages_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_lev_leave_approval_stages_workflow
        FOREIGN KEY (tenant_id, workflow_id)
        REFERENCES polar_lev.lev_leave_approval_workflows (tenant_id, workflow_id),
    CONSTRAINT uq_lev_leave_approval_stages_workflow_stage
        UNIQUE (tenant_id, stage_id)
);

CREATE UNIQUE INDEX uq_lev_leave_approval_stages_order
    ON polar_lev.lev_leave_approval_stages
        (workflow_id, stage_order, stage_name)
    WHERE is_deleted = FALSE;

CREATE INDEX ix_lev_leave_approval_stages_workflow
    ON polar_lev.lev_leave_approval_stages (tenant_id, workflow_id, stage_order)
    WHERE is_deleted = FALSE;

-- Request progress and per-stage approval audit. The ledger is only touched
-- when the final stage approves.
ALTER TABLE polar_lev.lev_leave_requests
    ADD COLUMN workflow_id UUID,
    ADD COLUMN current_stage_order INT;

ALTER TABLE polar_lev.lev_leave_requests
    ADD CONSTRAINT fk_lev_leave_requests_workflow
    FOREIGN KEY (tenant_id, workflow_id)
    REFERENCES polar_lev.lev_leave_approval_workflows (tenant_id, workflow_id);

ALTER TABLE polar_lev.lev_leave_requests
    ADD CONSTRAINT ck_lev_leave_requests_stage_order CHECK (
        current_stage_order IS NULL OR current_stage_order >= 1
    );

ALTER TABLE polar_lev.lev_leave_approvals
    ADD COLUMN stage_id UUID,
    ADD COLUMN stage_order INT;

ALTER TABLE polar_lev.lev_leave_approvals
    ADD CONSTRAINT fk_lev_leave_approvals_stage
    FOREIGN KEY (tenant_id, stage_id)
    REFERENCES polar_lev.lev_leave_approval_stages (tenant_id, stage_id);

ALTER TABLE polar_lev.lev_leave_approvals
    ADD CONSTRAINT ck_lev_leave_approvals_stage_order CHECK (
        stage_order IS NULL OR stage_order >= 1
    );

CREATE INDEX ix_lev_leave_approvals_request_stage
    ON polar_lev.lev_leave_approvals (tenant_id, leave_request_id, stage_id);

ALTER TABLE polar_lev.lev_leave_approval_workflows ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_approval_workflows FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_approval_workflows_tenant_policy
    ON polar_lev.lev_leave_approval_workflows
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE polar_lev.lev_leave_approval_stages ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_lev.lev_leave_approval_stages FORCE ROW LEVEL SECURITY;
CREATE POLICY lev_leave_approval_stages_tenant_policy
    ON polar_lev.lev_leave_approval_stages
    FOR ALL
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_lev.lev_leave_approval_workflows TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE
    ON polar_lev.lev_leave_approval_stages TO polar_runtime;
