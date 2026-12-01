-- Rollback C8 migration 94.
BEGIN;
DROP VIEW IF EXISTS app.v_fee_dues_detail;
DROP VIEW IF EXISTS app.v_fee_collection_detail;
DROP INDEX IF EXISTS app.ix_student_installment_due_report;
DROP INDEX IF EXISTS app.ix_payment_paid_report;
COMMIT;
