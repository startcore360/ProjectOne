-- C18 / 110. Event proposals, approval/calendar linkage, RSVP capacity, waitlist and gallery.
-- Uses the existing approval inbox, academic calendar and message-dispatch port; no provider is added.
BEGIN;

ALTER TABLE app.academic_calendar_event DROP CONSTRAINT IF EXISTS ck_academic_calendar_event_event_type;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_event_type
 CHECK(event_type IN('SEMESTER_DATES','UNIVERSITY_HOLIDAY','LOCAL_HOLIDAY','LOCAL_EVENT','COMMUNITY_EVENT'));
ALTER TABLE app.academic_calendar_event DROP CONSTRAINT IF EXISTS ck_academic_calendar_event_r3;
ALTER TABLE app.academic_calendar_event ADD CONSTRAINT ck_academic_calendar_event_r3
 CHECK(source_level<>'INSTITUTION' OR (institution_id IS NOT NULL AND event_type IN('LOCAL_HOLIDAY','LOCAL_EVENT','COMMUNITY_EVENT')));

-- Extend the existing event record. C18 reuses app.event and the academic calendar.
ALTER TABLE app.event
 ADD COLUMN community_event_id uuid,
 ADD COLUMN place text,
 ADD COLUMN audience_kind text,
 ADD COLUMN audience_target_id uuid,
 ADD COLUMN capacity integer,
 ADD COLUMN fee_amount numeric(12,2),
 ADD COLUMN registration_form jsonb,
 ADD COLUMN approved_by_user_id uuid,
 ADD COLUMN approved_at timestamptz,
 ADD COLUMN approval_reason text,
 ADD COLUMN calendar_event_id uuid,
 ADD COLUMN completed_at timestamptz;
ALTER TABLE app.event DISABLE TRIGGER trg_touch;
UPDATE app.event SET community_event_id=event_id,place=venue;
ALTER TABLE app.event ENABLE TRIGGER trg_touch;
ALTER TABLE app.event ALTER COLUMN community_event_id SET NOT NULL;
ALTER TABLE app.event DROP CONSTRAINT ck_event_status;
ALTER TABLE app.event ADD CONSTRAINT ck_event_status
 CHECK(status IN('PROPOSED','PENDING_APPROVAL','APPROVED','REJECTED','CANCELLED','COMPLETED'));
