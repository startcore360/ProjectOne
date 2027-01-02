-- 148 tests: students are recorded by the student record; a sign-in account is optional for them.
\set ON_ERROR_STOP on
DO $$
DECLARE v text; ok boolean;
BEGIN
  -- 148-01 the new student columns exist and the old account columns are optional
  IF (SELECT count(*) FROM information_schema.columns WHERE table_schema='app' AND
       (table_name,column_name) IN (('book_circulation','borrower_student_profile_id'),('library_reservation','borrower_student_profile_id'),
                                    ('transport_allocation','passenger_student_profile_id'),('message_dispatch','recipient_student_profile_id'))) <> 4 THEN
    RAISE EXCEPTION '148-01 FAIL student-record columns missing';
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND is_nullable='NO' AND
       (table_name,column_name) IN (('book_circulation','borrower_user_id'),('library_reservation','borrower_user_id'),('transport_allocation','passenger_user_id'))) THEN
    RAISE EXCEPTION '148-02 FAIL sign-in account columns must be optional';
  END IF;
  -- 148-03 a row with neither a student record nor an account is refused
  ok := false;
  BEGIN
    INSERT INTO app.book_circulation(id,tenant_id,institution_id,book_id,borrower_role,due_date)
    VALUES (gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),'STUDENT',current_date+7);
  EXCEPTION WHEN check_violation THEN ok := true;
  END;
  IF NOT ok THEN RAISE EXCEPTION '148-03 FAIL circulation without any borrower must be refused'; END IF;
  ok := false;
  BEGIN
    INSERT INTO app.transport_allocation(id,tenant_id,institution_id,route_id,stop_id,status)
    VALUES (gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),'INACTIVE');
  EXCEPTION WHEN check_violation THEN ok := true;
  END;
  IF NOT ok THEN RAISE EXCEPTION '148-04 FAIL allocation without any passenger must be refused'; END IF;
  -- 148-05 one active seat per student
  IF to_regclass('app.uq_transport_active_student_passenger') IS NULL THEN
    RAISE EXCEPTION '148-05 FAIL one-active-seat-per-student index missing';
  END IF;
  -- 148-06 No-Dues views read by student record
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='v_student_library_dues_flag' AND column_name='student_profile_id') THEN
    RAISE EXCEPTION '148-06 FAIL library dues view must expose student_profile_id';
  END IF;
  v := pg_get_viewdef('app.v_student_library_dues_flag'::regclass,true);
  IF position('STUDENT' IN v)=0 OR position('STAFF' IN v)=0 THEN
    RAISE EXCEPTION '148-07 FAIL library dues view must keep member-specific fine rules (106)';
  END IF;
  v := pg_get_viewdef('app.v_student_transport_unlinked_dues'::regclass,true);
  IF position('passenger_student_profile_id' IN v)=0 THEN
    RAISE EXCEPTION '148-08 FAIL transport unlinked dues must join by the student record';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='v_transport_route_manifest' AND column_name='passenger_student_profile_id')
     OR NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='v_library_overdue' AND column_name='borrower_student_profile_id') THEN
    RAISE EXCEPTION '148-09 FAIL manifest / overdue views must show the student record';
  END IF;
  RAISE NOTICE 'SUMMARY | 148 | 9 checks passed';
END $$;
