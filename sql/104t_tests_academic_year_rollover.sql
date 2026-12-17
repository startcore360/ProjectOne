-- C15 migration 104 contract checks. Reviewer runs after applying migration 104.
DO $$
BEGIN
 IF to_regclass('app.academic_year_rollover') IS NULL
    OR to_regclass('app.academic_year_rollover_item') IS NULL
    OR to_regclass('app.academic_year_dues_carry') IS NULL THEN
  RAISE EXCEPTION 'C15-DB-104-01: rollover and dues-carry journals are required';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.academic_year_rollover'::regclass AND conname='uq_academic_year_rollover_target') THEN
  RAISE EXCEPTION 'C15-DB-104-02: one rollover per tenant/institution/target year must be enforced';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.academic_year_dues_carry'::regclass AND conname='uq_academic_year_dues_carry_source') THEN
  RAISE EXCEPTION 'C15-DB-104-03: source dues must be carried only once per target year';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.academic_year_rollover'::regclass AND relrowsecurity AND relforcerowsecurity)
    OR NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.academic_year_rollover_item'::regclass AND relrowsecurity AND relforcerowsecurity)
    OR NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.academic_year_dues_carry'::regclass AND relrowsecurity AND relforcerowsecurity) THEN
  RAISE EXCEPTION 'C15-DB-104-04: every rollover journal table must force row-level security';
 END IF;
 IF to_regclass('app.student_fee_account') IS NULL OR to_regclass('app.student_installment') IS NULL THEN
  RAISE EXCEPTION 'C15-DB-104-05: dues must reuse the canonical student fee account and installment ledger';
 END IF;
END $$;
