-- V28__hash_login_attempt_identifiers.sql
-- SEC-001: auth_login_attempts must not hold readable tenant-user emails.
--
-- The table is a transient, pre-authentication audit record used only for the
-- five-failures/15-minute lockout window (D-61). Its rows are therefore
-- discarded here rather than migrated: they are at most 30 minutes old and
-- carry no business meaning beyond the lockout calculation that is already
-- complete. The application writes a deterministic keyed hash instead
-- (HMAC-SHA-256 of the normalised email, keyed from JWT_SECRET), so the
-- lockout query keeps working across restarts while the raw address is never
-- stored.
--
-- Expand/contract note: this is the "contract" half of a PII removal. The
-- legacy column is dropped in the same migration as the code that stops
-- writing it because the retained data has no value and keeping it would
-- preserve exactly the exposure this finding closes. No other object reads
-- auth_login_attempts.
--
-- Retention: AuthLoginAttemptService deletes rows older than 90 days on write
-- (at most once per hour). See docs/SECURITY.md.

DELETE FROM polar_auth.auth_login_attempts;

ALTER TABLE polar_auth.auth_login_attempts
    ADD COLUMN email_hash VARCHAR(64);

ALTER TABLE polar_auth.auth_login_attempts
    ALTER COLUMN email_hash SET NOT NULL;

DROP INDEX polar_auth.ix_auth_login_attempts_email_time;

ALTER TABLE polar_auth.auth_login_attempts
    DROP COLUMN email;

CREATE INDEX ix_auth_login_attempts_hash_time
    ON polar_auth.auth_login_attempts (email_hash, attempted_at DESC);

COMMENT ON COLUMN polar_auth.auth_login_attempts.email_hash IS
    'HMAC-SHA-256 (hex) of the normalised email. The key is derived from JWT_SECRET; no raw address is stored.';
COMMENT ON TABLE polar_auth.auth_login_attempts IS
    'Pre-authentication lockout records. Not tenant-scoped and not RLS-protected; rows older than 90 days are purged.';
