BEGIN;
DO $$
BEGIN
    IF (SELECT count(*) FROM ref.approval_process
         WHERE process_code IN ('SALARY_CHANGE_SCHOOL','SALARY_CHANGE_COLLEGE','PAYROLL_RUN_SCHOOL',
               'PAYROLL_RUN_COLLEGE','PAYROLL_UNLOCK_SCHOOL','PAYROLL_UNLOCK_COLLEGE','STAFF_BANK_CHANGE')
           AND NOT allows_bulk AND NOT allows_delegation) <> 7 THEN
        RAISE EXCEPTION 'PAYROLL_PROCESS-01: all seven payroll approval processes must exist without bulk or delegation';
    END IF;
    IF EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code = 'PAYROLL_APPROVE_TOTALS')
       AND (SELECT count(*) FROM ref.approval_chain_step
             WHERE process_code IN ('SALARY_CHANGE_SCHOOL','SALARY_CHANGE_COLLEGE','PAYROLL_RUN_SCHOOL',
                   'PAYROLL_RUN_COLLEGE','PAYROLL_UNLOCK_SCHOOL','PAYROLL_UNLOCK_COLLEGE','STAFF_BANK_CHANGE')
               AND action_code = 'PAYROLL_APPROVE_TOTALS') <> 7 THEN
        RAISE EXCEPTION 'PAYROLL_PROCESS-02: each payroll process needs its approval step';
    END IF;
END $$;
ROLLBACK;
