-- 146: a teacher can be left out of the timetable for one subject in one section (0 periods a week).
-- When a subject in a section has several teachers (up to 3), the weekly periods are split between them. An admin may
-- give one teacher none: the allocation stays ACTIVE (attendance, marks and the subject teachers list are unchanged),
-- but the timetable generator places no periods for it. Before this, periods_per_week had to be 1-40, and generation
-- refuses an active allocation with no requirement row, so a teacher could not be left out at all.
-- Rollback: 146r_... (deletes the 0-period rows first; those allocations then need a requirement again).
BEGIN;

ALTER TABLE app.subject_weekly_requirement DROP CONSTRAINT ck_subject_weekly_requirement_periods;
ALTER TABLE app.subject_weekly_requirement
  ADD CONSTRAINT ck_subject_weekly_requirement_periods CHECK (periods_per_week BETWEEN 0 AND 40);

COMMENT ON CONSTRAINT ck_subject_weekly_requirement_periods ON app.subject_weekly_requirement IS
  '0-40 periods a week. 0 = the teacher keeps the subject but the generator gives them no periods. [146]';

COMMIT;
