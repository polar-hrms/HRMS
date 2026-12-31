-- V139__tenant_billing.sql
-- Part A: tenant billing profiles, orders, payments, immutable invoices,
-- credit notes, webhook idempotency and billing settings. Forward-only: every
-- V138 audit action stays allowed.

CREATE SCHEMA IF NOT EXISTS polar_billing;

INSERT INTO polar_sys.sys_app_settings
    (setting_key, setting_value, description, created_by, updated_by)
VALUES
    ('billing.gst_rate_percent', '18'::JSONB, 'Default GST rate percent; a CA must confirm the rate', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.sac_code', '""'::JSONB, 'SAC code for the SaaS service; a CA must confirm', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.supplier_legal_name', '""'::JSONB, 'Supplier legal name printed on invoices; CA/owner must set', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.supplier_address', '""'::JSONB, 'Supplier registered address printed on invoices; CA/owner must set', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.supplier_state', '""'::JSONB, 'Supplier state; a CA must confirm', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.supplier_gstin', '""'::JSONB, 'Supplier GSTIN; blank means no tax is charged and the document is not a Tax Invoice', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.invoice_prefix', '"INV"'::JSONB, 'Invoice and credit note serial prefix, at most 4 characters', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.settings_confirmed', 'false'::JSONB, 'True only after the owner/CA confirms billing settings; live payments stay disabled until then', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT (setting_key) WHERE is_deleted = FALSE DO NOTHING;

ALTER TABLE polar_tenant.tenant_subscriptions
    ADD COLUMN billing_cycle VARCHAR(10) NOT NULL DEFAULT 'MONTHLY',
    ADD COLUMN scheduled_plan_id UUID,
    ADD COLUMN scheduled_plan_effective_date DATE,
    ADD COLUMN past_due_recorded BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN period_reminder_stage SMALLINT NOT NULL DEFAULT 0;

ALTER TABLE polar_tenant.tenant_subscriptions
    ADD CONSTRAINT ck_tenant_subscriptions_billing_cycle
        CHECK (billing_cycle IN ('MONTHLY', 'ANNUAL')),
    ADD CONSTRAINT ck_tenant_subscriptions_period_reminder_stage
        CHECK (period_reminder_stage BETWEEN 0 AND 3),
    ADD CONSTRAINT fk_tenant_subscriptions_scheduled_plan
        FOREIGN KEY (scheduled_plan_id) REFERENCES polar_sys.sys_subscription_plans (plan_id);

CREATE TABLE polar_billing.billing_profiles (
    billing_profile_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    legal_name VARCHAR(200) NOT NULL,
    address TEXT NOT NULL,
    state VARCHAR(100) NOT NULL,
    gstin VARCHAR(15),
    status SMALLINT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMPTZ,
    row_version BIGINT NOT NULL DEFAULT 1,
    remarks TEXT,
    CONSTRAINT fk_billing_profiles_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT ck_billing_profiles_lifecycle CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_billing_profiles_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_billing_profiles_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_billing_profiles_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_billing_profiles_gstin CHECK (gstin IS NULL OR gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]$')
);

CREATE UNIQUE INDEX uq_billing_profiles_tenant
    ON polar_billing.billing_profiles (tenant_id)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_sys.billing_document_sequences (
    doc_type VARCHAR(20) NOT NULL,
    financial_year VARCHAR(10) NOT NULL,
    prefix VARCHAR(4) NOT NULL,
    next_serial BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_billing_document_sequences PRIMARY KEY (doc_type, financial_year),
    CONSTRAINT ck_billing_document_sequences_type CHECK (doc_type IN ('INVOICE', 'CREDIT_NOTE')),
    CONSTRAINT ck_billing_document_sequences_serial CHECK (next_serial >= 1)
);

CREATE TABLE polar_billing.billing_orders (
    order_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    plan_id UUID NOT NULL,
    plan_code VARCHAR(40) NOT NULL,
    plan_name VARCHAR(120) NOT NULL,
    billing_cycle VARCHAR(10) NOT NULL DEFAULT 'MONTHLY',
    order_kind VARCHAR(20) NOT NULL DEFAULT 'NEW',
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    base_amount_paise BIGINT NOT NULL DEFAULT 0,
    proration_credit_paise BIGINT NOT NULL DEFAULT 0,
    taxable_paise BIGINT NOT NULL DEFAULT 0,
    tax_rate_bp INTEGER NOT NULL DEFAULT 0,
    cgst_paise BIGINT NOT NULL DEFAULT 0,
    sgst_paise BIGINT NOT NULL DEFAULT 0,
    igst_paise BIGINT NOT NULL DEFAULT 0,
    total_paise BIGINT NOT NULL DEFAULT 0,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    place_of_supply_state VARCHAR(100),
    tax_applied BOOLEAN NOT NULL DEFAULT FALSE,
    order_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    gateway VARCHAR(20) NOT NULL DEFAULT 'SIMULATED',
    gateway_order_id VARCHAR(120),
    status SMALLINT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMPTZ,
    row_version BIGINT NOT NULL DEFAULT 1,
    remarks TEXT,
    CONSTRAINT fk_billing_orders_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_billing_orders_plan FOREIGN KEY (plan_id)
        REFERENCES polar_sys.sys_subscription_plans (plan_id),
    CONSTRAINT ck_billing_orders_cycle CHECK (billing_cycle IN ('MONTHLY', 'ANNUAL')),
    CONSTRAINT ck_billing_orders_kind CHECK (order_kind IN ('NEW', 'RENEWAL', 'UPGRADE', 'OFFLINE')),
    CONSTRAINT ck_billing_orders_status CHECK (order_status IN ('PENDING', 'PAID', 'FAILED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_billing_orders_gateway CHECK (gateway IN ('RAZORPAY', 'SIMULATED', 'OFFLINE')),
    CONSTRAINT ck_billing_orders_amounts CHECK (
        base_amount_paise >= 0 AND proration_credit_paise >= 0 AND taxable_paise >= 0
        AND cgst_paise >= 0 AND sgst_paise >= 0 AND igst_paise >= 0 AND total_paise >= 0
    ),
    CONSTRAINT ck_billing_orders_lifecycle CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_billing_orders_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_billing_orders_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_billing_orders_row_version CHECK (row_version >= 1)
);

CREATE INDEX ix_billing_orders_tenant
    ON polar_billing.billing_orders (tenant_id, created_at DESC);
CREATE INDEX ix_billing_orders_gateway_order
    ON polar_billing.billing_orders (gateway_order_id) WHERE gateway_order_id IS NOT NULL;

CREATE TABLE polar_billing.billing_payments (
    payment_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    order_id UUID NOT NULL,
    amount_paise BIGINT NOT NULL,
    tds_paise BIGINT NOT NULL DEFAULT 0,
    gross_paise BIGINT NOT NULL,
    refunded_paise BIGINT NOT NULL DEFAULT 0,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    payment_status VARCHAR(24) NOT NULL DEFAULT 'CAPTURED',
    gateway VARCHAR(20) NOT NULL,
    gateway_payment_id VARCHAR(120),
    payment_reference VARCHAR(120),
    payment_date DATE,
    paid_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notes VARCHAR(500),
    status SMALLINT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMPTZ,
    row_version BIGINT NOT NULL DEFAULT 1,
    remarks TEXT,
    CONSTRAINT fk_billing_payments_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_billing_payments_order FOREIGN KEY (order_id)
        REFERENCES polar_billing.billing_orders (order_id),
    CONSTRAINT ck_billing_payments_status CHECK (
        payment_status IN ('CAPTURED', 'PARTIALLY_REFUNDED', 'REFUNDED', 'FAILED')
    ),
    CONSTRAINT ck_billing_payments_gateway CHECK (gateway IN ('RAZORPAY', 'SIMULATED', 'OFFLINE')),
    CONSTRAINT ck_billing_payments_amounts CHECK (
        amount_paise >= 0 AND tds_paise >= 0 AND gross_paise >= 0
        AND refunded_paise >= 0 AND refunded_paise <= amount_paise
    ),
    CONSTRAINT ck_billing_payments_lifecycle CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_billing_payments_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_billing_payments_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_billing_payments_row_version CHECK (row_version >= 1)
);

CREATE INDEX ix_billing_payments_tenant
    ON polar_billing.billing_payments (tenant_id, paid_at DESC);
CREATE UNIQUE INDEX uq_billing_payments_order_captured
    ON polar_billing.billing_payments (order_id)
    WHERE payment_status <> 'FAILED' AND is_deleted = FALSE;
CREATE UNIQUE INDEX uq_billing_payments_gateway_id
    ON polar_billing.billing_payments (gateway, gateway_payment_id)
    WHERE gateway_payment_id IS NOT NULL AND is_deleted = FALSE;

CREATE TABLE polar_billing.billing_invoices (
    invoice_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    order_id UUID NOT NULL,
    payment_id UUID NOT NULL,
    invoice_number VARCHAR(16) NOT NULL,
    financial_year VARCHAR(10) NOT NULL,
    document_title VARCHAR(30) NOT NULL,
    invoice_date DATE NOT NULL,
    supplier_legal_name VARCHAR(200) NOT NULL,
    supplier_address TEXT NOT NULL,
    supplier_state VARCHAR(100) NOT NULL,
    supplier_gstin VARCHAR(15),
    recipient_legal_name VARCHAR(200) NOT NULL,
    recipient_address TEXT NOT NULL,
    recipient_state VARCHAR(100) NOT NULL,
    recipient_gstin VARCHAR(15),
    place_of_supply_state VARCHAR(100) NOT NULL,
    sac_code VARCHAR(20),
    plan_code VARCHAR(40) NOT NULL,
    plan_name VARCHAR(120) NOT NULL,
    billing_cycle VARCHAR(10) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    base_amount_paise BIGINT NOT NULL,
    proration_credit_paise BIGINT NOT NULL DEFAULT 0,
    taxable_paise BIGINT NOT NULL,
    tax_rate_bp INTEGER NOT NULL DEFAULT 0,
    cgst_paise BIGINT NOT NULL DEFAULT 0,
    sgst_paise BIGINT NOT NULL DEFAULT 0,
    igst_paise BIGINT NOT NULL DEFAULT 0,
    total_paise BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    tax_applied BOOLEAN NOT NULL DEFAULT FALSE,
    authorised_signatory VARCHAR(150) NOT NULL DEFAULT 'Authorised Signatory',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_billing_invoices_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_billing_invoices_order FOREIGN KEY (order_id)
        REFERENCES polar_billing.billing_orders (order_id),
    CONSTRAINT fk_billing_invoices_payment FOREIGN KEY (payment_id)
        REFERENCES polar_billing.billing_payments (payment_id),
    CONSTRAINT uq_billing_invoices_number UNIQUE (invoice_number),
    CONSTRAINT uq_billing_invoices_order UNIQUE (order_id),
    CONSTRAINT ck_billing_invoices_serial_length CHECK (char_length(invoice_number) <= 16),
    CONSTRAINT ck_billing_invoices_title CHECK (document_title IN ('Tax Invoice', 'Invoice', 'Bill of Supply')),
    CONSTRAINT ck_billing_invoices_amounts CHECK (
        base_amount_paise >= 0 AND proration_credit_paise >= 0 AND taxable_paise >= 0
        AND cgst_paise >= 0 AND sgst_paise >= 0 AND igst_paise >= 0 AND total_paise >= 0
    )
);

CREATE INDEX ix_billing_invoices_tenant
    ON polar_billing.billing_invoices (tenant_id, invoice_date DESC);

CREATE TABLE polar_billing.billing_credit_notes (
    credit_note_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    invoice_id UUID NOT NULL,
    payment_id UUID NOT NULL,
    credit_note_number VARCHAR(16) NOT NULL,
    financial_year VARCHAR(10) NOT NULL,
    credit_note_date DATE NOT NULL,
    reason VARCHAR(500) NOT NULL,
    amount_paise BIGINT NOT NULL,
    taxable_reversal_paise BIGINT NOT NULL DEFAULT 0,
    cgst_paise BIGINT NOT NULL DEFAULT 0,
    sgst_paise BIGINT NOT NULL DEFAULT 0,
    igst_paise BIGINT NOT NULL DEFAULT 0,
    total_paise BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_billing_credit_notes_tenant FOREIGN KEY (tenant_id)
        REFERENCES polar_tenant.tenant_tenants (tenant_id),
    CONSTRAINT fk_billing_credit_notes_invoice FOREIGN KEY (invoice_id)
        REFERENCES polar_billing.billing_invoices (invoice_id),
    CONSTRAINT fk_billing_credit_notes_payment FOREIGN KEY (payment_id)
        REFERENCES polar_billing.billing_payments (payment_id),
    CONSTRAINT uq_billing_credit_notes_number UNIQUE (credit_note_number),
    CONSTRAINT ck_billing_credit_notes_serial_length CHECK (char_length(credit_note_number) <= 16),
    CONSTRAINT ck_billing_credit_notes_amounts CHECK (
        amount_paise > 0 AND taxable_reversal_paise >= 0
        AND cgst_paise >= 0 AND sgst_paise >= 0 AND igst_paise >= 0 AND total_paise >= 0
    )
);

CREATE INDEX ix_billing_credit_notes_tenant
    ON polar_billing.billing_credit_notes (tenant_id, credit_note_date DESC);

CREATE TABLE polar_sys.billing_webhook_events (
    event_id VARCHAR(120) NOT NULL,
    gateway VARCHAR(20) NOT NULL DEFAULT 'RAZORPAY',
    event_type VARCHAR(120) NOT NULL,
    payload_sha256 VARCHAR(64) NOT NULL,
    process_status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED',
    error_message VARCHAR(500),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    CONSTRAINT pk_billing_webhook_events PRIMARY KEY (gateway, event_id),
    CONSTRAINT ck_billing_webhook_events_status CHECK (process_status IN ('PROCESSED', 'IGNORED', 'FAILED'))
);

-- Append-only invoice and credit-note guards.
CREATE OR REPLACE FUNCTION polar_billing.prevent_billing_document_mutation()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP IN ('UPDATE', 'DELETE') THEN
        RAISE EXCEPTION '% is immutable; % is not allowed', TG_TABLE_NAME, TG_OP;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_billing_invoices_immutable
    BEFORE UPDATE OR DELETE ON polar_billing.billing_invoices
    FOR EACH ROW EXECUTE FUNCTION polar_billing.prevent_billing_document_mutation();
CREATE TRIGGER trg_billing_credit_notes_immutable
    BEFORE UPDATE OR DELETE ON polar_billing.billing_credit_notes
    FOR EACH ROW EXECUTE FUNCTION polar_billing.prevent_billing_document_mutation();

-- RLS: tenant-owned billing tables are visible to their tenant and to the
-- platform billing console for cross-tenant views.
ALTER TABLE polar_billing.billing_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_profiles FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_profiles_scope_policy ON polar_billing.billing_profiles
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_orders FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_orders_scope_policy ON polar_billing.billing_orders
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_payments FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_payments_scope_policy ON polar_billing.billing_payments
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_invoices ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_invoices FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_invoices_scope_policy ON polar_billing.billing_invoices
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_credit_notes ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_credit_notes FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_credit_notes_scope_policy ON polar_billing.billing_credit_notes
    FOR ALL
    USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

GRANT USAGE ON SCHEMA polar_billing TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA polar_billing TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON polar_sys.billing_document_sequences, polar_sys.billing_webhook_events TO polar_runtime;

ALTER TABLE polar_audit.audit_events
    DROP CONSTRAINT ck_audit_events_action;

ALTER TABLE polar_audit.audit_events
    ADD CONSTRAINT ck_audit_events_action CHECK (
        action IN (
            'TENANT_CREATED',
            'TENANT_SUSPENDED',
            'TENANT_ACTIVATED',
            'TENANT_DELETED',
            'EMPLOYEE_CREATED',
            'EMPLOYEE_UPDATED',
            'EMPLOYEE_DEACTIVATED',
            'EMPLOYEE_DELETED',
            'EMPLOYEE_USER_PROVISIONED',
            'EMPLOYEE_USER_DEPROVISIONED',
            'ATTENDANCE_MANUAL_ENTRY',
            'ATTENDANCE_CORRECTED',
            'ATTENDANCE_REGULARIZATION_SUBMITTED',
            'ATTENDANCE_REGULARIZATION_APPROVED',
            'ATTENDANCE_REGULARIZATION_REJECTED',
            'ATTENDANCE_REGULARIZATION_CANCELLED',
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
            'SCHEDULER_JOB_TRIGGERED',
            'AUDIT_RETENTION_PURGE',
            'ORG_DIVISION_CREATED',
            'ORG_DIVISION_UPDATED',
            'ORG_DIVISION_DELETED',
            'ORG_TEAM_CREATED',
            'ORG_TEAM_UPDATED',
            'ORG_TEAM_DELETED',
            'ORG_TEAM_MEMBER_ADDED',
            'ORG_TEAM_MEMBER_REMOVED',
            'ORG_JOB_GRADE_CREATED',
            'ORG_JOB_GRADE_UPDATED',
            'ORG_JOB_GRADE_DELETED',
            'ORG_COST_CENTER_CREATED',
            'ORG_COST_CENTER_UPDATED',
            'ORG_COST_CENTER_DELETED',
            'ORG_POSITION_CREATED',
            'ORG_POSITION_UPDATED',
            'ORG_POSITION_FILLED',
            'ORG_POSITION_VACATED',
            'ORG_POSITION_DELETED',
            'EMPLOYEE_EDUCATION_CREATED',
            'EMPLOYEE_EDUCATION_UPDATED',
            'EMPLOYEE_EDUCATION_DELETED',
            'EMPLOYEE_FAMILY_CREATED',
            'EMPLOYEE_FAMILY_UPDATED',
            'EMPLOYEE_FAMILY_DELETED',
            'BANK_ACCOUNT_CREATED',
            'BANK_ACCOUNT_UPDATED',
            'BANK_ACCOUNT_VERIFIED',
            'BANK_ACCOUNT_DELETED',
            'BANK_ACCOUNT_VIEWED',
            'STATUTORY_ID_CREATED',
            'STATUTORY_ID_UPDATED',
            'STATUTORY_ID_VERIFIED',
            'STATUTORY_ID_DELETED',
            'STATUTORY_ID_VIEWED',
            'EMPLOYEE_LIFECYCLE_EVENT_RECORDED',
            'EMPLOYEE_PROBATION_REVIEWED',
            'EMPLOYEE_DOCUMENT_CREATED',
            'EMPLOYEE_DOCUMENT_UPDATED',
            'EMPLOYEE_DOCUMENT_DELETED',
            'EMPLOYEE_EXIT_INITIATED',
            'EMPLOYEE_EXIT_CLEARANCE_UPDATED',
            'EMPLOYEE_EXIT_COMPLETED',
            'OVERTIME_POLICY_UPDATED',
            'OVERTIME_APPROVED',
            'OVERTIME_REJECTED',
            'OVERTIME_CALCULATION_JOB_RUN',
            'MISSING_PUNCH_DETECTION_JOB_RUN',
            'MISSING_PUNCH_REGULARIZED',
            'MISSING_PUNCH_IGNORED',
            'LEAVE_WORKFLOW_UPDATED',
            'LEAVE_APPROVAL_STAGE_APPROVED',
            'LEAVE_APPROVAL_OVERRIDDEN',
            'LEAVE_ENCASHMENT_POLICY_UPDATED',
            'LEAVE_ENCASHMENT_REQUESTED',
            'LEAVE_ENCASHMENT_APPROVED',
            'LEAVE_ENCASHMENT_REJECTED',
            'LEAVE_ENCASHMENT_PROCESSED',
            'MATERNITY_PATERNITY_POLICY_UPDATED',
            'SHIFT_ROTATION_PATTERN_CREATED',
            'SHIFT_ROTATION_PATTERN_UPDATED',
            'SHIFT_ROTATION_PATTERN_DELETED',
            'SHIFT_ROTATION_ASSIGNED',
            'SHIFT_ROTATION_ENDED',
            'SHIFT_SWAP_REQUESTED',
            'SHIFT_SWAP_CONSENT_RECORDED',
            'SHIFT_SWAP_APPROVED',
            'SHIFT_SWAP_REJECTED',
            'SHIFT_SWAP_CANCELLED',
            'LEAVE_CARRY_FORWARD_JOB_RUN',
            'TENANT_MASTERS_SEEDED',
            'PLATFORM_MASTER_BROADCAST',
            'ORG_EMPLOYMENT_TYPES_IMPORTED',
            'LEAVE_TYPES_IMPORTED',
            'AUTH_MFA_ENROLLED',
            'AUTH_MFA_VERIFIED',
            'AUTH_MFA_DISABLED',
            'AUTH_MFA_RESET',
            'AUTH_LOGIN_SUCCESS',
            'AUTH_LOGIN_FAILED',
            'AUTH_LOCKED',
            'AUTH_LOGOUT',
            'AUTH_PASSWORD_RESET_REQUESTED',
            'AUTH_PASSWORD_RESET',
            'AUTH_EMAIL_VERIFIED',
            'AUTH_EMAIL_VERIFICATION_RESENT',
            'AUTH_UNLOCKED',
            'PLATFORM_FEATURE_CREATED',
            'PLATFORM_FEATURE_UPDATED',
            'PLATFORM_PLAN_CREATED',
            'PLATFORM_PLAN_UPDATED',
            'PLATFORM_SUBSCRIPTION_ASSIGNED',
            'PLATFORM_WORKFLOW_TEMPLATE_CREATED',
            'PLATFORM_WORKFLOW_TEMPLATE_UPDATED',
            'PLATFORM_NOTIFICATION_TEMPLATE_CREATED',
            'PLATFORM_NOTIFICATION_TEMPLATE_UPDATED',
            'PRIVACY_NOTICE_ACCEPTED',
            'PRIVACY_NOTICE_WITHDRAWN',
            'PRIVACY_NOTICE_PUBLISHED',
            'PERSONAL_DATA_EXPORT_REQUESTED',
            'PERSONAL_DATA_EXPORT_COMPLETED',
            'PERSONAL_DATA_EXPORT_DOWNLOADED',
            'ERASURE_REQUESTED',
            'ERASURE_APPROVED',
            'ERASURE_REJECTED',
            'ERASURE_COMPLETED',
            'RETENTION_CONFIG_UPDATED',
            'RETENTION_PURGE_COMPLETED',
            'BREACH_INCIDENT_RECORDED',
            'BREACH_INCIDENT_UPDATED',
            'BREACH_INCIDENT_NOTIFIED',
            'BREACH_INCIDENT_CLOSED',
            'BREACH_DEADLINE_REMINDER_SENT',
            'EMPLOYEE_CATEGORY_CREATED',
            'EMPLOYEE_CATEGORY_UPDATED',
            'ESTABLISHMENT_TYPE_CREATED',
            'ESTABLISHMENT_TYPE_UPDATED',
            'EMPLOYEE_IMPORT_STARTED',
            'EMPLOYEE_IMPORT_COMPLETED',
            'EMPLOYEE_BULK_UPDATED',
            'ATTENDANCE_MUSTER_EXPORTED',
            'REPORT_VIEWED',
            'REPORT_EXPORTED',
            'AUDIT_EXPORTED',
            'EMPLOYEE_DOCUMENT_FILE_UPLOADED',
            'EMPLOYEE_DOCUMENT_FILE_DELETED',
            'SUBSCRIPTION_PLAN_CHANGED',
            'TENANT_OFFBOARD_SCHEDULED',
            'TENANT_OFFBOARD_ARCHIVED',
            'TENANT_OFFBOARD_PURGED',
            'TENANT_EXPORT_REQUESTED',
            'TENANT_EXPORT_COMPLETED',
            'LEAVE_APPROVED_CANCELLED',
            'LEAVE_ESCALATED',
            'DELEGATION_CREATED',
            'DELEGATION_REVOKED',
            'AUTH_PASSWORD_CHANGED',
            'CUSTOM_FIELD_CREATED',
            'CUSTOM_FIELD_UPDATED',
            'CUSTOM_FIELD_DEACTIVATED',
            'ONBOARDING_TEMPLATE_ITEM_CREATED',
            'ONBOARDING_TEMPLATE_ITEM_UPDATED',
            'ONBOARDING_TEMPLATE_ITEM_DELETED',
            'ONBOARDING_TASK_CREATED',
            'ONBOARDING_TASK_COMPLETED',
            'ONBOARDING_TASK_REOPENED',
            'EMPLOYEE_CHANGE_REQUEST_CREATED',
            'EMPLOYEE_CHANGE_REQUEST_APPROVED',
            'EMPLOYEE_CHANGE_REQUEST_REJECTED',
            'EMPLOYEE_CHANGE_REQUEST_CANCELLED',
            'LETTER_TEMPLATE_CREATED',
            'LETTER_TEMPLATE_UPDATED',
            'LETTER_TEMPLATE_DELETED',
            'LETTER_GENERATED',
            'LETTER_SENT',
            'LETTER_ACKNOWLEDGED',
            'NOTIFICATION_PREFERENCES_UPDATED',
            'AUTH_SESSION_REVOKED',
            'ROLE_CREATED',
            'ROLE_UPDATED',
            'ROLE_PERMISSIONS_UPDATED',
            'USER_ROLE_CHANGED',
            'ORG_PROFILE_LOGO_UPDATED',
            'EMPLOYEE_PHOTO_UPDATED',
            'OPTIONAL_HOLIDAY_SELECTED',
            'OPTIONAL_HOLIDAY_DESELECTED',
            'COMP_OFF_ADJUSTED',
            'REPORT_SCHEDULE_CREATED',
            'REPORT_SCHEDULE_UPDATED',
            'REPORT_SCHEDULE_DELETED',
            'REPORT_SCHEDULE_RUN',
            'PLATFORM_MASTER_CREATED',
            'PLATFORM_MASTER_UPDATED',
            'PLATFORM_MASTER_DEACTIVATED',
            'PLATFORM_MASTER_IMPORTED',
            'AUTH_STEP_UP_SUCCESS',
            'AUTH_STEP_UP_FAILED',
            'AUTH_REFRESH_REUSED',
            'PLATFORM_OPERATOR_INVITED',
            'PLATFORM_OPERATOR_UPDATED',
            'PLATFORM_OPERATOR_DISABLED',
            'PLATFORM_OPERATOR_ENABLED',
            'PLATFORM_OPERATOR_PASSWORD_RESET',
            'PLATFORM_OPERATOR_UNLOCKED',
            'PLATFORM_SETTINGS_UPDATED',
            'PLATFORM_ANNOUNCEMENT_CREATED',
            'PLATFORM_ANNOUNCEMENT_SENT',
            'PLATFORM_ANNOUNCEMENT_SCHEDULED',
            'PLATFORM_CONTACT_LOGGED',
            'SUPPORT_REQUEST_CREATED',
            'SUPPORT_REQUEST_UPDATED',
            'COMPLIANCE_CLOCK_UPDATED',
            'PLATFORM_BREACH_CONFIG_UPDATED',
            'BREACH_EVIDENCE_EXPORTED',
            'PLATFORM_MFA_OPTIONAL',
            'SUBSCRIPTION_REQUESTED',
            'SUBSCRIPTION_REQUEST_APPROVED',
            'SUBSCRIPTION_REQUEST_REJECTED',
            'SUBSCRIPTION_REQUEST_CANCELLED',
            'SUBSCRIPTION_ACTIVATED',
            'SUBSCRIPTION_TRIAL_EXPIRED',
            'SUBSCRIPTION_TRIAL_REMINDER_SENT',
            'BILLING_PROFILE_UPDATED',
            'BILLING_ORDER_CREATED',
            'BILLING_PAYMENT_CAPTURED',
            'BILLING_PAYMENT_FAILED',
            'BILLING_WEBHOOK_PROCESSED',
            'BILLING_WEBHOOK_REJECTED',
            'BILLING_INVOICE_ISSUED',
            'BILLING_CREDIT_NOTE_ISSUED',
            'BILLING_REFUND_PROCESSED',
            'BILLING_OFFLINE_PAYMENT_RECORDED',
            'BILLING_RECONCILED',
            'BILLING_PLAN_DOWNGRADE_SCHEDULED',
            'BILLING_PLAN_DOWNGRADE_APPLIED',
            'SUBSCRIPTION_PAST_DUE',
            'SUBSCRIPTION_PAYMENT_REMINDER_SENT'
        )
    );
