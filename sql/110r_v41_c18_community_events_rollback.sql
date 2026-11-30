-- C18 / 110 rollback. Run only after event services and notification dispatch have stopped.
BEGIN;
CREATE TEMP TABLE c18_rollback_events ON COMMIT DROP AS
 SELECT tenant_id,community_event_id,calendar_event_id,approval_request_id
 FROM app.event WHERE audience_kind IS NOT NULL;
DROP TABLE IF EXISTS app.community_event_gallery_student_tag;
DROP TABLE IF EXISTS app.community_event_gallery_item;
DROP TABLE IF EXISTS app.community_event_attendance;
DROP TABLE IF EXISTS app.community_event_notification;

DROP TRIGGER IF EXISTS trg_community_event_moderation_log ON app.event;
DROP TRIGGER IF EXISTS trg_community_event_rsvp_capacity ON app.event_rsvp;
DROP TRIGGER IF EXISTS trg_community_event_promote_waitlist ON app.event_rsvp;
DROP TRIGGER IF EXISTS trg_community_event_rsvp_alias_guard ON app.event_rsvp;
DROP TRIGGER IF EXISTS trg_community_event_calendar_guard ON app.event;
DROP TRIGGER IF EXISTS trg_community_event_alias_guard ON app.event;

DELETE FROM app.event_rsvp r USING c18_rollback_events x
 WHERE r.tenant_id=x.tenant_id AND r.community_event_id=x.community_event_id;
DELETE FROM app.event e USING c18_rollback_events x
 WHERE e.tenant_id=x.tenant_id AND e.community_event_id=x.community_event_id;
DELETE FROM app.academic_calendar_event cal USING c18_rollback_events x
 WHERE cal.tenant_id=x.tenant_id AND cal.academic_calendar_event_id=x.calendar_event_id;
DELETE FROM app.approval_step s USING c18_rollback_events x
 WHERE s.tenant_id=x.tenant_id AND s.approval_request_id=x.approval_request_id;
DELETE FROM app.approval_request r USING c18_rollback_events x
 WHERE r.tenant_id=x.tenant_id AND r.approval_request_id=x.approval_request_id;

DROP FUNCTION IF EXISTS app.fn_community_event_moderation_log();
DROP FUNCTION IF EXISTS app.fn_community_event_rsvp_alias_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_alias_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_photo_consent_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_gallery_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_calendar_guard();
DROP FUNCTION IF EXISTS app.fn_community_event_promote_waitlist();
DROP FUNCTION IF EXISTS app.fn_community_event_rsvp_capacity();

DROP INDEX IF EXISTS app.ix_community_event_waitlist;
DROP INDEX IF EXISTS app.ix_community_event_confirmed;
ALTER TABLE app.event_rsvp DROP CONSTRAINT IF EXISTS ck_community_event_rsvp_waitlist_position;
ALTER TABLE app.event_rsvp DROP CONSTRAINT IF EXISTS ck_community_event_rsvp_alias_pair;
ALTER TABLE app.event_rsvp DROP CONSTRAINT IF EXISTS fk_community_event_rsvp_event;
ALTER TABLE app.event_rsvp DROP CONSTRAINT IF EXISTS uq_community_event_rsvp_user;
ALTER TABLE app.event_rsvp DROP CONSTRAINT IF EXISTS ck_event_rsvp_status;
ALTER TABLE app.event_rsvp ADD CONSTRAINT ck_event_rsvp_status
 CHECK(status IN('REGISTERED','CANCELLED'));
ALTER TABLE app.event_rsvp
 DROP COLUMN IF EXISTS cancelled_at,
 DROP COLUMN IF EXISTS waitlist_position,
 DROP COLUMN IF EXISTS user_id,
 DROP COLUMN IF EXISTS community_event_id;
DROP INDEX IF EXISTS app.ix_community_event_list;
DROP INDEX IF EXISTS app.ix_community_event_audience;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_duration;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_calendar_link;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_approval_reason;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_approver_not_proposer;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_approval_pair;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_form;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_fee;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_capacity;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_audience_target;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_community_event_audience;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS fk_community_event_calendar;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS fk_community_event_approval_request;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS fk_community_event_approver;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS uq_community_event_institution;
ALTER TABLE app.event DROP CONSTRAINT IF EXISTS ck_event_status;
ALTER TABLE app.event ADD CONSTRAINT ck_event_status
 CHECK(status IN('PROPOSED','APPROVED','REJECTED','CANCELLED'));
ALTER TABLE app.event
 DROP COLUMN IF EXISTS completed_at,
 DROP COLUMN IF EXISTS calendar_event_id,
 DROP COLUMN IF EXISTS approval_reason,
 DROP COLUMN IF EXISTS approved_at,
 DROP COLUMN IF EXISTS approved_by_user_id,
 DROP COLUMN IF EXISTS registration_form,
 DROP COLUMN IF EXISTS fee_amount,
 DROP COLUMN IF EXISTS capacity,
 DROP COLUMN IF EXISTS audience_target_id,
 DROP COLUMN IF EXISTS audience_kind,
 DROP COLUMN IF EXISTS place,
 DROP COLUMN IF EXISTS community_event_id;

ALTER TABLE app.academic_calendar_event DROP CONSTRAINT IF EXISTS ck_academic_calendar_event_r3;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_r3
 CHECK(source_level<>'INSTITUTION' OR (institution_id IS NOT NULL AND event_type IN('LOCAL_HOLIDAY','LOCAL_EVENT')));
ALTER TABLE app.academic_calendar_event DROP CONSTRAINT IF EXISTS ck_academic_calendar_event_event_type;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_event_type
 CHECK(event_type IN('SEMESTER_DATES','UNIVERSITY_HOLIDAY','LOCAL_HOLIDAY','LOCAL_EVENT'));
COMMIT;
