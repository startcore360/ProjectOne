-- C18 / 110 SQL contract tests. Authored for sql/run_all.sh; intentionally not executed here.
DO $$
DECLARE t text; v_definition text;
BEGIN
 FOREACH t IN ARRAY ARRAY['event_rsvp','community_event_notification',
  'community_event_attendance','community_event_gallery_item','community_event_gallery_student_tag'] LOOP
  IF to_regclass('app.'||t) IS NULL THEN RAISE EXCEPTION 'C18_110_MISSING_TABLE: %',t; END IF;
  IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid=to_regclass('app.'||t)) THEN
   RAISE EXCEPTION 'C18_110_RLS_NOT_FORCED: %',t;
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_tenant')
   OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_institution') THEN
   RAISE EXCEPTION 'C18_110_SCOPE_POLICIES_MISSING: %',t;
  END IF;
 END LOOP;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event_rsvp'::regclass
   AND tgname='trg_community_event_rsvp_alias_guard' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.event_rsvp'::regclass
   AND conname='ck_community_event_rsvp_waitlist_position') THEN
  RAISE EXCEPTION 'C18_110_EXISTING_RSVP_EXTENSION_MISSING';
 END IF;
 IF to_regclass('app.event') IS NULL OR to_regclass('app.community_event') IS NOT NULL OR to_regclass('app.community_event_rsvp') IS NOT NULL
  OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='event' AND column_name='community_event_id')
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event'::regclass
   AND tgname='trg_community_event_alias_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_110_EXISTING_EVENT_EXTENSION_MISSING';
 END IF;
 IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid='app.event'::regclass)
  OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='event' AND policyname='p_tenant')
  OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='event' AND policyname='p_institution') THEN
  RAISE EXCEPTION 'C18_110_EXISTING_EVENT_RLS_MISSING';
 END IF;
 SELECT pg_get_constraintdef(oid) INTO v_definition FROM pg_constraint
  WHERE conrelid='app.academic_calendar_event'::regclass AND conname='ck_academic_calendar_event_event_type';
 IF v_definition IS NULL OR position('COMMUNITY_EVENT' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_EXISTING_CALENDAR_NOT_EXTENDED';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event_rsvp'::regclass
  AND tgname='trg_community_event_rsvp_capacity' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event_rsvp'::regclass
  AND tgname='trg_community_event_promote_waitlist' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_110_CAPACITY_OR_WAITLIST_PROMOTION_MISSING';
 END IF;
 IF to_regprocedure('app.fn_community_event_promote_waitlist()') IS NULL THEN
  RAISE EXCEPTION 'C18_110_WAITLIST_PROMOTION_FUNCTION_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_event_rsvp_capacity()'::regprocedure) INTO v_definition;
 IF position('FOR UPDATE' IN v_definition)=0 OR position('WAITLISTED' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_CAPACITY_SERIALIZATION_OR_WAITLIST_ASSIGNMENT_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_event_promote_waitlist()'::regprocedure) INTO v_definition;
 IF position('SKIP LOCKED' IN v_definition)=0 OR position('WAITLIST_PROMOTED' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_FIRST_WAITLIST_PROMOTION_OR_NOTIFICATION_MISSING';
 END IF;
 IF position('ORDER BY waitlist_position' IN v_definition)=0
  OR position('registered_at' IN v_definition)=0
  OR position('community_event_notification' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_FIFO_WAITLIST_NOTIFICATION_PORT_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM ref.approval_process WHERE process_code='EVENT')
  OR NOT EXISTS(SELECT 1 FROM ref.approval_chain_step WHERE process_code='EVENT' AND action_code='EVENT_APPROVE') THEN
  RAISE EXCEPTION 'C18_110_EXISTING_EVENT_APPROVAL_CHAIN_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_event_gallery_guard()'::regprocedure) INTO v_definition;
 IF position('COMPLETED' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_GALLERY_MUST_WAIT_FOR_EVENT_COMPLETION';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_event_gallery_item'::regclass
  AND tgname='trg_community_event_gallery_scan_guard' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_event_gallery_student_tag'::regclass
  AND tgname='trg_community_event_photo_consent_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_110_GALLERY_SCAN_OR_CONSENT_GUARD_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_event_gallery_guard()'::regprocedure) INTO v_definition;
 IF position('COMMUNITY_MEDIA' IN v_definition)=0 OR position('image/%' IN v_definition)=0 OR position('CLEAN' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_GALLERY_PURPOSE_IMAGE_OR_SCAN_GUARD_MISSING';
 END IF;
 IF to_regprocedure('app.fn_community_has_photo_consent(uuid,uuid,uuid,text)') IS NULL THEN
  RAISE EXCEPTION 'C18_110_INSTITUTION_SCOPED_GALLERY_CONSENT_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_event_calendar_guard()'::regprocedure) INTO v_definition;
 IF position('COMPLETED' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_COMPLETED_EVENT_CALENDAR_GUARD_MUST_ALLOW_COMPLETION';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event'::regclass
  AND tgname='trg_community_event_calendar_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_110_CALENDAR_APPROVAL_GUARD_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event'::regclass
  AND tgname='trg_community_event_moderation_log' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_110_EVENT_REJECTION_AUDIT_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_event_moderation_log()'::regprocedure) INTO v_definition;
 IF position('community_moderation_log' IN v_definition)=0
  OR position('approval_reason' IN v_definition)=0
  OR position('REJECTED' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_EVENT_REJECTION_REASON_AUDIT_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.event'::regclass
  AND tgname='trg_community_event_moderation_log' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_110_EVENT_REJECTION_MODERATION_LOG_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.event'::regclass
  AND conname='community_event_approved_by_user_id_check') THEN
  -- PostgreSQL auto-names CHECK constraints; use the actual definition as a stable contract fallback.
  IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.event'::regclass
   AND contype='c' AND pg_get_constraintdef(oid) LIKE '%approved_by_user_id%proposed_by_user_id%') THEN
   RAISE EXCEPTION 'C18_110_SELF_APPROVAL_GUARD_MISSING';
  END IF;
 END IF;
 SELECT pg_get_constraintdef(oid) INTO v_definition FROM pg_constraint
  WHERE conrelid='app.event'::regclass AND contype='c'
    AND pg_get_constraintdef(oid) LIKE '%calendar_event_id%';
 IF v_definition IS NULL OR position('COMPLETED' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_110_COMPLETED_EVENT_MUST_RETAIN_CALENDAR_LINK';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
  AND table_name='event' AND column_name='approval_request_id' AND is_nullable='NO')
  OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.event'::regclass
  AND contype='f' AND confrelid='app.academic_calendar_event'::regclass) THEN
  RAISE EXCEPTION 'C18_110_APPROVAL_OR_CALENDAR_LINK_MISSING';
 END IF;
 RAISE NOTICE 'C18_110 contract checks passed';
END $$;
