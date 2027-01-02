-- Reviewer SQL checks for 81_v41_student_onboarding.sql. Intentionally not executed here.
DO $$
DECLARE v_missing text[];
BEGIN
  SELECT array_agg(c.column_name) INTO v_missing
  FROM (VALUES
    ('blood_group'),('allergies'),('medical_note'),('category'),('quota'),
    ('previous_institution'),('emergency_contact_name'),('emergency_contact_mobile'),
    ('emergency_contact_relationship')
  ) AS c(column_name)
  WHERE NOT EXISTS (
    SELECT 1 FROM information_schema.columns x
     WHERE x.table_schema='app' AND x.table_name='student_profile'
       AND x.column_name=c.column_name
  );
  IF v_missing IS NOT NULL THEN
    RAISE EXCEPTION 'C3-81 missing student_profile columns: %', array_to_string(v_missing, ', ');
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_class t JOIN pg_namespace n ON n.oid=t.relnamespace
     WHERE n.nspname='app' AND t.relname='student_profile'
       AND t.relrowsecurity AND t.relforcerowsecurity
  ) THEN
    RAISE EXCEPTION 'C3-81 student_profile must retain ENABLE and FORCE ROW LEVEL SECURITY';
  END IF;
END $$;
