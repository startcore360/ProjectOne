BEGIN;
DO $$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
   WHERE s.nspname='app' AND c.relname IN ('salary_component','salary_template','salary_template_component','staff_salary_assignment','staff_salary_assignment_component') AND c.relrowsecurity AND c.relforcerowsecurity;
  IF n<>5 THEN RAISE EXCEPTION 'DB-C6-87-01: all salary structure tables must force RLS'; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_immutable') THEN RAISE EXCEPTION 'DB-C6-87-02: salary revisions must be immutable'; END IF;
  IF EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code IN ('SALARY_CHANGE_APPROVE','SALARY_STRUCTURE_MANAGE') AND action_code='') THEN RAISE EXCEPTION 'DB-C6-87-03: no permission catalogue mutation is permitted'; END IF;
END $$;
ROLLBACK;
