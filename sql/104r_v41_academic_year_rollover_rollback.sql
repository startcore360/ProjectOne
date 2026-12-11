-- Rollback C15 migration 104. Existing rollover history and carry-forward evidence will be removed.
BEGIN;
DROP TABLE IF EXISTS app.academic_year_dues_carry;
DROP TABLE IF EXISTS app.academic_year_rollover_item;
DROP TABLE IF EXISTS app.academic_year_rollover;
COMMIT;
