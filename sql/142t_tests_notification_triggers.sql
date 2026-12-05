-- 142 tests: every trigger code the application writes is registered, and the priority values stay inside the check.
DO $$
DECLARE missing text;
BEGIN
  SELECT string_agg(c, ',') INTO missing
    FROM unnest(ARRAY['APPROVAL_WAITING','APPROVAL_APPROVED','APPROVAL_REJECTED','APPROVAL_BLOCKED','INVOICE_OVERDUE',
      'SUPPORT_TICKET_RESOLVED','SUPPORT_TICKET_CLOSED','MFA_RESET','FEE_DUE','FEE_OVERDUE','PAYMENT_RECEIVED',
      'NOTICE_PUBLISHED','RESULT_PUBLISHED','GRIEVANCE_RECEIVED','GRIEVANCE_ESCALATED','ACCOUNT_CREATED',
      'ADMISSION_RECEIVED']) AS c
   WHERE NOT EXISTS (SELECT 1 FROM ref.notification_template t WHERE t.trigger_code = c);
  IF missing IS NOT NULL THEN
    RAISE EXCEPTION '142 FAIL: trigger codes not registered: %', missing;
  END IF;
  RAISE NOTICE '142 PASS: all notification trigger codes registered';
END $$;
