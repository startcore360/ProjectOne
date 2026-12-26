-- Rollback of 166_v41_rate_limit_and_calendar_types.sql: restores the calendar event types as 110 left them.
-- The rate-limit function is deliberately NOT put back: the version in 97 never refused a request.
BEGIN;
DO $guard$
BEGIN
    IF EXISTS (SELECT 1 FROM app.academic_calendar_event WHERE event_type = 'EXAM_DAY') THEN
        RAISE EXCEPTION 'ROLLBACK_166_REFUSED: exam days exist; move or remove them before rollback';
    END IF;
END $guard$;
ALTER TABLE app.academic_calendar_event DROP CONSTRAINT ck_academic_calendar_event_event_type;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_event_type
    CHECK (event_type IN ('SEMESTER_DATES', 'UNIVERSITY_HOLIDAY', 'LOCAL_HOLIDAY', 'LOCAL_EVENT', 'COMMUNITY_EVENT'));
ALTER TABLE app.academic_calendar_event DROP CONSTRAINT ck_academic_calendar_event_r3;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_r3
    CHECK (source_level <> 'INSTITUTION'
        OR (institution_id IS NOT NULL AND event_type IN ('LOCAL_HOLIDAY', 'LOCAL_EVENT', 'COMMUNITY_EVENT')));
COMMIT;
