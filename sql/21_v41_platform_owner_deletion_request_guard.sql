-- A tenant deletion request is a Product Owner-only action. Product Owner is deliberately
-- not a customisable base role, so the request action must never be copied into a custom role
-- or role template. Keep the database aligned with PlatformActionPolicy.

ALTER TABLE platform.platform_role_action
  DROP CONSTRAINT IF EXISTS ck_platform_role_action_reserved;

ALTER TABLE platform.platform_role_action
  ADD CONSTRAINT ck_platform_role_action_reserved
  CHECK (action_code NOT IN (
    'TENANT_EXPORT_APPROVE',
    'TENANT_DELETION_APPROVE',
    'RETENTION_CHANGE_APPROVE',
    'APPROVAL_DELEGATE',
    'PLATFORM_USER_MANAGE',
    'TENANT_DELETION_CONFIRM',
    'TENANT_DELETION_REQUEST'
  ));

ALTER TABLE platform.platform_role_template_action
  ADD CONSTRAINT ck_platform_role_template_action_reserved
  CHECK (action_code NOT IN ('TENANT_DELETION_CONFIRM', 'TENANT_DELETION_REQUEST'));
