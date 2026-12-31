-- V141__billing_test_mode.sql
-- Razorpay test-mode marking: orders, invoices, credit notes and subscriptions
-- carry test_mode. Test documents use their own TEST serial sequence and stay
-- out of real invoice serials, MRR and the GST register. Forward-only: every
-- existing CHECK value remains allowed.

ALTER TABLE polar_billing.billing_orders
    ADD COLUMN test_mode BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE polar_billing.billing_invoices
    ADD COLUMN test_mode BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE polar_billing.billing_credit_notes
    ADD COLUMN test_mode BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE polar_tenant.tenant_subscriptions
    ADD COLUMN test_mode BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE polar_sys.billing_document_sequences
    DROP CONSTRAINT ck_billing_document_sequences_type;

ALTER TABLE polar_sys.billing_document_sequences
    ADD CONSTRAINT ck_billing_document_sequences_type CHECK (
        doc_type IN ('INVOICE', 'CREDIT_NOTE', 'TEST_INVOICE', 'TEST_CREDIT_NOTE')
    );

ALTER TABLE polar_billing.billing_invoices
    DROP CONSTRAINT ck_billing_invoices_title;

ALTER TABLE polar_billing.billing_invoices
    ADD CONSTRAINT ck_billing_invoices_title CHECK (
        document_title IN (
            'Tax Invoice', 'Invoice', 'Bill of Supply',
            'TEST Tax Invoice', 'TEST Invoice'
        )
    );
