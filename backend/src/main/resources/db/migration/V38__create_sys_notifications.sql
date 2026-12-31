-- V38__create_sys_notifications.sql
-- Phase 11 platform notification templates and channel configuration.
-- PLATFORM-owned; NO row-level security.
--
-- Body/subject templates use Handlebars placeholders. Provider credentials are
-- NEVER stored here; sys_notification_channels only holds non-secret provider
-- configuration and the name of the environment variable that holds the key.

CREATE TABLE polar_sys.sys_notification_templates (
    template_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
    template_code   VARCHAR(80)  NOT NULL,
    channel         VARCHAR(20)  NOT NULL,
    locale          VARCHAR(10)  NOT NULL DEFAULT 'en',
    subject_template VARCHAR(255),
    body_template   TEXT         NOT NULL,
    description     VARCHAR(255),
    status          SMALLINT     NOT NULL DEFAULT 1,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    is_deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      UUID         NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by      UUID,
    deleted_at      TIMESTAMPTZ,
    row_version     BIGINT       NOT NULL DEFAULT 1,
    remarks         TEXT,
    CONSTRAINT pk_sys_notification_templates PRIMARY KEY (template_id),
    CONSTRAINT ck_sys_notification_templates_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_notification_templates_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_notification_templates_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_notification_templates_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_notification_templates_channel CHECK (
        channel IN ('EMAIL', 'SMS', 'PUSH', 'IN_APP')
    ),
    CONSTRAINT ck_sys_notification_templates_code_format CHECK (template_code ~ '^[A-Z0-9_]+$')
);

CREATE UNIQUE INDEX uq_sys_notification_templates_code_channel_locale
    ON polar_sys.sys_notification_templates (template_code, channel, locale)
    WHERE is_deleted = FALSE;

CREATE TABLE polar_sys.sys_notification_channels (
    channel_config_id UUID        NOT NULL DEFAULT gen_random_uuid(),
    channel           VARCHAR(20) NOT NULL,
    provider          VARCHAR(60) NOT NULL,
    config            JSONB       NOT NULL DEFAULT '{}'::JSONB,
    credential_env_var VARCHAR(120),
    is_enabled        BOOLEAN     NOT NULL DEFAULT FALSE,
    status            SMALLINT    NOT NULL DEFAULT 1,
    is_active         BOOLEAN     NOT NULL DEFAULT TRUE,
    is_deleted        BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by        UUID        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        UUID        NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_by        UUID,
    deleted_at        TIMESTAMPTZ,
    row_version       BIGINT      NOT NULL DEFAULT 1,
    remarks           TEXT,
    CONSTRAINT pk_sys_notification_channels PRIMARY KEY (channel_config_id),
    CONSTRAINT ck_sys_notification_channels_status CHECK (status IN (0, 1, 2)),
    CONSTRAINT ck_sys_notification_channels_active CHECK (is_active = (status = 1 AND is_deleted = FALSE)),
    CONSTRAINT ck_sys_notification_channels_deleted CHECK (
        (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
        OR
        (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
    ),
    CONSTRAINT ck_sys_notification_channels_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_sys_notification_channels_code CHECK (
        channel IN ('EMAIL', 'SMS', 'PUSH', 'IN_APP')
    )
);

CREATE UNIQUE INDEX uq_sys_notification_channels_channel
    ON polar_sys.sys_notification_channels (channel)
    WHERE is_deleted = FALSE;

-- ---------------------------------------------------------------------------
-- Seeds
-- ---------------------------------------------------------------------------
INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description, created_by, updated_by)
VALUES
    ('LEAVE_APPROVED', 'EMAIL', 'en', 'Your leave request was approved',
     'Hello {{employeeName}}, your leave from {{startDate}} to {{endDate}} was approved by {{approverName}}.',
     'Sent when a leave request is approved',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_REJECTED', 'EMAIL', 'en', 'Your leave request was rejected',
     'Hello {{employeeName}}, your leave from {{startDate}} to {{endDate}} was rejected. Reason: {{reason}}.',
     'Sent when a leave request is rejected',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_APPROVAL_PENDING', 'EMAIL', 'en', 'A leave request needs your approval',
     'Hello {{approverName}}, {{employeeName}} requested leave from {{startDate}} to {{endDate}}.',
     'Sent to the approver when a leave request is submitted',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('ATTENDANCE_REGULARIZATION_PENDING', 'EMAIL', 'en', 'An attendance correction needs review',
     'Hello {{approverName}}, {{employeeName}} requested an attendance correction for {{attendanceDate}}.',
     'Sent when an attendance regularization request is raised',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('LEAVE_APPROVED', 'IN_APP', 'en', 'Leave approved',
     'Your leave request for {{startDate}} was approved.',
     'In-app counterpart of LEAVE_APPROVED',
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO polar_sys.sys_notification_channels
    (channel, provider, config, credential_env_var, is_enabled, created_by, updated_by)
VALUES
    ('EMAIL', 'smtp', '{"fromAddress": "no-reply@polar.com"}'::JSONB, 'MAIL_PASSWORD', FALSE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('IN_APP', 'internal', '{}'::JSONB, NULL, TRUE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('SMS', 'twilio', '{"fromNumber": null}'::JSONB, 'TWILIO_AUTH_TOKEN', FALSE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000'),
    ('PUSH', 'firebase', '{}'::JSONB, 'FIREBASE_SERVICE_ACCOUNT', FALSE,
     '00000000-0000-0000-0000-000000000000', '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;