ALTER TABLE app.event ADD CONSTRAINT uq_community_event_institution UNIQUE(tenant_id,institution_id,community_event_id);
ALTER TABLE app.event ADD CONSTRAINT fk_community_event_approver
 FOREIGN KEY(tenant_id,approved_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT;
ALTER TABLE app.event ADD CONSTRAINT fk_community_event_calendar
 FOREIGN KEY(tenant_id,calendar_event_id) REFERENCES app.academic_calendar_event(tenant_id,academic_calendar_event_id) ON DELETE RESTRICT;
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_audience
 CHECK(audience_kind IS NULL OR audience_kind IN('INSTITUTION','CLASS','SECTION','DEPARTMENT','PROGRAM','SEMESTER','STAFF','PARENTS'));
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_audience_target
 CHECK((audience_kind IS NULL AND audience_target_id IS NULL)
  OR (audience_kind IS NOT NULL AND audience_kind IN('INSTITUTION','STAFF','PARENTS') AND audience_target_id IS NULL)
  OR (audience_kind IS NOT NULL AND audience_kind NOT IN('INSTITUTION','STAFF','PARENTS') AND audience_target_id IS NOT NULL));
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_capacity CHECK(capacity IS NULL OR capacity BETWEEN 1 AND 100000);
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_fee CHECK(fee_amount IS NULL OR fee_amount>=0);
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_form CHECK(registration_form IS NULL OR jsonb_typeof(registration_form)='object');
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_approval_pair
 CHECK((approved_by_user_id IS NULL)=(approved_at IS NULL));
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_approver_not_proposer
 CHECK(approved_by_user_id IS NULL OR approved_by_user_id<>proposed_by_user_id);
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_approval_reason
 CHECK(approval_reason IS NULL OR char_length(approval_reason) BETWEEN 1 AND 1000);
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_calendar_link
 CHECK(audience_kind IS NULL OR ((status IN('APPROVED','COMPLETED'))=(calendar_event_id IS NOT NULL)));
ALTER TABLE app.event ADD CONSTRAINT ck_community_event_duration
 CHECK(audience_kind IS NULL OR ends_at>starts_at);
CREATE OR REPLACE FUNCTION app.fn_community_event_alias_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='INSERT' THEN
  IF NEW.event_id IS NULL THEN NEW.event_id:=COALESCE(NEW.community_event_id,gen_random_uuid()); END IF;
  IF NEW.community_event_id IS NULL THEN NEW.community_event_id:=NEW.event_id; END IF;
  IF NEW.venue IS NULL THEN NEW.venue:=NEW.place; END IF;
  IF NEW.place IS NULL THEN NEW.place:=NEW.venue; END IF;
 ELSE
  IF NEW.community_event_id IS NULL THEN NEW.community_event_id:=NEW.event_id; END IF;
  IF NEW.event_id IS NULL THEN NEW.event_id:=NEW.community_event_id; END IF;
  IF NEW.place IS DISTINCT FROM OLD.place THEN NEW.venue:=NEW.place;
  ELSIF NEW.venue IS DISTINCT FROM OLD.venue THEN NEW.place:=NEW.venue; END IF;
 END IF;
 IF NEW.event_id IS DISTINCT FROM NEW.community_event_id THEN
  RAISE EXCEPTION 'COMMUNITY_EVENT_ID_MISMATCH: event identifiers must remain aligned' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_alias_guard BEFORE INSERT OR UPDATE ON app.event
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_alias_guard();
CREATE INDEX ix_community_event_list ON app.event(tenant_id,institution_id,status,starts_at);
CREATE INDEX ix_community_event_audience ON app.event(tenant_id,institution_id,audience_kind,audience_target_id,status,starts_at);

-- Extend the existing RSVP table with the C18 waitlist state; no parallel RSVP store.
ALTER TABLE app.event_rsvp
 ADD COLUMN community_event_id uuid,
 ADD COLUMN user_id uuid,
 ADD COLUMN waitlist_position bigint,
 ADD COLUMN cancelled_at timestamptz;
ALTER TABLE app.event_rsvp DISABLE TRIGGER trg_touch;
UPDATE app.event_rsvp SET cancelled_at=updated_at WHERE status='CANCELLED' AND cancelled_at IS NULL;
ALTER TABLE app.event_rsvp ENABLE TRIGGER trg_touch;
ALTER TABLE app.event_rsvp DROP CONSTRAINT ck_event_rsvp_status;
ALTER TABLE app.event_rsvp ADD CONSTRAINT ck_event_rsvp_status
 CHECK(status IN('REGISTERED','CONFIRMED','WAITLISTED','CANCELLED'));
ALTER TABLE app.event_rsvp ADD CONSTRAINT uq_community_event_rsvp_user
 UNIQUE(tenant_id,community_event_id,user_id);
ALTER TABLE app.event_rsvp ADD CONSTRAINT fk_community_event_rsvp_event
 FOREIGN KEY(tenant_id,institution_id,community_event_id)
 REFERENCES app.event(tenant_id,institution_id,community_event_id) ON DELETE RESTRICT;
ALTER TABLE app.event_rsvp ADD CONSTRAINT ck_community_event_rsvp_waitlist_position
 CHECK((status='WAITLISTED')=(waitlist_position IS NOT NULL));
ALTER TABLE app.event_rsvp ADD CONSTRAINT ck_community_event_rsvp_alias_pair
 CHECK((community_event_id IS NULL AND user_id IS NULL) OR (community_event_id IS NOT NULL AND user_id IS NOT NULL));
CREATE INDEX ix_community_event_waitlist ON app.event_rsvp(tenant_id,community_event_id,waitlist_position)
 WHERE status='WAITLISTED';
CREATE INDEX ix_community_event_confirmed ON app.event_rsvp(tenant_id,community_event_id,status);

CREATE OR REPLACE FUNCTION app.fn_community_event_rsvp_alias_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_audience_kind text;
BEGIN
 SELECT audience_kind INTO v_audience_kind FROM app.event
  WHERE tenant_id=NEW.tenant_id AND event_id=NEW.event_id;
 IF v_audience_kind IS NOT NULL OR NEW.community_event_id IS NOT NULL OR NEW.user_id IS NOT NULL THEN
  IF NEW.community_event_id IS NULL THEN NEW.community_event_id:=NEW.event_id; END IF;
  IF NEW.user_id IS NULL THEN NEW.user_id:=NEW.user_account_id; END IF;
  IF NEW.event_id IS DISTINCT FROM NEW.community_event_id OR NEW.user_account_id IS DISTINCT FROM NEW.user_id THEN
   RAISE EXCEPTION 'COMMUNITY_EVENT_RSVP_ID_MISMATCH: RSVP identifiers must remain aligned' USING ERRCODE='23514';
  END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_rsvp_alias_guard BEFORE INSERT OR UPDATE ON app.event_rsvp
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_rsvp_alias_guard();

CREATE TABLE app.community_event_notification (
 tenant_id uuid NOT NULL, notification_id uuid NOT NULL, institution_id uuid NOT NULL,
 community_event_id uuid NOT NULL, recipient_user_id uuid NOT NULL, notification_kind text NOT NULL,
 delivery_state text NOT NULL DEFAULT 'PENDING', created_at timestamptz NOT NULL DEFAULT now(),
 delivered_at timestamptz, failure_reason text,
 PRIMARY KEY(tenant_id,notification_id),
 FOREIGN KEY(tenant_id,institution_id,community_event_id)
  REFERENCES app.event(tenant_id,institution_id,community_event_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,recipient_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(notification_kind IN('WAITLIST_PROMOTED','EVENT_REMINDER','EVENT_APPROVED','EVENT_REJECTED')),
 CHECK(delivery_state IN('PENDING','SENT','FAILED','NOT_CONFIGURED')),
 CHECK(failure_reason IS NULL OR char_length(failure_reason) BETWEEN 1 AND 1000)
);
CREATE INDEX ix_community_event_notification_pending ON app.community_event_notification(tenant_id,delivery_state,created_at);

CREATE TABLE app.community_event_attendance (
 tenant_id uuid NOT NULL, attendance_id uuid NOT NULL, institution_id uuid NOT NULL,
 community_event_id uuid NOT NULL, user_id uuid NOT NULL, attendance_status text NOT NULL,
 marked_by_user_id uuid NOT NULL, marked_at timestamptz NOT NULL DEFAULT now(), note text,
 PRIMARY KEY(tenant_id,attendance_id),
 UNIQUE(tenant_id,community_event_id,user_id),
 FOREIGN KEY(tenant_id,institution_id,community_event_id)
  REFERENCES app.event(tenant_id,institution_id,community_event_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,marked_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(attendance_status IN('PRESENT','ABSENT','EXCUSED')),
 CHECK(note IS NULL OR char_length(note) BETWEEN 1 AND 1000)
);

CREATE TABLE app.community_event_gallery_item (
 tenant_id uuid NOT NULL, gallery_item_id uuid NOT NULL, institution_id uuid NOT NULL,
 community_event_id uuid NOT NULL, file_id uuid NOT NULL, caption text,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,gallery_item_id),
 UNIQUE(tenant_id,community_event_id,file_id),
 UNIQUE(tenant_id,institution_id,gallery_item_id),
 FOREIGN KEY(tenant_id,institution_id,community_event_id)
  REFERENCES app.event(tenant_id,institution_id,community_event_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,file_id) REFERENCES app.file_object(tenant_id,file_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,created_by) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(caption IS NULL OR char_length(caption)<=1000)
);

CREATE TABLE app.community_event_gallery_student_tag (
 tenant_id uuid NOT NULL, gallery_student_tag_id uuid NOT NULL, institution_id uuid NOT NULL,
 gallery_item_id uuid NOT NULL, student_profile_id uuid NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,gallery_student_tag_id),
 UNIQUE(tenant_id,gallery_item_id,student_profile_id),
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id,gallery_item_id) REFERENCES app.community_event_gallery_item(tenant_id,institution_id,gallery_item_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,student_profile_id) REFERENCES app.student_profile(tenant_id,student_profile_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,created_by) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT
);

