-- 145: a teacher who was removed from a subject in a section can be given it again later.
-- ux_subject_allocation_1 (01_schema) was unique over (offering, section, group, teacher) for EVERY row, ENDED ones
-- included, so once an allocation ended the same teacher could never be allocated the same subject and section again
-- (the insert failed). The rule only needs to hold for ACTIVE allocations: ended rows are history.
-- Needed by "change teacher" on the Subject allocations screen (end the old allocation, create a new one).
-- Rollback: 145r_... (fails if a teacher has since been re-allocated after an ended allocation; see that file).
BEGIN;

DROP INDEX IF EXISTS app.ux_subject_allocation_1;
CREATE UNIQUE INDEX ux_subject_allocation_1
  ON app.subject_allocation (tenant_id, course_offering_id, section_id, subject_group_id, staff_assignment_id)
  NULLS NOT DISTINCT
  WHERE status = 'ACTIVE';

COMMENT ON INDEX app.ux_subject_allocation_1 IS
  'One ACTIVE allocation per teacher per offering and section/group. Ended allocations are history and do not block a later re-allocation. [145]';

COMMIT;
