DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
       WHERE table_schema = 'app' AND table_name = 'weekly_off_rule' AND column_name = 'day_type' AND column_default LIKE '%OFF%') THEN
    RAISE EXCEPTION '140: weekly_off_rule.day_type must exist and default to OFF';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_weekly_off_rule_day_type') THEN
    RAISE EXCEPTION '140: day_type must only allow OFF or HALF_DAY';
  END IF;
END $$;
