BEGIN;
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM app.payroll_payslip) OR EXISTS(SELECT 1 FROM app.payroll_salary_view_audit) THEN RAISE EXCEPTION 'Rollback refused: payslip or salary-access audit history exists.'; END IF;
 IF EXISTS(SELECT 1 FROM app.payroll_unlock_request) THEN RAISE EXCEPTION 'Rollback refused: unlock request history exists.'; END IF;
END $$;
DROP TRIGGER trg_payroll_state_guard ON app.payroll_run;
DROP FUNCTION app.fn_payroll_state_guard();
DROP TRIGGER trg_payroll_salary_view_audit_immutable ON app.payroll_salary_view_audit;
DROP FUNCTION app.fn_payroll_sensitive_audit_immutable();
DROP TABLE app.payroll_salary_view_audit;
DROP TABLE app.payroll_payslip;
DROP TABLE app.payroll_unlock_request;
ALTER TABLE app.payroll_line DROP COLUMN is_run_creator_payee;
ALTER TABLE app.payroll_adjustment DROP CONSTRAINT fk_payroll_adjustment_line_institution;
ALTER TABLE app.payroll_adjustment DROP CONSTRAINT fk_payroll_adjustment_institution;
ALTER TABLE app.payroll_adjustment DROP COLUMN institution_id;
ALTER TABLE app.payroll_run DROP COLUMN finalised_by, DROP COLUMN payment_date, DROP COLUMN payment_reference;
COMMIT;
