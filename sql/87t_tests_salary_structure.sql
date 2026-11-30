BEGIN;
DO $$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
   WHERE s.nspname='app' AND c.relname IN ('salary_component','salary_template','salary_template_component','staff_salary_assignment','staff_salary_assignment_component','staff_salary_assignment_decision') AND c.relrowsecurity AND c.relforcerowsecurity;
  IF n<>6 THEN RAISE EXCEPTION 'DB-C6-87-01: all salary structure and decision tables must force RLS'; END IF;
  IF has_table_privilege('edu_report','app.salary_component','SELECT') OR has_table_privilege('edu_report','app.staff_salary_assignment','SELECT') THEN RAISE EXCEPTION 'DB-C6-87-07: reporting role must never read salary data'; END IF;
  IF (SELECT count(*) FROM pg_policies WHERE schemaname='app' AND tablename IN
      ('salary_component','salary_template','salary_template_component','staff_salary_assignment',
       'staff_salary_assignment_component','staff_salary_assignment_decision')
      AND policyname IN ('p_tenant','p_institution')) <> 12 THEN
    RAISE EXCEPTION 'DB-C6-87-06: every salary table needs tenant and institution policies';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_immutable') OR NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_component_immutable') THEN RAISE EXCEPTION 'DB-C6-87-02: salary revisions and their component snapshots must be immutable'; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_decision_immutable') THEN RAISE EXCEPTION 'DB-C6-87-05: salary approval decisions must be append-only'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE conrelid='app.salary_template_component'::regclass AND contype='f' AND pg_get_constraintdef(oid) LIKE '%institution_id%') < 2 THEN RAISE EXCEPTION 'DB-C6-87-03: template components must remain in their institution'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE conrelid='app.staff_salary_assignment_component'::regclass AND contype='f' AND pg_get_constraintdef(oid) LIKE '%institution_id%') < 2 THEN RAISE EXCEPTION 'DB-C6-87-04: assigned components must remain in their institution'; END IF;
END $$;
ROLLBACK;