CREATE OR REPLACE FUNCTION app.fn_community_event_rsvp_capacity()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_capacity integer; v_status text; v_audience_kind text; v_count integer; v_position bigint;
BEGIN
 IF NEW.community_event_id IS NULL THEN RETURN NEW; END IF;
 SELECT capacity,status,audience_kind INTO v_capacity,v_status,v_audience_kind FROM app.event
  WHERE tenant_id=NEW.tenant_id AND community_event_id=NEW.community_event_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'COMMUNITY_EVENT_NOT_FOUND: the event is unavailable in this institution. Next: refresh the event list. Contact your institution Admin if the event should be visible' USING ERRCODE='23503'; END IF;
 IF v_audience_kind IS NULL THEN RETURN NEW; END IF;
 IF v_status<>'APPROVED' THEN
  RAISE EXCEPTION 'COMMUNITY_EVENT_NOT_OPEN: the RSVP was not accepted because the event is not approved. Next: choose an approved event in your calendar. Contact your institution Admin if the event status is incorrect' USING ERRCODE='23514';
 END IF;
 IF TG_OP='INSERT' OR (TG_OP='UPDATE' AND NEW.status='WAITLISTED' AND OLD.status<>'WAITLISTED') THEN
  SELECT count(*) INTO v_count FROM app.event_rsvp
   WHERE tenant_id=NEW.tenant_id AND community_event_id=NEW.community_event_id AND status='CONFIRMED'
    AND event_rsvp_id<>NEW.event_rsvp_id;
  IF v_capacity IS NULL OR v_count<v_capacity THEN
   NEW.status:='CONFIRMED'; NEW.waitlist_position:=NULL; NEW.cancelled_at:=NULL;
  ELSE
   SELECT COALESCE(max(waitlist_position),0)+1 INTO v_position FROM app.event_rsvp
    WHERE tenant_id=NEW.tenant_id AND community_event_id=NEW.community_event_id AND status='WAITLISTED';
   NEW.status:='WAITLISTED'; NEW.waitlist_position:=v_position; NEW.cancelled_at:=NULL;
  END IF;
 END IF;
 NEW.updated_at:=now();
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_rsvp_capacity BEFORE INSERT OR UPDATE OF status ON app.event_rsvp
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_rsvp_capacity();

