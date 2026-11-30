BEGIN;
DO $purpose$
DECLARE v_def text;
BEGIN
 SELECT pg_get_constraintdef(oid) INTO v_def FROM pg_constraint
  WHERE conrelid='app.file_object'::regclass AND conname='ck_file_object_purpose';
 IF v_def IS NOT NULL AND position('''PAYSLIP''' IN v_def)>0 THEN
   ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
   EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose '
     || replace(v_def,'ARRAY[''PAYSLIP''::text, ','ARRAY[');
 END IF;
END $purpose$;
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM app.payroll_payslip) OR EXISTS(SELECT 1 FROM app.payroll_salary_view_audit) THEN RAISE EXCEPTION 'Rollback refused: payslip or salary-access audit history exists.'; END IF;
 IF EXISTS(SELECT 1 FROM app.file_object WHERE purpose='PAYSLIP') THEN RAISE EXCEPTION 'Rollback refused: generated payslip files exist.'; END IF;
 IF EXISTS(SELECT 1 FROM app.payroll_unlock_request) THEN RAISE EXCEPTION 'Rollback refused: unlock request history exists.'; END IF;
 IF EXISTS(SELECT 1 FROM app.payroll_run_decision) THEN RAISE EXCEPTION 'Rollback refused: payroll approval decision history exists.'; END IF;
END $$;
DROP TRIGGER trg_payroll_adjustment_lock_guard ON app.payroll_adjustment;
DROP TRIGGER trg_payroll_line_lock_guard ON app.payroll_line;
DROP FUNCTION app.fn_payroll_line_lock_guard();
DROP TRIGGER trg_payroll_unlock_request_guard ON app.payroll_unlock_request;
DROP FUNCTION app.fn_payroll_unlock_request_guard();
DROP TRIGGER trg_payroll_state_guard ON app.payroll_run;
DROP FUNCTION app.fn_payroll_state_guard();
DROP TRIGGER trg_payroll_salary_view_audit_immutable ON app.payroll_salary_view_audit;
DROP FUNCTION app.fn_payroll_sensitive_audit_immutable();
DROP TABLE app.payroll_run_decision;
DROP FUNCTION app.fn_payroll_run_decision_immutable();
DROP TABLE app.payroll_salary_view_audit;
DROP TABLE app.payroll_payslip;
DROP TABLE app.payroll_unlock_request;
ALTER TABLE app.payroll_unlock_request DROP CONSTRAINT fk_payroll_unlock_approval;
ALTER TABLE app.payroll_unlock_request DROP CONSTRAINT uq_payroll_unlock_approval;
ALTER TABLE app.payroll_unlock_request DROP COLUMN approval_request_id;
ALTER TABLE app.payroll_line DROP COLUMN is_run_creator_payee;
ALTER TABLE app.payroll_run DROP CONSTRAINT fk_payroll_run_approval;
ALTER TABLE app.payroll_run DROP CONSTRAINT uq_payroll_run_approval;
ALTER TABLE app.payroll_run DROP COLUMN approval_request_id;
ALTER TABLE app.payroll_run DROP CONSTRAINT fk_payroll_run_approval_request;
ALTER TABLE app.payroll_run DROP COLUMN approval_request_id;
ALTER TABLE app.payroll_run DROP COLUMN finalised_by, DROP COLUMN payment_date, DROP COLUMN payment_reference;
COMMIT;
