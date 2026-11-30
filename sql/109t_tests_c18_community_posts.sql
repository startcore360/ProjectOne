-- C18 / 109 SQL contract tests. Authored for sql/run_all.sh; intentionally not executed here.
DO $$
DECLARE t text; v_definition text;
BEGIN
 FOREACH t IN ARRAY ARRAY['community_post','community_post_attachment','community_photo_consent_event',
  'community_post_student_tag','community_post_reaction','community_comment','community_post_report','community_comment_report',
  'community_word_filter','community_moderation_log','community_moderation_queue'] LOOP
  IF to_regclass('app.'||t) IS NULL THEN RAISE EXCEPTION 'C18_109_MISSING_TABLE: %',t; END IF;
  IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid=to_regclass('app.'||t)) THEN
   RAISE EXCEPTION 'C18_109_RLS_NOT_FORCED: %',t;
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_tenant') THEN
   RAISE EXCEPTION 'C18_109_TENANT_POLICY_MISSING: %',t;
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_institution') THEN
   RAISE EXCEPTION 'C18_109_INSTITUTION_POLICY_MISSING: %',t;
  END IF;
 END LOOP;

 SELECT pg_get_functiondef('app.fn_community_photo_consent_guard()'::regprocedure) INTO v_definition;
 IF position('student_guardian_link' IN v_definition)=0 OR position('consent_giver_user_id' IN v_definition)=0
  OR position('WITHDRAWN' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_109_GUARDIAN_GRANT_AND_WITHDRAWAL_AUTHORITY_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_photo_consent_event'::regclass
   AND tgname='trg_community_photo_consent_append_only' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_CONSENT_NOT_APPEND_ONLY';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_moderation_log'::regclass
   AND tgname='trg_community_moderation_log_append_only' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_MODERATION_LOG_NOT_APPEND_ONLY';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post_attachment'::regclass
   AND tgname='trg_community_attachment_scan_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_CLEAN_SCAN_GUARD_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_scan_guard()'::regprocedure) INTO v_definition;
 IF position('COMMUNITY_MEDIA' IN v_definition)=0 OR position('CLEAN' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_109_ATTACHMENT_PURPOSE_OR_SCAN_GUARD_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post_student_tag'::regclass
   AND tgname='trg_community_tag_consent_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_PHOTO_CONSENT_GUARD_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_photo_consent_event'::regclass
   AND tgname='trg_community_photo_consent_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_GUARDIAN_GRANT_WITHDRAWAL_GUARD_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_has_photo_consent(uuid,uuid,uuid,text)'::regprocedure) INTO v_definition;
 IF position('consent_scope=p_scope' IN v_definition)=0 OR position('consent_scope=''ALL_PHOTOS''' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_109_SPECIFIC_CONSENT_WITHDRAWAL_MUST_OVERRIDE_BROAD_GRANT';
 END IF;
 IF to_regprocedure('app.fn_community_has_photo_consent(uuid,uuid,uuid,text)') IS NULL THEN
  RAISE EXCEPTION 'C18_109_INSTITUTION_SCOPED_CONSENT_LOOKUP_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post'::regclass
   AND tgname='trg_community_public_student_name_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_PUBLIC_STUDENT_NAME_GUARD_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_comment'::regclass
   AND tgname='trg_community_public_student_name_comment_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_PUBLIC_STUDENT_NAME_COMMENT_GUARD_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_comment'::regclass
   AND tgname='trg_community_comment_moderation_log' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post'::regclass
   AND tgname='trg_community_post_moderation_log' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post_report'::regclass
   AND tgname='trg_community_report_moderation_log' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_comment_report'::regclass
   AND tgname='trg_community_comment_report_moderation_log' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_MODERATION_OUTCOME_LOG_HOOKS_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_comment'::regclass
   AND tgname='trg_community_resolve_comment_queue' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post'::regclass
   AND tgname='trg_community_resolve_post_queue' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_MODERATION_QUEUE_RESOLUTION_HOOKS_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_resolve_comment_queue()'::regprocedure) INTO v_definition;
 IF position('status=''RESOLVED''' IN v_definition)=0 OR position('resolved_by_user_id' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_109_COMMENT_QUEUE_RESOLUTION_EVIDENCE_MISSING';
 END IF;
 SELECT pg_get_functiondef('app.fn_community_resolve_post_queue()'::regprocedure) INTO v_definition;
 IF position('status=''RESOLVED''' IN v_definition)=0 OR position('approval_reason' IN v_definition)=0 THEN
  RAISE EXCEPTION 'C18_109_POST_QUEUE_RESOLUTION_EVIDENCE_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.community_moderation_log'::regclass
  AND contype='c' AND pg_get_constraintdef(oid) LIKE '%EVENT%') THEN
  RAISE EXCEPTION 'C18_109_EVENT_MODERATION_OBJECT_TYPE_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_comment'::regclass
   AND tgname='trg_community_comment_rate_limit' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_COMMENT_RATE_LIMIT_MISSING';
 END IF;
 IF has_table_privilege('edu_app','app.community_comment','DELETE') THEN
  RAISE EXCEPTION 'C18_109_COMMENT_DELETE_GRANTED: hidden comments must remain stored';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
   AND table_name='community_comment' AND column_name='hidden_by_user_id')
  OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
   AND table_name='community_comment' AND column_name='hide_reason') THEN
  RAISE EXCEPTION 'C18_109_HIDDEN_COMMENT_EVIDENCE_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
   AND table_name='community_post' AND column_name='audience_target_id') THEN
  RAISE EXCEPTION 'C18_109_AUDIENCE_SCOPE_MISSING';
 END IF;
 IF to_regclass('app.community_post') IS NULL
  OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='community_post' AND column_name='community_post_id')
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post'::regclass
   AND tgname='trg_community_post_alias_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_LEGACY_POST_EXTENSION_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.community_comment'::regclass
  AND contype='u' AND pg_get_constraintdef(oid) LIKE '%tenant_id, institution_id, community_comment_id%') THEN
  RAISE EXCEPTION 'C18_109_COMMENT_REPORT_COMPOSITE_KEY_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.community_post'::regclass
   AND conname='ck_community_post_approver_not_author') THEN
  RAISE EXCEPTION 'C18_109_SELF_APPROVAL_GUARD_MISSING';
 END IF;
 IF EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='STUDENT_SCHOOL'
   AND action_code IN('COMMUNITY_POST_DIRECT','COMMUNITY_POST_SUBMIT','COMMUNITY_POST_APPROVE',
    'COMMUNITY_LIKE_COMMENT','COMMUNITY_COMMENT_HIDE','EVENT_PROPOSE','EVENT_APPROVE','EVENT_RSVP')) THEN
  RAISE EXCEPTION 'C18_109_SCHOOL_STUDENT_MUST_HAVE_NO_COMMUNITY_ACTIONS';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='STUDENT_COLLEGE' AND action_code='COMMUNITY_LIKE_COMMENT')
  OR NOT EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='STUDENT_COLLEGE' AND action_code='EVENT_RSVP') THEN
  RAISE EXCEPTION 'C18_109_COLLEGE_STUDENT_COMMUNITY_ACTIONS_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='PARENT_SCHOOL' AND action_code='COMMUNITY_LIKE_COMMENT')
  OR NOT EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='PARENT_SCHOOL' AND action_code='EVENT_RSVP')
  OR EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='PARENT_SCHOOL'
   AND action_code IN('COMMUNITY_POST_DIRECT','COMMUNITY_POST_SUBMIT','COMMUNITY_POST_APPROVE')) THEN
  RAISE EXCEPTION 'C18_109_SCHOOL_PARENT_READ_COMMENT_ONLY_MATRIX_MISMATCH';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='CLASS_TEACHER' AND action_code='COMMUNITY_POST_SUBMIT')
  OR NOT EXISTS(SELECT 1 FROM ref.standard_role_action WHERE role_code='SCHOOL_PRINCIPAL' AND action_code='COMMUNITY_POST_APPROVE') THEN
  RAISE EXCEPTION 'C18_109_STAFF_AND_PRINCIPAL_POST_MATRIX_MISMATCH';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM ref.approval_process WHERE process_code='COMMUNITY_POST')
  OR NOT EXISTS(SELECT 1 FROM ref.approval_chain_step WHERE process_code='COMMUNITY_POST' AND action_code='COMMUNITY_POST_APPROVE') THEN
  RAISE EXCEPTION 'C18_109_EXISTING_POST_APPROVAL_CHAIN_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_post'::regclass
   AND tgname='trg_community_post_word_filter' AND NOT tgisinternal)
  OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.community_comment'::regclass
   AND tgname='trg_community_comment_word_filter' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C18_109_WORD_FILTER_QUEUE_HOOK_MISSING';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.community_post_attachment'::regclass
   AND contype='f' AND confrelid='app.file_object'::regclass) THEN
  RAISE EXCEPTION 'C18_109_FILE_OBJECT_LINK_MISSING';
 END IF;
 RAISE NOTICE 'C18_109 contract checks passed';
END $$;
