-- EDU 360 V4.1: ensure the platform role-template picker and its foreign keys can resolve
-- TENANT_DELETION_REQUEST. The action is grantable by Product Owner; the confirm step remains reserved.
-- Use an action-code conflict target so an action_no collision fails visibly instead of silently
-- leaving the permission absent from the catalogue.
INSERT INTO ref.action_catalog
  (action_code, action_no, module_name, phase, description, is_approval_action, sensitive_class, changed_in)
VALUES
  ('TENANT_DELETION_REQUEST', 196, 'Governance and data protection', 1,
   'Request tenant deletion', false, 'Personal + financial – Delete (request)', NULL)
ON CONFLICT (action_code) DO UPDATE SET
  action_no = EXCLUDED.action_no,
  module_name = EXCLUDED.module_name,
  phase = EXCLUDED.phase,
  description = EXCLUDED.description,
  is_approval_action = EXCLUDED.is_approval_action,
  sensitive_class = EXCLUDED.sensitive_class,
  changed_in = EXCLUDED.changed_in;
