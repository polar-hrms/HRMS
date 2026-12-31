-- V77__notification_auth_template_seeds.sql
-- The auth email path already asks the resolver for these codes, but Phase 11
-- only seeded leave/attendance rows. Without a platform row there is nothing
-- for a tenant copy-on-write override to point at, so seed the canonical
-- defaults now. Existing platform rows are never overwritten.

INSERT INTO polar_sys.sys_notification_templates
    (template_code, channel, locale, subject_template, body_template, description,
     created_by, updated_by)
VALUES
    ('EMAIL_VERIFICATION', 'EMAIL', 'en',
     'Verify your Polar HRMS email',
     'Hello {{name}},

Verify your email address by opening this link:
{{link}}

This link expires in {{expiry}}.',
     'Sent after registration and when email verification is resent',
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000'),
    ('PASSWORD_RESET', 'EMAIL', 'en',
     'Reset your Polar HRMS password',
     'Hello {{name}},

Reset your password by opening this link:
{{link}}

This link expires in {{expiry}}. If you did not request this, ignore this email.',
     'Sent when a password reset is requested',
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000'),
    ('EMPLOYEE_ONBOARDING', 'EMAIL', 'en',
     'Welcome to Polar HRMS - set your password',
     'Hello {{name}},

Your employee account has been created. Set your password and verify your email by opening this link:
{{link}}

This link expires in {{expiry}}.',
     'Sent when an employee user account is provisioned',
     '00000000-0000-0000-0000-000000000000',
     '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;
