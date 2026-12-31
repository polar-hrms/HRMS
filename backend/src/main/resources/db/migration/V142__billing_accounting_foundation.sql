-- V142__billing_accounting_foundation.sql
-- Additive schema for in-house billing and accounting:
--   * DEMO/LIVE mode settings, demo supplier seed and configurable credit-note prefix
--   * state-code master and GSTIN details on documents
--   * plan price versions, order idempotency/expiry, comp grants, cancellation fields
--   * double-entry ledger (polar_gl), settlements, write-offs, period close
--   * outbox events, alerts, payment attempts, invoice PDF hash store
-- Never removes an existing allowed CHECK value; every audit action list is a superset.

-- ---------------------------------------------------------------------------
-- Demo-mode settings (editable, never hard-coded in application code)
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_app_settings
    (setting_key, setting_value, description, created_by, updated_by)
VALUES
    ('billing.mode', '"DEMO"'::jsonb, 'Billing mode: DEMO (sample books, never live) or LIVE', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.live_enabled', 'false'::jsonb, 'Owner switch for LIVE payments; must be true with confirmed real legal fields', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.supplier_cin', '"U00000TG0000PTC000000"'::jsonb, 'Supplier CIN printed on invoices (demo placeholder until confirmed)', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.credit_note_prefix', '"CRN"'::jsonb, 'Credit note serial prefix, at most 4 characters', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.credit_note_window_months', '12'::jsonb, 'Maximum months after invoice date for a credit note; CA must confirm the legal window', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('billing.price_notice_days', '30'::jsonb, 'Days of notice before a new plan price applies', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT (setting_key) WHERE is_deleted = FALSE DO NOTHING;

UPDATE polar_sys.sys_app_settings
   SET setting_value = '"POLAR Demo (Unregistered Concept)"'::jsonb
 WHERE setting_key = 'billing.supplier_legal_name' AND setting_value = '""'::jsonb AND is_deleted = FALSE;
UPDATE polar_sys.sys_app_settings
   SET setting_value = '"Demo Address, Hyderabad, Telangana 500001"'::jsonb
 WHERE setting_key = 'billing.supplier_address' AND setting_value = '""'::jsonb AND is_deleted = FALSE;
UPDATE polar_sys.sys_app_settings
   SET setting_value = '"Telangana"'::jsonb
 WHERE setting_key = 'billing.supplier_state' AND setting_value = '""'::jsonb AND is_deleted = FALSE;
UPDATE polar_sys.sys_app_settings
   SET setting_value = '"36AAAAA0000A1Z5"'::jsonb
 WHERE setting_key = 'billing.supplier_gstin' AND setting_value = '""'::jsonb AND is_deleted = FALSE;
UPDATE polar_sys.sys_app_settings
   SET setting_value = '"998314"'::jsonb
 WHERE setting_key = 'billing.sac_code' AND setting_value = '""'::jsonb AND is_deleted = FALSE;

CREATE TABLE IF NOT EXISTS polar_sys.sys_gst_states (
    state_code CHAR(2) PRIMARY KEY,
    state_name VARCHAR(80) NOT NULL,
    CONSTRAINT uq_sys_gst_states_name UNIQUE (state_name)
);

INSERT INTO polar_sys.sys_gst_states (state_code, state_name) VALUES
    ('01', 'Jammu and Kashmir'), ('02', 'Himachal Pradesh'), ('03', 'Punjab'),
    ('04', 'Chandigarh'), ('05', 'Uttarakhand'), ('06', 'Haryana'), ('07', 'Delhi'),
    ('08', 'Rajasthan'), ('09', 'Uttar Pradesh'), ('10', 'Bihar'), ('11', 'Sikkim'),
    ('12', 'Arunachal Pradesh'), ('13', 'Nagaland'), ('14', 'Manipur'), ('15', 'Mizoram'),
    ('16', 'Tripura'), ('17', 'Meghalaya'), ('18', 'Assam'), ('19', 'West Bengal'),
    ('20', 'Jharkhand'), ('21', 'Odisha'), ('22', 'Chhattisgarh'), ('23', 'Madhya Pradesh'),
    ('24', 'Gujarat'), ('25', 'Daman and Diu'), ('26', 'Dadra and Nagar Haveli and Daman and Diu'),
    ('27', 'Maharashtra'), ('29', 'Karnataka'), ('30', 'Goa'), ('31', 'Lakshadweep'),
    ('32', 'Kerala'), ('33', 'Tamil Nadu'), ('34', 'Puducherry'),
    ('35', 'Andaman and Nicobar Islands'), ('36', 'Telangana'), ('37', 'Andhra Pradesh'),
    ('38', 'Ladakh'), ('97', 'Other Territory')
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------------------
-- Subscription, order, payment, invoice, credit-note and profile columns
-- ---------------------------------------------------------------------------
ALTER TABLE polar_tenant.tenant_subscriptions
    ADD COLUMN IF NOT EXISTS scheduled_billing_cycle VARCHAR(10),
    ADD COLUMN IF NOT EXISTS cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS cancellation_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS cancellation_requested_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS subscription_price_paise BIGINT,
    ADD COLUMN IF NOT EXISTS dunning_stage SMALLINT NOT NULL DEFAULT 0;

ALTER TABLE polar_tenant.tenant_subscriptions
    ADD CONSTRAINT ck_tenant_subscriptions_dunning_stage CHECK (dunning_stage BETWEEN 0 AND 6);

ALTER TABLE polar_billing.billing_profiles
    ADD COLUMN IF NOT EXISTS billing_email VARCHAR(200),
    ADD COLUMN IF NOT EXISTS state_code CHAR(2);

ALTER TABLE polar_billing.billing_orders
    ADD COLUMN IF NOT EXISTS book_mode VARCHAR(12) NOT NULL DEFAULT 'UNCLASSIFIED',
    ADD COLUMN IF NOT EXISTS gateway_mode VARCHAR(12) NOT NULL DEFAULT 'DEMO',
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(120),
    ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS list_price_paise BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS comp_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS comp_approved_by UUID,
    ADD COLUMN IF NOT EXISTS comp_end_date DATE;

ALTER TABLE polar_billing.billing_orders DROP CONSTRAINT ck_billing_orders_kind;
ALTER TABLE polar_billing.billing_orders
    ADD CONSTRAINT ck_billing_orders_kind CHECK (
        order_kind IN ('NEW', 'RENEWAL', 'UPGRADE', 'OFFLINE', 'DOWNGRADE', 'COMP', 'CYCLE_CHANGE')
    );
ALTER TABLE polar_billing.billing_orders DROP CONSTRAINT ck_billing_orders_gateway;
ALTER TABLE polar_billing.billing_orders
    ADD CONSTRAINT ck_billing_orders_gateway CHECK (
        gateway IN ('RAZORPAY', 'SIMULATED', 'OFFLINE', 'COMP')
    );

CREATE UNIQUE INDEX IF NOT EXISTS uq_billing_orders_idempotency
    ON polar_billing.billing_orders (tenant_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL AND is_deleted = FALSE;
CREATE INDEX IF NOT EXISTS ix_billing_orders_pending_expiry
    ON polar_billing.billing_orders (order_status, expires_at)
    WHERE order_status = 'PENDING' AND is_deleted = FALSE;

ALTER TABLE polar_billing.billing_payments
    ADD COLUMN IF NOT EXISTS book_mode VARCHAR(12) NOT NULL DEFAULT 'UNCLASSIFIED';

CREATE UNIQUE INDEX IF NOT EXISTS uq_billing_payments_offline_reference
    ON polar_billing.billing_payments (tenant_id, payment_reference)
    WHERE gateway = 'OFFLINE' AND payment_reference IS NOT NULL AND is_deleted = FALSE;

ALTER TABLE polar_billing.billing_invoices
    ADD COLUMN IF NOT EXISTS book_mode VARCHAR(12) NOT NULL DEFAULT 'UNCLASSIFIED',
    ADD COLUMN IF NOT EXISTS supplier_cin VARCHAR(21),
    ADD COLUMN IF NOT EXISTS supplier_state_code CHAR(2),
    ADD COLUMN IF NOT EXISTS recipient_state_code CHAR(2),
    ADD COLUMN IF NOT EXISTS place_of_supply_state_code CHAR(2),
    ADD COLUMN IF NOT EXISTS recipient_billing_email VARCHAR(200);

ALTER TABLE polar_billing.billing_invoices DROP CONSTRAINT ck_billing_invoices_title;
ALTER TABLE polar_billing.billing_invoices
    ADD CONSTRAINT ck_billing_invoices_title CHECK (
        document_title IN (
            'Tax Invoice', 'Invoice', 'Bill of Supply',
            'TEST Tax Invoice', 'TEST Invoice',
            'DEMO - NOT A TAX INVOICE'
        )
    );

ALTER TABLE polar_billing.billing_credit_notes
    ADD COLUMN IF NOT EXISTS book_mode VARCHAR(12) NOT NULL DEFAULT 'UNCLASSIFIED',
    ADD COLUMN IF NOT EXISTS document_title VARCHAR(40) NOT NULL DEFAULT 'Credit Note',
    ADD COLUMN IF NOT EXISTS gateway_refund_id VARCHAR(120),
    ADD COLUMN IF NOT EXISTS gateway_status VARCHAR(30),
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(120);

CREATE UNIQUE INDEX IF NOT EXISTS uq_billing_credit_notes_idempotency
    ON polar_billing.billing_credit_notes (tenant_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

ALTER TABLE polar_sys.billing_document_sequences DROP CONSTRAINT ck_billing_document_sequences_type;
ALTER TABLE polar_sys.billing_document_sequences
    ADD CONSTRAINT ck_billing_document_sequences_type CHECK (
        doc_type IN (
            'INVOICE', 'CREDIT_NOTE', 'TEST_INVOICE', 'TEST_CREDIT_NOTE',
            'DEMO_INVOICE', 'DEMO_CREDIT_NOTE'
        )
    );

ALTER TABLE polar_sys.billing_webhook_events
    ADD COLUMN IF NOT EXISTS attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMPTZ;

ALTER TABLE polar_sys.billing_webhook_events DROP CONSTRAINT ck_billing_webhook_events_status;
ALTER TABLE polar_sys.billing_webhook_events
    ADD CONSTRAINT ck_billing_webhook_events_status CHECK (
        process_status IN ('PROCESSED', 'IGNORED', 'FAILED', 'PENDING', 'PROCESSING', 'DEAD')
    );

-- Existing documents become DEMO only when test_mode is set. Rows without a
-- definite classification stay UNCLASSIFIED and are reported, never guessed.
UPDATE polar_billing.billing_orders SET book_mode = 'DEMO' WHERE book_mode = 'UNCLASSIFIED' AND test_mode = TRUE;
UPDATE polar_billing.billing_payments p SET book_mode = 'DEMO'
 WHERE p.book_mode = 'UNCLASSIFIED'
   AND EXISTS (SELECT 1 FROM polar_billing.billing_orders o WHERE o.order_id = p.order_id AND o.test_mode = TRUE);
UPDATE polar_billing.billing_invoices SET book_mode = 'DEMO' WHERE book_mode = 'UNCLASSIFIED' AND test_mode = TRUE;
UPDATE polar_billing.billing_credit_notes SET book_mode = 'DEMO' WHERE book_mode = 'UNCLASSIFIED' AND test_mode = TRUE;

-- ---------------------------------------------------------------------------
-- Plan price versions
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS polar_sys.sys_plan_price_versions (
    price_version_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_id UUID NOT NULL REFERENCES polar_sys.sys_subscription_plans (plan_id),
    monthly_price NUMERIC(12, 2) NOT NULL,
    annual_price NUMERIC(12, 2) NOT NULL,
    effective_from DATE NOT NULL,
    notice_days INTEGER NOT NULL DEFAULT 0,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sys_plan_price_versions UNIQUE (plan_id, effective_from),
    CONSTRAINT ck_sys_plan_price_versions_prices CHECK (monthly_price >= 0 AND annual_price >= 0)
);

INSERT INTO polar_sys.sys_plan_price_versions
    (plan_id, monthly_price, annual_price, effective_from, notice_days, created_by)
SELECT plan_id, monthly_price, annual_price, DATE '2020-01-01', 0,
       '00000000-0000-0000-0000-000000000000'
FROM polar_sys.sys_subscription_plans
ON CONFLICT (plan_id, effective_from) DO NOTHING;

-- ---------------------------------------------------------------------------
-- Outbox events, alerts, payment attempts, PDF hash store, write-offs, settlements
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS polar_sys.billing_events (
    event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_key VARCHAR(160) NOT NULL UNIQUE,
    event_type VARCHAR(60) NOT NULL,
    tenant_id UUID,
    aggregate_id UUID,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    book_mode VARCHAR(12) NOT NULL DEFAULT 'DEMO',
    event_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_error VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    CONSTRAINT ck_billing_events_status CHECK (
        event_status IN ('PENDING', 'PROCESSING', 'DONE', 'FAILED', 'DEAD')
    )
);
CREATE INDEX IF NOT EXISTS ix_billing_events_due
    ON polar_sys.billing_events (event_status, next_attempt_at);
CREATE INDEX IF NOT EXISTS ix_billing_events_tenant
    ON polar_sys.billing_events (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS polar_sys.billing_alerts (
    alert_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    alert_type VARCHAR(60) NOT NULL,
    severity VARCHAR(20) NOT NULL DEFAULT 'WARNING',
    tenant_id UUID,
    message VARCHAR(1000) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    alert_status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    acknowledged_by UUID,
    acknowledged_at TIMESTAMPTZ,
    CONSTRAINT ck_billing_alerts_status CHECK (alert_status IN ('OPEN', 'ACKNOWLEDGED'))
);

CREATE TABLE IF NOT EXISTS polar_billing.billing_payment_attempts (
    attempt_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    order_id UUID,
    gateway_payment_id VARCHAR(120),
    reason VARCHAR(500),
    attempt_status VARCHAR(20) NOT NULL DEFAULT 'FAILED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_billing_payment_attempts_tenant
    ON polar_billing.billing_payment_attempts (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS polar_billing.billing_invoice_pdfs (
    invoice_id UUID PRIMARY KEY REFERENCES polar_billing.billing_invoices (invoice_id),
    sha256 VARCHAR(64) NOT NULL,
    byte_size INTEGER NOT NULL,
    pdf_bytes BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS polar_billing.billing_write_offs (
    write_off_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    invoice_id UUID NOT NULL REFERENCES polar_billing.billing_invoices (invoice_id),
    amount_paise BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    journal_id UUID,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_billing_write_offs_amount CHECK (amount_paise > 0)
);

CREATE TABLE IF NOT EXISTS polar_billing.billing_settlements (
    settlement_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    gateway VARCHAR(20) NOT NULL DEFAULT 'RAZORPAY',
    gateway_settlement_id VARCHAR(120) NOT NULL,
    settlement_date DATE NOT NULL,
    gross_paise BIGINT NOT NULL,
    fee_paise BIGINT NOT NULL DEFAULT 0,
    net_paise BIGINT NOT NULL,
    book_mode VARCHAR(12) NOT NULL DEFAULT 'DEMO',
    imported_by UUID NOT NULL,
    journal_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_billing_settlements UNIQUE (gateway, gateway_settlement_id, book_mode),
    CONSTRAINT ck_billing_settlements_amounts CHECK (gross_paise >= 0 AND fee_paise >= 0 AND net_paise >= 0)
);

CREATE TABLE IF NOT EXISTS polar_billing.billing_settlement_items (
    item_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    settlement_id UUID NOT NULL REFERENCES polar_billing.billing_settlements (settlement_id),
    gateway_payment_id VARCHAR(120),
    payment_id UUID,
    amount_paise BIGINT NOT NULL,
    fee_paise BIGINT NOT NULL DEFAULT 0,
    matched BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------------
-- General ledger: double-entry, append-only, one book per mode
-- ---------------------------------------------------------------------------
CREATE SCHEMA IF NOT EXISTS polar_gl;

CREATE TABLE IF NOT EXISTS polar_gl.gl_accounts (
    account_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_code VARCHAR(20) NOT NULL UNIQUE,
    account_name VARCHAR(120) NOT NULL,
    account_type VARCHAR(20) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_gl_accounts_type CHECK (
        account_type IN ('ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'CONTRA', 'EXPENSE', 'MEMO')
    )
);

INSERT INTO polar_gl.gl_accounts (account_code, account_name, account_type) VALUES
    ('1000', 'Cash and Bank', 'ASSET'),
    ('1010', 'Razorpay Clearing', 'ASSET'),
    ('1100', 'Accounts Receivable', 'ASSET'),
    ('1200', 'TDS Receivable', 'ASSET'),
    ('2000', 'GST Output CGST', 'LIABILITY'),
    ('2010', 'GST Output SGST', 'LIABILITY'),
    ('2020', 'GST Output IGST', 'LIABILITY'),
    ('2100', 'Deferred Revenue', 'LIABILITY'),
    ('3000', 'Owner Equity', 'EQUITY'),
    ('4000', 'Revenue - SaaS Subscriptions', 'REVENUE'),
    ('4010', 'Sales Returns and Contra Revenue', 'CONTRA'),
    ('5000', 'Gateway Fees', 'EXPENSE'),
    ('5100', 'Bad Debt Write-off', 'EXPENSE'),
    ('9000', 'Memo Only', 'MEMO')
ON CONFLICT (account_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS polar_gl.gl_journals (
    journal_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    book_mode VARCHAR(12) NOT NULL,
    journal_date DATE NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id UUID,
    source_key VARCHAR(160) NOT NULL,
    tenant_id UUID,
    memo VARCHAR(500),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_gl_journals_source UNIQUE (book_mode, source_key),
    CONSTRAINT ck_gl_journals_book CHECK (book_mode IN ('DEMO', 'LIVE'))
);

CREATE TABLE IF NOT EXISTS polar_gl.gl_journal_lines (
    line_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    journal_id UUID NOT NULL REFERENCES polar_gl.gl_journals (journal_id),
    account_id UUID NOT NULL REFERENCES polar_gl.gl_accounts (account_id),
    tenant_id UUID,
    debit_paise BIGINT NOT NULL DEFAULT 0,
    credit_paise BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_gl_journal_lines_amounts CHECK (
        debit_paise >= 0 AND credit_paise >= 0 AND (debit_paise + credit_paise) > 0
    ),
    CONSTRAINT ck_gl_journal_lines_one_side CHECK (
        NOT (debit_paise > 0 AND credit_paise > 0)
    )
);
CREATE INDEX IF NOT EXISTS ix_gl_journal_lines_journal ON polar_gl.gl_journal_lines (journal_id);
CREATE INDEX IF NOT EXISTS ix_gl_journal_lines_account ON polar_gl.gl_journal_lines (account_id);
CREATE INDEX IF NOT EXISTS ix_gl_journal_lines_tenant ON polar_gl.gl_journal_lines (tenant_id);

CREATE TABLE IF NOT EXISTS polar_gl.gl_period_closes (
    close_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    book_mode VARCHAR(12) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    closed_by UUID NOT NULL,
    closed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_gl_period_closes UNIQUE (book_mode, period_start),
    CONSTRAINT ck_gl_period_closes_range CHECK (period_end >= period_start)
);

CREATE OR REPLACE FUNCTION polar_gl.prevent_gl_mutation()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP IN ('UPDATE', 'DELETE') THEN
        RAISE EXCEPTION '% is append-only; % is not allowed', TG_TABLE_NAME, TG_OP;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_gl_journals_immutable
    BEFORE UPDATE OR DELETE ON polar_gl.gl_journals
    FOR EACH ROW EXECUTE FUNCTION polar_gl.prevent_gl_mutation();
CREATE TRIGGER trg_gl_journal_lines_immutable
    BEFORE UPDATE OR DELETE ON polar_gl.gl_journal_lines
    FOR EACH ROW EXECUTE FUNCTION polar_gl.prevent_gl_mutation();

CREATE OR REPLACE FUNCTION polar_gl.assert_period_open()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM polar_gl.gl_period_closes c
        WHERE c.book_mode = NEW.book_mode
          AND NEW.journal_date BETWEEN c.period_start AND c.period_end
    ) THEN
        RAISE EXCEPTION 'Accounting period is closed for book % on %', NEW.book_mode, NEW.journal_date;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_gl_journals_period_open
    BEFORE INSERT ON polar_gl.gl_journals
    FOR EACH ROW EXECUTE FUNCTION polar_gl.assert_period_open();

ALTER TABLE polar_gl.gl_journals ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_gl.gl_journals FORCE ROW LEVEL SECURITY;
CREATE POLICY gl_journals_scope_policy ON polar_gl.gl_journals
    FOR ALL USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    ) WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_gl.gl_journal_lines ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_gl.gl_journal_lines FORCE ROW LEVEL SECURITY;
CREATE POLICY gl_journal_lines_scope_policy ON polar_gl.gl_journal_lines
    FOR ALL USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    ) WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_gl.gl_period_closes ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_gl.gl_period_closes FORCE ROW LEVEL SECURITY;
CREATE POLICY gl_period_closes_policy ON polar_gl.gl_period_closes
    FOR ALL USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');

GRANT USAGE ON SCHEMA polar_gl TO polar_runtime;
GRANT SELECT, INSERT ON polar_gl.gl_accounts TO polar_runtime;
GRANT SELECT, INSERT ON polar_gl.gl_journals, polar_gl.gl_journal_lines, polar_gl.gl_period_closes TO polar_runtime;
GRANT SELECT, INSERT ON polar_sys.billing_events, polar_sys.billing_alerts, polar_sys.sys_gst_states,
    polar_sys.sys_plan_price_versions TO polar_runtime;
GRANT UPDATE ON polar_sys.billing_events, polar_sys.billing_alerts TO polar_runtime;
GRANT SELECT, INSERT ON polar_billing.billing_payment_attempts, polar_billing.billing_invoice_pdfs,
    polar_billing.billing_write_offs, polar_billing.billing_settlements,
    polar_billing.billing_settlement_items TO polar_runtime;
GRANT UPDATE ON polar_billing.billing_invoice_pdfs TO polar_runtime;

-- ---------------------------------------------------------------------------
-- RLS for new tenant-owned billing tables (follows existing billing pattern)
-- ---------------------------------------------------------------------------
ALTER TABLE polar_billing.billing_payment_attempts ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_payment_attempts FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_payment_attempts_scope_policy ON polar_billing.billing_payment_attempts
    FOR ALL USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    ) WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_invoice_pdfs ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_invoice_pdfs FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_invoice_pdfs_scope_policy ON polar_billing.billing_invoice_pdfs
    FOR ALL USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM polar_billing.billing_invoices i
            WHERE i.invoice_id = billing_invoice_pdfs.invoice_id
              AND i.tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
        )
    ) WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM polar_billing.billing_invoices i
            WHERE i.invoice_id = billing_invoice_pdfs.invoice_id
              AND i.tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
        )
    );

ALTER TABLE polar_billing.billing_write_offs ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_write_offs FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_write_offs_scope_policy ON polar_billing.billing_write_offs
    FOR ALL USING (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    ) WITH CHECK (
        current_setting('app.is_platform_admin', true) = 'true'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
    );

ALTER TABLE polar_billing.billing_settlements ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_settlements FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_settlements_scope_policy ON polar_billing.billing_settlements
    FOR ALL USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');

ALTER TABLE polar_billing.billing_settlement_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE polar_billing.billing_settlement_items FORCE ROW LEVEL SECURITY;
CREATE POLICY billing_settlement_items_scope_policy ON polar_billing.billing_settlement_items
    FOR ALL USING (current_setting('app.is_platform_admin', true) = 'true')
    WITH CHECK (current_setting('app.is_platform_admin', true) = 'true');

-- Notification templates for dunning and billing alerts (IN_APP)
INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description, created_by, updated_by)
VALUES
    ('BILLING_PAYMENT_FAILED', 'IN_APP', 'en', 'Payment failed', 'Your payment attempt failed: {{reason}}. You can retry from Billing.', 'Billing payment failure notice', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BILLING_DUNNING_DAY_1', 'IN_APP', 'en', 'Payment overdue', 'Your paid period has ended. Renew within the 7-day grace period to avoid a lock.', 'Overdue reminder day 1', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BILLING_DUNNING_DAY_3', 'IN_APP', 'en', 'Payment overdue - 3 days', 'Your subscription is 3 days overdue. Renew to keep access after the grace period.', 'Overdue reminder day 3', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BILLING_DUNNING_DAY_7', 'IN_APP', 'en', 'Subscription locked', 'Your grace period has ended. Renew from Billing to restore access.', 'Overdue reminder day 7', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SUBSCRIPTION_CANCELLED', 'IN_APP', 'en', 'Subscription cancelled', 'Your subscription will end on {{date}}. No automatic refund applies.', 'Cancellation confirmation', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('BILLING_PRICE_CHANGE_NOTICE', 'IN_APP', 'en', 'Plan price change notice', 'The price of {{plan}} changes on {{date}} from {{oldPrice}} to {{newPrice}}. Your current period keeps the agreed price.', 'Price change notice', '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT (template_code, channel, locale) WHERE is_deleted = FALSE DO NOTHING;


-- Audit action allowlist superset (all prior values stay allowed)
ALTER TABLE polar_audit.audit_events DROP CONSTRAINT ck_audit_events_action;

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
            'SUBSCRIPTION_PAYMENT_REMINDER_SENT',
            'BILLING_COMP_GRANTED',
            'BILLING_ORDER_EXPIRED',
            'BILLING_ORDER_CANCELLED',
            'BILLING_ORDER_IDEMPOTENT_REPLAY',
            'BILLING_EVENT_RECORDED',
            'BILLING_EVENT_RETRIED',
            'BILLING_EVENT_DEAD',
            'BILLING_EVENT_REPLAYED',
            'BILLING_ALERT_RAISED',
            'BILLING_ALERT_ACKNOWLEDGED',
            'BILLING_LEDGER_POSTED',
            'BILLING_REVENUE_RECOGNIZED',
            'BILLING_PERIOD_CLOSED',
            'BILLING_WRITE_OFF',
            'BILLING_SETTLEMENT_IMPORTED',
            'BILLING_BACKFILL_REPORT',
            'BILLING_PRICE_CHANGED',
            'BILLING_INVOICE_EMAILED',
            'BILLING_CREDIT_NOTE_WINDOW_REJECTED',
            'BILLING_DUNNING_SENT',
            'SUBSCRIPTION_CANCELLED',
            'SUBSCRIPTION_CANCELLATION_SCHEDULED',
            'BILLING_REFUND_SYNCED',
            'BILLING_WEBHOOK_MODE_REJECTED',
            'BILLING_WEBHOOK_TOO_LARGE',
            'BILLING_PLAN_CYCLE_CHANGE_SCHEDULED',
            'BILLING_JOB_RUN'
        )
    );
