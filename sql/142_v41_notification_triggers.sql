-- 142: register the notification trigger codes the application writes.
-- app.notification.trigger_code has a foreign key to ref.notification_template, and that table held only 'WELCOME'.
-- Every in-app notification the application tried to write (approvals, invoices, support, MFA reset) was refused by
-- that key and swallowed as "best effort", so the bell stayed empty. Adding the codes fixes it for every tenant type.
-- Reference data only: no table changes, safe to run twice.
BEGIN;
INSERT INTO ref.notification_template (trigger_code, title_template, default_channels, priority_class, is_optional) VALUES
  ('APPROVAL_WAITING',   'Waiting for your approval',        ARRAY['IN_APP'], 'NORMAL',   false),
  ('APPROVAL_APPROVED',  'Your request was approved',        ARRAY['IN_APP'], 'NORMAL',   false),
  ('APPROVAL_REJECTED',  'Your request was rejected',        ARRAY['IN_APP'], 'NORMAL',   false),
  ('APPROVAL_BLOCKED',   'No approver for a request',        ARRAY['IN_APP'], 'NORMAL',   false),
  ('INVOICE_OVERDUE',    'Invoice overdue',                  ARRAY['IN_APP'], 'NORMAL',   false),
  ('SUPPORT_TICKET_RESOLVED', 'Support ticket resolved',     ARRAY['IN_APP'], 'NORMAL',   false),
  ('SUPPORT_TICKET_CLOSED',   'Support ticket closed',       ARRAY['IN_APP'], 'NORMAL',   false),
  ('MFA_RESET',          'Your two-step login was reset',    ARRAY['IN_APP'], 'SECURITY', false),
  ('FEE_DUE',            'Fee due soon',                     ARRAY['IN_APP'], 'NORMAL',   true),
  ('FEE_OVERDUE',        'Fee overdue',                      ARRAY['IN_APP'], 'NORMAL',   true),
  ('PAYMENT_RECEIVED',   'Payment received',                 ARRAY['IN_APP'], 'NORMAL',   false),
  ('NOTICE_PUBLISHED',   'New notice',                       ARRAY['IN_APP'], 'NORMAL',   false),
  ('RESULT_PUBLISHED',   'Results published',                ARRAY['IN_APP'], 'NORMAL',   false),
  ('GRIEVANCE_RECEIVED', 'New grievance received',           ARRAY['IN_APP'], 'SECURITY', false),
  ('GRIEVANCE_ESCALATED','A grievance was escalated',        ARRAY['IN_APP'], 'SECURITY', false),
  ('ACCOUNT_CREATED',    'Your account is ready',            ARRAY['IN_APP'], 'NORMAL',   false),
  ('ADMISSION_RECEIVED', 'New admission application',        ARRAY['IN_APP'], 'NORMAL',   false)
ON CONFLICT (trigger_code) DO NOTHING;
COMMIT;
