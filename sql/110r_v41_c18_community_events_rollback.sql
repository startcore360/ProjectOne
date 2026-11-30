-- C18 / 110 rollback. Run only after event services and notification dispatch have stopped.
BEGIN;
DELETE FROM app.academic_calendar_event cal USING app.community_event e
 WHERE cal.tenant_id=e.tenant_id AND cal.academic_calendar_event_id=e.calendar_event_id;
DROP TABLE IF EXISTS app.community_event_gallery_student_tag;
DROP TABLE IF EXISTS app.community_event_gallery_item;
DROP TABLE IF EXISTS app.community_event_attendance;
DROP TABLE IF EXISTS app.community_event_notification;
DROP TABLE IF EXISTS app.community_event_rsvp;
DROP TABLE IF EXISTS app.community_event;
DROP FUNCTION IF EXISTS app.fn_community_event_moderation_log();
DROP FUNCTION IF EXISTS app.fn_community_event_photo_consent_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_gallery_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_calendar_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_promote_waitlist();
DROP FUNCTION IF EXISTS app.fn_community_event_rsvp_capacity();

ALTER TABLE app.academic_calendar_event DROP CONSTRAINT IF EXISTS ck_academic_calendar_event_r3;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_r3
 CHECK(source_level<>'INSTITUTION' OR (institution_id IS NOT NULL AND event_type IN('LOCAL_HOLIDAY','LOCAL_EVENT')));
ALTER TABLE app.academic_calendar_event DROP CONSTRAINT IF EXISTS ck_academic_calendar_event_event_type;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_event_type
 CHECK(event_type IN('SEMESTER_DATES','UNIVERSITY_HOLIDAY','LOCAL_HOLIDAY','LOCAL_EVENT'));
COMMIT;
