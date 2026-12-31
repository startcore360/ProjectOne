-- 177: the off days kept on a staff leave request and on a payroll line. Leaves no rows.
BEGIN;
-- Fixture rows are written with triggers and FK checks off (this transaction only); the checks run normally.
SET LOCAL session_replication_role = replica;
DO $$
DECLARE t uuid := gen_random_uuid(); i uuid := gen_random_uuid(); a uuid := gen_random_uuid(); sp uuid := gen_random_uuid();
        lr uuid := gen_random_uuid(); st uuid := gen_random_uuid(); bad date[]; n integer := 0;
BEGIN
  -- Friday 8 to Monday 11 January 2027, all four days counted.
  INSERT INTO app.leave_request (tenant_id, leave_request_id, institution_id, requested_by_user_id, for_staff_profile_id, leave_type_id, unit, start_date, end_date,
                                 reason, days_counted, loss_of_pay_days, process_code, approval_request_id, status, submitted_at, created_by, updated_by)
  VALUES (t, lr, i, a, sp, gen_random_uuid(), 'FULL_DAY', '2027-01-08', '2027-01-11', 'Family work', 4, 4, 'NON_TEACHING_LEAVE_COLLEGE', gen_random_uuid(), 'APPROVED', now(), a, a);
  IF (SELECT off_days_between FROM app.leave_request WHERE tenant_id = t AND leave_request_id = lr) <> '{}'::date[] THEN
    RAISE EXCEPTION '177t-01: a request has no off days unless the rule counted them';
  END IF;
  UPDATE app.leave_request SET off_days_between = '{2027-01-09,2027-01-10}' WHERE tenant_id = t AND leave_request_id = lr;
  FOREACH bad SLICE 1 IN ARRAY ARRAY[['2027-01-08'::date], ['2027-01-11'::date], ['2027-01-12'::date], [NULL::date]] LOOP
    n := n + 1;
    BEGIN
      UPDATE app.leave_request SET off_days_between = bad WHERE tenant_id = t AND leave_request_id = lr;
      RAISE EXCEPTION '177t-02.%: an off day must lie inside the request', n;
    EXCEPTION WHEN check_violation THEN NULL;
    END;
  END LOOP;
  BEGIN
    UPDATE app.leave_request SET days_counted = 1, loss_of_pay_days = 1 WHERE tenant_id = t AND leave_request_id = lr;
    RAISE EXCEPTION '177t-03: more off days than counted days must be refused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  INSERT INTO app.leave_request (tenant_id, leave_request_id, institution_id, requested_by_user_id, for_enrollment_id, leave_type_id, unit, start_date, end_date,
                                 reason, days_counted, process_code, approval_request_id, status, submitted_at, created_by, updated_by)
  VALUES (t, st, i, a, gen_random_uuid(), gen_random_uuid(), 'FULL_DAY', '2027-01-08', '2027-01-11', 'Fever', 4, 'STUDENT_LEAVE_SCHOOL', gen_random_uuid(), 'APPROVED', now(), a, a);
  BEGIN
    UPDATE app.leave_request SET off_days_between = '{2027-01-09}' WHERE tenant_id = t AND leave_request_id = st;
    RAISE EXCEPTION '177t-04: student leave has no such off days';
  EXCEPTION WHEN check_violation THEN NULL;
  END;

  IF to_regclass('app.payroll_line') IS NOT NULL THEN
    INSERT INTO app.payroll_line (tenant_id, payroll_line_id, payroll_run_id, institution_id, staff_profile_id, loss_of_pay_days, working_days,
                                  basic_amount, earnings, deductions, loss_of_pay_amount, gross_amount, net_amount, calculation_note)
    VALUES (t, lr, gen_random_uuid(), i, sp, 4, 22, 22000, 0, 0, 4000, 22000, 18000, 'Test');
    IF (SELECT unpaid_off_days FROM app.payroll_line WHERE tenant_id = t AND payroll_line_id = lr) <> 0 THEN
      RAISE EXCEPTION '177t-05: a payroll line has no unpaid off days by default';
    END IF;
    UPDATE app.payroll_line SET unpaid_off_days = 2 WHERE tenant_id = t AND payroll_line_id = lr;
    BEGIN
      UPDATE app.payroll_line SET unpaid_off_days = 5 WHERE tenant_id = t AND payroll_line_id = lr;
      RAISE EXCEPTION '177t-06: unpaid off days are a part of the loss of pay days';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
  END IF;
END $$;
ROLLBACK;
