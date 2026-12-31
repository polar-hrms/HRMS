-- PADM-006: create-only subscription assignment records a PLAN_ASSIGNED
-- history row. Forward-only rebuild: keep every existing allowed value.
ALTER TABLE polar_tenant.tenant_subscription_history
    DROP CONSTRAINT ck_tenant_subscription_history_type;

ALTER TABLE polar_tenant.tenant_subscription_history
    ADD CONSTRAINT ck_tenant_subscription_history_type CHECK (
        change_type IN ('PLAN_CHANGE', 'ASSIGNMENT', 'PLAN_ASSIGNED')
    );
