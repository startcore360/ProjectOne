-- Rollback of 146: back to 1-40 periods. Rows with 0 periods are deleted first (they cannot satisfy 1-40); the
-- generator will then ask for a weekly requirement for those allocations again.
BEGIN;
DELETE FROM app.subject_weekly_requirement WHERE periods_per_week = 0;
ALTER TABLE app.subject_weekly_requirement DROP CONSTRAINT ck_subject_weekly_requirement_periods;
ALTER TABLE app.subject_weekly_requirement
  ADD CONSTRAINT ck_subject_weekly_requirement_periods CHECK (periods_per_week BETWEEN 1 AND 40);
COMMIT;
