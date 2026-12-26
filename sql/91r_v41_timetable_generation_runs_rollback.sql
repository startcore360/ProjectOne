BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.timetable_slot WHERE generation_run_id IS NOT NULL)
    OR EXISTS(SELECT 1 FROM app.timetable_generation_run) THEN
  RAISE EXCEPTION 'ROLLBACK_91_REFUSED: generation runs or generated timetable slots exist; export or remove them before rollback';
 END IF;
END
$guard$;

ALTER TABLE app.timetable_slot DROP CONSTRAINT IF EXISTS fk_timetable_slot_generation_run;
DROP INDEX IF EXISTS app.ix_timetable_slot_generation_run;
DROP INDEX IF EXISTS app.ix_timetable_generation_run_session;
DROP TRIGGER IF EXISTS trg_touch ON app.timetable_generation_run;
DROP TABLE app.timetable_generation_run;
-- Both rules read generation_run_id, so they go before the column.
ALTER TABLE app.timetable_slot DROP CONSTRAINT IF EXISTS ex_timetable_teacher_no_overlap;
ALTER TABLE app.timetable_slot DROP CONSTRAINT IF EXISTS ex_timetable_room_no_overlap;
ALTER TABLE app.timetable_slot DROP COLUMN generation_run_id;

-- Restore migration 65's original exclusion behavior for every DRAFT/PUBLISHED slot.
ALTER TABLE app.timetable_slot ADD CONSTRAINT ex_timetable_teacher_no_overlap
 EXCLUDE USING gist (tenant_id WITH =,teacher_id WITH =,day_of_week WITH =,
  daterange(valid_from,valid_to,'[]') WITH &&,
  tsrange(date '2000-01-03'+start_time,date '2000-01-03'+end_time,'[)') WITH &&)
 WHERE (status IN ('DRAFT','PUBLISHED') AND teacher_id IS NOT NULL);
ALTER TABLE app.timetable_slot ADD CONSTRAINT ex_timetable_room_no_overlap
 EXCLUDE USING gist (tenant_id WITH =,institution_id WITH =,room_id WITH =,day_of_week WITH =,
  daterange(valid_from,valid_to,'[]') WITH &&,
  tsrange(date '2000-01-03'+start_time,date '2000-01-03'+end_time,'[)') WITH &&)
 WHERE (status IN ('DRAFT','PUBLISHED') AND room_id IS NOT NULL);
COMMIT;
