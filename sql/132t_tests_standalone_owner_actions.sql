DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_standalone_owner_actions') THEN
    RAISE EXCEPTION '132: owner grant trigger is missing';
  END IF;
  IF pg_get_functiondef('app.fn_validate_merit_approval()'::regprocedure) NOT LIKE '%SCHOOL_ADMIN%' THEN
    RAISE EXCEPTION '132: merit guard must accept the standalone owner';
  END IF;
END $$;
