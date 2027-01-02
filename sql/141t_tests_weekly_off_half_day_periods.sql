DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
       WHERE table_schema = 'app' AND table_name = 'weekly_off_rule' AND column_name = 'half_day_periods') THEN
    RAISE EXCEPTION '141: weekly_off_rule.half_day_periods must exist';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_weekly_off_rule_half_day_periods') THEN
    RAISE EXCEPTION '141: half_day_periods must be limited to half-day rows and 1..20';
  END IF;
END $$;
