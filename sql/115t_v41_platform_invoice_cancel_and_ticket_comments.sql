DO $$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='platform.invoice'::regclass AND conname='ck_invoice_status'
   AND pg_get_constraintdef(oid) LIKE '%CANCELLED%') THEN RAISE EXCEPTION 'T115_INVOICE_CANCELLED_STATUS_MISSING'; END IF;
 IF to_regclass('platform.support_ticket_comment') IS NULL THEN RAISE EXCEPTION 'T115_TICKET_COMMENT_TABLE_MISSING'; END IF;
 IF NOT has_table_privilege('edu_platform','platform.support_ticket_comment','INSERT') THEN RAISE EXCEPTION 'T115_EDU_PLATFORM_CANNOT_INSERT'; END IF;
 IF has_table_privilege('edu_app','platform.support_ticket_comment','INSERT') THEN RAISE EXCEPTION 'T115_EDU_APP_MUST_BE_READ_ONLY'; END IF;
 RAISE NOTICE 'T115 platform invoice cancel and ticket comments: PASS';
END $$;