CREATE OR REPLACE FUNCTION app.fn_community_event_promote_waitlist()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_next app.event_rsvp%ROWTYPE;
BEGIN
 IF NEW.community_event_id IS NOT NULL AND OLD.status='CONFIRMED' AND NEW.status='CANCELLED' THEN
  SELECT * INTO v_next FROM app.event_rsvp
   WHERE tenant_id=NEW.tenant_id AND community_event_id=NEW.community_event_id AND status='WAITLISTED'
   ORDER BY waitlist_position,registered_at FOR UPDATE SKIP LOCKED LIMIT 1;
  IF FOUND THEN
   UPDATE app.event_rsvp SET status='CONFIRMED',waitlist_position=NULL,updated_at=now(),updated_by=NEW.updated_by
    WHERE tenant_id=v_next.tenant_id AND event_rsvp_id=v_next.event_rsvp_id;
   INSERT INTO app.community_event_notification(tenant_id,notification_id,institution_id,community_event_id,recipient_user_id,notification_kind)
    VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,NEW.community_event_id,v_next.user_id,'WAITLIST_PROMOTED');
  END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_promote_waitlist AFTER UPDATE OF status ON app.event_rsvp
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_promote_waitlist();

CREATE OR REPLACE FUNCTION app.fn_community_event_gallery_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_scan text; v_file_status text; v_file_institution uuid; v_content_type text; v_purpose text; v_event_status text;
BEGIN
 SELECT scan_status,status,institution_id,content_type,purpose INTO v_scan,v_file_status,v_file_institution,v_content_type,v_purpose FROM app.file_object
  WHERE tenant_id=NEW.tenant_id AND file_id=NEW.file_id;
 IF v_scan IS DISTINCT FROM 'CLEAN' OR v_file_status IS DISTINCT FROM 'ACTIVE' OR v_file_institution IS DISTINCT FROM NEW.institution_id OR v_content_type NOT LIKE 'image/%' OR v_purpose IS DISTINCT FROM 'COMMUNITY_MEDIA' THEN
  RAISE EXCEPTION 'COMMUNITY_GALLERY_SCAN_PENDING: the gallery image is hidden because its file scan is not CLEAN. Next: wait for the scanner to complete and retry. Contact your institution Admin if the scan remains pending' USING ERRCODE='23514';
 END IF;
 SELECT status INTO v_event_status FROM app.event
  WHERE tenant_id=NEW.tenant_id AND community_event_id=NEW.community_event_id;
 IF v_event_status IS DISTINCT FROM 'COMPLETED' THEN
  RAISE EXCEPTION 'COMMUNITY_GALLERY_EVENT_STATE: the gallery item was not added because the event is not completed. Next: mark the event complete after its scheduled end, then retry. Contact your institution Admin if the schedule is incorrect' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_gallery_scan_guard BEFORE INSERT OR UPDATE ON app.community_event_gallery_item
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_gallery_guard();

