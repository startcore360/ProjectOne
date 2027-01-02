BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.staff_salary_assignment_decision) THEN
    RAISE EXCEPTION 'Rollback refused: salary approval decisions are historical records.';
  END IF;
  IF EXISTS (SELECT 1 FROM app.staff_salary_assignment) THEN
    RAISE EXCEPTION 'Rollback refused: approved or historical salary revisions exist; preserve payroll history.';
  END IF;
  IF EXISTS (SELECT 1 FROM app.salary_template) THEN
    RAISE EXCEPTION 'Rollback refused: salary templates exist; export and reconcile them before rollback.';
  END IF;
END $$;
DROP TABLE app.staff_salary_assignment_decision;
DROP FUNCTION app.fn_salary_decision_immutable();
DROP TABLE app.staff_salary_assignment_component;
DROP TABLE app.staff_salary_assignment;
DROP TABLE app.salary_template_component;
DROP TABLE app.salary_template;
DROP TABLE app.salary_component;
DROP FUNCTION app.fn_salary_assignment_immutable();
COMMIT;
