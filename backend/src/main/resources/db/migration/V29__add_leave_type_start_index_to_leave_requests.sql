-- V29__add_leave_type_start_index_to_leave_requests.sql
-- DB-003: the HR leave list can filter by leave type within a date range
-- (searchTenant: tenant_id + leave_type_id + start_date <= :to). V22 covered
-- the status and employee filters but not leave_type_id, so that filter fell
-- back to a scan inside the tenant.
--
-- Additive only: no column, constraint or data change. The index is built in
-- the same transaction as the rest of this migration; on a large table build
-- it as a standalone CONCURRENTLY migration outside a Flyway transaction
-- instead (see docs/OPERATIONS.md, "Migration reversal"). Verified with
-- EXPLAIN (ANALYZE) against a seeded tenant; see docs/PHASE_10_F_REPORT.md.
CREATE INDEX ix_lev_leave_requests_tenant_type_start
    ON polar_lev.lev_leave_requests (tenant_id, leave_type_id, start_date DESC);