CREATE OR REPLACE FUNCTION app.fn_community_event_photo_consent_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NOT app.fn_community_has_photo_consent(NEW.tenant_id,NEW.institution_id,NEW.student_profile_id,'EVENT_GALLERY') THEN
  RAISE EXCEPTION 'CHILD_PHOTO_CONSENT_REQUIRED: the gallery tag was blocked because current guardian consent is missing. Next: ask a linked guardian to grant consent or remove the tag. Contact your institution Admin if the guardian link is incorrect'
   USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_photo_consent_guard BEFORE INSERT OR UPDATE ON app.community_event_gallery_student_tag
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_photo_consent_guard();

CREATE OR REPLACE FUNCTION app.fn_community_event_calendar_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_type text; v_institution uuid; v_tenant uuid;
BEGIN
 IF NEW.calendar_event_id IS NOT NULL THEN
  IF NEW.status NOT IN('APPROVED','COMPLETED') OR NEW.approved_by_user_id IS NULL OR NEW.approved_by_user_id=NEW.proposed_by_user_id THEN
   RAISE EXCEPTION 'COMMUNITY_EVENT_APPROVAL_REQUIRED: the calendar entry was not published because the event has not been approved by another user. Next: use the existing approval inbox. Contact your institution Admin if the approval route is unavailable'
    USING ERRCODE='23514';
  END IF;
  SELECT event_type,institution_id,tenant_id INTO v_type,v_institution,v_tenant
   FROM app.academic_calendar_event
   WHERE tenant_id=NEW.tenant_id AND academic_calendar_event_id=NEW.calendar_event_id;
  IF v_tenant IS NULL OR v_type<>'COMMUNITY_EVENT' OR v_institution<>NEW.institution_id THEN
   RAISE EXCEPTION 'COMMUNITY_EVENT_CALENDAR_LINK_INVALID: the calendar link was rejected because it does not point to this institution''s academic calendar. Next: retry through the existing academic calendar interface. Contact your Academic Admin if the calendar entry is missing'
    USING ERRCODE='23514';
  END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_calendar_guard BEFORE INSERT OR UPDATE OF calendar_event_id,status,approved_by_user_id
 ON app.event FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_calendar_guard();

CREATE OR REPLACE FUNCTION app.fn_community_event_moderation_log()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.audience_kind IS NULL THEN RETURN NEW; END IF;
 IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status='REJECTED' THEN
  IF NEW.approved_by_user_id IS NULL OR NEW.approval_reason IS NULL OR char_length(btrim(NEW.approval_reason))=0 THEN
   RAISE EXCEPTION 'COMMUNITY_EVENT_REJECTION_REASON_REQUIRED: the event was not rejected because an approval reason is missing. Next: enter the rejection reason in the approval inbox. Contact your institution Admin if the request cannot be updated' USING ERRCODE='23514';
  END IF;
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,'EVENT',NEW.community_event_id,'REJECTED',NEW.approved_by_user_id,NEW.approval_reason);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_event_moderation_log AFTER UPDATE OF status ON app.event
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_event_moderation_log();

DO $$
DECLARE t text;
BEGIN
 FOREACH t IN ARRAY ARRAY['community_event_notification',
  'community_event_attendance','community_event_gallery_item','community_event_gallery_student_tag'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
 END LOOP;
END $$;
GRANT SELECT,INSERT,UPDATE ON app.community_event_notification TO edu_app;
GRANT SELECT,INSERT,UPDATE ON app.community_event_attendance TO edu_app;
GRANT SELECT,INSERT ON app.community_event_gallery_item,app.community_event_gallery_student_tag TO edu_app;
GRANT SELECT ON app.event_rsvp,app.community_event_notification,
 app.community_event_attendance,app.community_event_gallery_item,app.community_event_gallery_student_tag TO edu_report;

COMMIT;
