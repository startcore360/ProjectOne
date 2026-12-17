-- Rollback of 145: the unique rule covers ended allocations again.
-- This FAILS (and changes nothing) if a teacher was re-allocated to a subject and section they had an ended
-- allocation for: those rows break the stricter rule. End or remove the duplicate history first.
BEGIN;

DROP INDEX IF EXISTS app.ux_subject_allocation_1;
CREATE UNIQUE INDEX ux_subject_allocation_1
  ON app.subject_allocation (tenant_id, course_offering_id, section_id, subject_group_id, staff_assignment_id)
  NULLS NOT DISTINCT;

COMMIT;
