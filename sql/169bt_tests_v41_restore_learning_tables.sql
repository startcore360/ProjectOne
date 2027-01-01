-- 169b: the three learning tables are complete, and applying the file again changes nothing. Leaves no rows.
CREATE TEMP VIEW v169b AS
  SELECT 'column ' || table_name || '.' || column_name || ' ' || data_type || ' ' || is_nullable || ' ' || coalesce(column_default, '') AS item
    FROM information_schema.columns WHERE table_schema = 'app' AND table_name IN ('homework_status', 'assignment_feedback', 'assignment_submission_file')
  UNION ALL SELECT 'constraint ' || conrelid::regclass || ' ' || conname || ' ' || pg_get_constraintdef(oid)
    FROM pg_constraint WHERE conrelid IN ('app.homework_status'::regclass, 'app.assignment_feedback'::regclass, 'app.assignment_submission_file'::regclass)
  UNION ALL SELECT 'index ' || indexdef FROM pg_indexes WHERE schemaname = 'app' AND tablename IN ('homework_status', 'assignment_feedback', 'assignment_submission_file')
  UNION ALL SELECT 'policy ' || tablename || ' ' || policyname || ' ' || permissive || ' ' || qual || ' ' || with_check
    FROM pg_policies WHERE schemaname = 'app' AND tablename IN ('homework_status', 'assignment_feedback', 'assignment_submission_file')
  UNION ALL SELECT 'trigger ' || pg_get_triggerdef(oid) FROM pg_trigger
    WHERE NOT tgisinternal AND tgrelid IN ('app.homework_status'::regclass, 'app.assignment_feedback'::regclass, 'app.assignment_submission_file'::regclass)
  UNION ALL SELECT 'grant ' || table_name || ' ' || grantee || ' ' || privilege_type FROM information_schema.role_table_grants
    WHERE table_schema = 'app' AND table_name IN ('homework_status', 'assignment_feedback', 'assignment_submission_file');

DO $t$
DECLARE r text; p text; n text;
BEGIN
  FOREACH r IN ARRAY ARRAY['homework_status', 'assignment_feedback', 'assignment_submission_file'] LOOP
    IF to_regclass('app.' || r) IS NULL THEN RAISE EXCEPTION '169bt-01: app.% is missing', r; END IF;
    IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid = to_regclass('app.' || r)) THEN
      RAISE EXCEPTION '169bt-02: app.% must have forced row level security', r;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname = 'app' AND tablename = r AND policyname = 'p_tenant' AND permissive = 'PERMISSIVE'
                      AND qual LIKE '%app.tenant_id%' AND with_check LIKE '%app.tenant_id%')
       OR NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname = 'app' AND tablename = r AND policyname = 'p_institution' AND permissive = 'RESTRICTIVE'
                      AND qual LIKE '%app.institution_ids%' AND with_check LIKE '%app.institution_ids%') THEN
      RAISE EXCEPTION '169bt-03: app.% must have the tenant and the institution policy', r;
    END IF;
    FOREACH p IN ARRAY ARRAY['SELECT', 'INSERT', 'UPDATE', 'DELETE'] LOOP
      IF NOT has_table_privilege('edu_app', 'app.' || r, p) THEN RAISE EXCEPTION '169bt-04: edu_app needs % on app.%', p, r; END IF;
      IF has_table_privilege('edu_report', 'app.' || r, p) <> (p = 'SELECT') THEN RAISE EXCEPTION '169bt-05: edu_report may only read app.%', r; END IF;
    END LOOP;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid = to_regclass('app.' || r) AND tgname = 'trg_touch' AND tgenabled = 'O') THEN
      RAISE EXCEPTION '169bt-06: app.% must have trg_touch', r;
    END IF;
  END LOOP;
  FOREACH n IN ARRAY ARRAY['fk_assignment_submission_file_tenant_id', 'fk_assignment_submission_file_institution_id', 'fk_assignment_submission_file_file_id',
      'fk_assignment_feedback_tenant_id', 'fk_assignment_feedback_institution_id', 'fk_assignment_feedback_evaluated_by',
      'fk_homework_status_tenant_id', 'fk_homework_status_institution_id', 'fk_homework_status_enrollment_id', 'fk_homework_status_marked_by'] LOOP
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = n AND contype = 'f' AND convalidated) THEN RAISE EXCEPTION '169bt-07: foreign key % is missing', n; END IF;
  END LOOP;
  FOREACH n IN ARRAY ARRAY['ux_homework_status_1', 'ux_assignment_feedback_1', 'ux_assignment_submission_file_1'] LOOP
    IF NOT EXISTS (SELECT 1 FROM pg_index WHERE indexrelid = to_regclass('app.' || n) AND indisunique) THEN RAISE EXCEPTION '169bt-08: unique index % is missing', n; END IF;
  END LOOP;
END;
$t$;

-- Apply the file twice more: the definition of the three tables stays exactly the same.
CREATE TEMP TABLE t169b_before AS SELECT item FROM v169b;
\ir 169b_v41_restore_learning_tables.sql
\ir 169b_v41_restore_learning_tables.sql
DO $t$
DECLARE v_diff text;
BEGIN
  SELECT string_agg(item, '; ') INTO v_diff FROM (
    (SELECT item FROM v169b EXCEPT ALL SELECT item FROM t169b_before) UNION ALL (SELECT item FROM t169b_before EXCEPT ALL SELECT item FROM v169b)) d;
  IF v_diff IS NOT NULL THEN RAISE EXCEPTION '169bt-09: applying 169b again changed something: %', v_diff; END IF;
END;
$t$;
DROP TABLE t169b_before;
DROP VIEW v169b;
