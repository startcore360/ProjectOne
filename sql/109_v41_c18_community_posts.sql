-- C18 / 109. Community posts, scoped audiences, consent and moderation foundation.
-- Additive only: reuses existing action codes, file_object scanner state and approval engine.
BEGIN;

-- Extend the existing legacy post record; do not create a second community_post table.
ALTER TABLE app.community_post
 ADD COLUMN community_post_id uuid,
 ADD COLUMN post_text text NOT NULL DEFAULT '',
 ADD COLUMN audience_kind text,
 ADD COLUMN audience_target_id uuid,
 ADD COLUMN submitted_at timestamptz,
 ADD COLUMN approved_by_user_id uuid,
 ADD COLUMN approved_at timestamptz,
 ADD COLUMN approval_reason text,
 ADD COLUMN is_pinned boolean NOT NULL DEFAULT false,
 ADD COLUMN pinned_by_user_id uuid,
 ADD COLUMN pinned_at timestamptz,
 ADD COLUMN pin_reason text;
ALTER TABLE app.community_post DISABLE TRIGGER trg_touch;
UPDATE app.community_post SET community_post_id=post_id,post_text=body;
ALTER TABLE app.community_post ENABLE TRIGGER trg_touch;
ALTER TABLE app.community_post ALTER COLUMN community_post_id SET NOT NULL;
ALTER TABLE app.community_post ADD CONSTRAINT uq_community_post_institution UNIQUE(tenant_id,institution_id,community_post_id);
ALTER TABLE app.community_post ADD CONSTRAINT fk_community_post_approver
 FOREIGN KEY(tenant_id,approved_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT;
ALTER TABLE app.community_post ADD CONSTRAINT fk_community_post_pinner
 FOREIGN KEY(tenant_id,pinned_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT;
ALTER TABLE app.community_post ADD CONSTRAINT ck_community_post_text CHECK(char_length(post_text) BETWEEN 1 AND 5000);
ALTER TABLE app.community_post ADD CONSTRAINT ck_community_post_audience CHECK(audience_kind IS NULL OR audience_kind IN('INSTITUTION','CLASS','SECTION','DEPARTMENT','PROGRAM','SEMESTER','STAFF','PARENTS'));
ALTER TABLE app.community_post ADD CONSTRAINT ck_community_post_audience_target
 CHECK((audience_kind IS NULL AND audience_target_id IS NULL)
 OR (audience_kind IS NOT NULL AND audience_kind IN('INSTITUTION','STAFF','PARENTS') AND audience_target_id IS NULL)
 OR (audience_kind IS NOT NULL AND audience_kind NOT IN('INSTITUTION','STAFF','PARENTS') AND audience_target_id IS NOT NULL));
ALTER TABLE app.community_post ADD CONSTRAINT ck_community_post_approval_pair
 CHECK((approved_by_user_id IS NULL)=(approved_at IS NULL));
ALTER TABLE app.community_post ADD CONSTRAINT ck_community_post_approver_not_author
 CHECK(approved_by_user_id IS NULL OR approved_by_user_id<>author_user_id);
ALTER TABLE app.community_post ADD CONSTRAINT ck_community_post_pin_pair
 CHECK((is_pinned AND pinned_by_user_id IS NOT NULL AND pinned_at IS NOT NULL AND char_length(pin_reason) BETWEEN 1 AND 1000)
 OR (NOT is_pinned AND pinned_by_user_id IS NULL AND pinned_at IS NULL));
CREATE OR REPLACE FUNCTION app.fn_community_post_alias_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='INSERT' THEN
  IF NEW.post_id IS NULL THEN NEW.post_id:=COALESCE(NEW.community_post_id,gen_random_uuid()); END IF;
  IF NEW.community_post_id IS NULL THEN NEW.community_post_id:=NEW.post_id; END IF;
  IF NEW.body IS NULL OR NEW.body='' THEN NEW.body:=NEW.post_text; END IF;
  IF NEW.post_text IS NULL OR NEW.post_text='' THEN NEW.post_text:=NEW.body; END IF;
 ELSE
  IF NEW.community_post_id IS NULL THEN NEW.community_post_id:=NEW.post_id; END IF;
  IF NEW.post_id IS NULL THEN NEW.post_id:=NEW.community_post_id; END IF;
  IF NEW.post_text IS DISTINCT FROM OLD.post_text THEN NEW.body:=NEW.post_text;
  ELSIF NEW.body IS DISTINCT FROM OLD.body THEN NEW.post_text:=NEW.body; END IF;
 END IF;
 IF NEW.post_id IS DISTINCT FROM NEW.community_post_id THEN
  RAISE EXCEPTION 'COMMUNITY_POST_ID_MISMATCH: post identifiers must remain aligned' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_post_alias_guard BEFORE INSERT OR UPDATE ON app.community_post
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_post_alias_guard();
CREATE INDEX ix_community_post_feed ON app.community_post(tenant_id,institution_id,status,audience_kind,audience_target_id,published_at DESC);
CREATE INDEX ix_community_post_author ON app.community_post(tenant_id,author_user_id,created_at DESC);

CREATE TABLE app.community_post_attachment (
 tenant_id uuid NOT NULL, community_post_attachment_id uuid NOT NULL, community_post_id uuid NOT NULL, institution_id uuid NOT NULL,
 file_id uuid NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,community_post_attachment_id),
 CONSTRAINT uq_community_post_file UNIQUE(tenant_id,community_post_id,file_id),
 FOREIGN KEY(tenant_id,institution_id,community_post_id) REFERENCES app.community_post(tenant_id,institution_id,community_post_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,file_id) REFERENCES app.file_object(tenant_id,file_id) ON DELETE RESTRICT
);
CREATE INDEX ix_community_post_attachment_post ON app.community_post_attachment(tenant_id,community_post_id);

-- Consent is an append-only event stream. A later WITHDRAWN event supersedes an earlier GRANTED event.
CREATE TABLE app.community_photo_consent_event (
 tenant_id uuid NOT NULL, consent_event_id uuid NOT NULL, institution_id uuid NOT NULL,
 student_profile_id uuid NOT NULL, consent_giver_user_id uuid NOT NULL,
 consent_status text NOT NULL, consent_scope text NOT NULL DEFAULT 'COMMUNITY',
 recorded_at timestamptz NOT NULL DEFAULT now(), recorded_by_user_id uuid NOT NULL,
 reason text,
 PRIMARY KEY(tenant_id,consent_event_id),
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,student_profile_id) REFERENCES app.student_profile(tenant_id,student_profile_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,consent_giver_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,recorded_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(consent_status IN('GRANTED','WITHDRAWN')),
 CHECK(consent_scope IN('COMMUNITY','EVENT_GALLERY','ALL_PHOTOS')),
 CHECK(reason IS NULL OR char_length(reason) BETWEEN 1 AND 1000)
);
CREATE INDEX ix_community_consent_latest ON app.community_photo_consent_event(tenant_id,student_profile_id,consent_scope,recorded_at DESC);
CREATE TRIGGER trg_community_photo_consent_append_only BEFORE UPDATE OR DELETE ON app.community_photo_consent_event
 FOR EACH ROW EXECUTE FUNCTION app.fn_append_only();

CREATE TABLE app.community_post_student_tag (
 tenant_id uuid NOT NULL, community_post_student_tag_id uuid NOT NULL, community_post_id uuid NOT NULL, institution_id uuid NOT NULL,
 student_profile_id uuid NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,community_post_student_tag_id),
 UNIQUE(tenant_id,community_post_id,student_profile_id),
 FOREIGN KEY(tenant_id,institution_id,community_post_id) REFERENCES app.community_post(tenant_id,institution_id,community_post_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,student_profile_id) REFERENCES app.student_profile(tenant_id,student_profile_id) ON DELETE RESTRICT
);

CREATE TABLE app.community_post_reaction (
 tenant_id uuid NOT NULL, community_post_reaction_id uuid NOT NULL, community_post_id uuid NOT NULL, institution_id uuid NOT NULL,
 user_id uuid NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,community_post_reaction_id), UNIQUE(tenant_id,community_post_id,user_id),
 FOREIGN KEY(tenant_id,institution_id,community_post_id) REFERENCES app.community_post(tenant_id,institution_id,community_post_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT
);

CREATE TABLE app.community_comment (
 tenant_id uuid NOT NULL, community_comment_id uuid NOT NULL, community_post_id uuid NOT NULL, institution_id uuid NOT NULL,
 author_user_id uuid NOT NULL, comment_text text NOT NULL, status text NOT NULL DEFAULT 'VISIBLE',
 hidden_by_user_id uuid, hidden_at timestamptz, hide_reason text, moderation_reason text,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1,
 PRIMARY KEY(tenant_id,community_comment_id),
 UNIQUE(tenant_id,institution_id,community_comment_id),
 FOREIGN KEY(tenant_id,institution_id,community_post_id) REFERENCES app.community_post(tenant_id,institution_id,community_post_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,author_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,hidden_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(char_length(comment_text) BETWEEN 1 AND 3000),
 CHECK(status IN('VISIBLE','HIDDEN')),
 CHECK((status='HIDDEN' AND hidden_by_user_id IS NOT NULL AND hidden_at IS NOT NULL AND hide_reason IS NOT NULL) OR (status='VISIBLE' AND hidden_by_user_id IS NULL AND hidden_at IS NULL AND hide_reason IS NULL)),
 CHECK(hide_reason IS NULL OR char_length(hide_reason) BETWEEN 1 AND 1000),
 CHECK(row_version>=1)
);
CREATE INDEX ix_community_comment_post ON app.community_comment(tenant_id,community_post_id,created_at);

CREATE TABLE app.community_post_report (
 tenant_id uuid NOT NULL, community_post_report_id uuid NOT NULL, community_post_id uuid NOT NULL, institution_id uuid NOT NULL,
 reported_by_user_id uuid NOT NULL, report_reason text NOT NULL, status text NOT NULL DEFAULT 'OPEN',
 outcome_reason text, resolved_by_user_id uuid, resolved_at timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,community_post_report_id),
 FOREIGN KEY(tenant_id,institution_id,community_post_id) REFERENCES app.community_post(tenant_id,institution_id,community_post_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,reported_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,resolved_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(char_length(report_reason) BETWEEN 1 AND 1000),
 CHECK(status IN('OPEN','ACTIONED','DISMISSED')),
 CHECK((status='OPEN' AND resolved_by_user_id IS NULL AND resolved_at IS NULL) OR (status<>'OPEN' AND resolved_by_user_id IS NOT NULL AND resolved_at IS NOT NULL)),
 CHECK(outcome_reason IS NULL OR char_length(outcome_reason) BETWEEN 1 AND 1000),
 CHECK(status='OPEN' OR outcome_reason IS NOT NULL)
);

CREATE TABLE app.community_comment_report (
 tenant_id uuid NOT NULL, community_comment_report_id uuid NOT NULL, institution_id uuid NOT NULL,
 community_comment_id uuid NOT NULL, reported_by_user_id uuid NOT NULL, report_reason text NOT NULL,
 status text NOT NULL DEFAULT 'OPEN', outcome_reason text, resolved_by_user_id uuid, resolved_at timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,community_comment_report_id),
 FOREIGN KEY(tenant_id,institution_id,community_comment_id) REFERENCES app.community_comment(tenant_id,institution_id,community_comment_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,reported_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,resolved_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(char_length(report_reason) BETWEEN 1 AND 1000),
 CHECK(status IN('OPEN','ACTIONED','DISMISSED')),
 CHECK((status='OPEN' AND resolved_by_user_id IS NULL AND resolved_at IS NULL) OR (status<>'OPEN' AND resolved_by_user_id IS NOT NULL AND resolved_at IS NOT NULL)),
 CHECK(outcome_reason IS NULL OR char_length(outcome_reason) BETWEEN 1 AND 1000),
 CHECK(status='OPEN' OR outcome_reason IS NOT NULL)
);

CREATE TABLE app.community_word_filter (
 tenant_id uuid NOT NULL, institution_id uuid NOT NULL, word_filter_id uuid NOT NULL,
 match_text text NOT NULL, is_active boolean NOT NULL DEFAULT true, created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,word_filter_id), UNIQUE(tenant_id,institution_id,match_text),
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CHECK(char_length(match_text) BETWEEN 2 AND 100)
);

CREATE TABLE app.community_moderation_log (
 tenant_id uuid NOT NULL, moderation_log_id uuid NOT NULL, institution_id uuid NOT NULL,
 object_type text NOT NULL, object_id uuid NOT NULL, outcome text NOT NULL,
 actor_user_id uuid NOT NULL, reason text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,moderation_log_id),
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,actor_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(object_type IN('POST','COMMENT','REPORT','EVENT')),
 CHECK(outcome IN('FLAGGED','HIDDEN','UNHIDDEN','REJECTED','REPORT_ACTIONED','REPORT_DISMISSED','PINNED','UNPINNED')),
 CHECK(char_length(reason) BETWEEN 1 AND 1000)
);
CREATE TRIGGER trg_community_moderation_log_append_only BEFORE UPDATE OR DELETE ON app.community_moderation_log
 FOR EACH ROW EXECUTE FUNCTION app.fn_append_only();

CREATE TABLE app.community_moderation_queue (
 tenant_id uuid NOT NULL, moderation_queue_id uuid NOT NULL, institution_id uuid NOT NULL,
 object_type text NOT NULL, object_id uuid NOT NULL, flag_reason text NOT NULL,
 status text NOT NULL DEFAULT 'OPEN', created_at timestamptz NOT NULL DEFAULT now(),
 resolved_at timestamptz, resolved_by_user_id uuid, outcome_reason text,
 PRIMARY KEY(tenant_id,moderation_queue_id),
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,resolved_by_user_id) REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CHECK(object_type IN('POST','COMMENT')),
 CHECK(status IN('OPEN','RESOLVED')),
 CHECK(char_length(flag_reason) BETWEEN 1 AND 1000),
 CHECK((status='OPEN')=(resolved_at IS NULL AND resolved_by_user_id IS NULL)),
 CHECK(outcome_reason IS NULL OR char_length(outcome_reason) BETWEEN 1 AND 1000)
);
CREATE INDEX ix_community_moderation_queue ON app.community_moderation_queue(tenant_id,institution_id,status,created_at);

CREATE OR REPLACE FUNCTION app.fn_community_has_photo_consent(p_tenant uuid,p_institution uuid,p_student uuid,p_scope text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=app,pg_temp AS $$
 SELECT COALESCE(
  (SELECT consent_status='GRANTED' FROM app.community_photo_consent_event
   WHERE tenant_id=p_tenant AND institution_id=p_institution AND student_profile_id=p_student
    AND consent_scope=p_scope ORDER BY recorded_at DESC,consent_event_id DESC LIMIT 1),
  (SELECT consent_status='GRANTED' FROM app.community_photo_consent_event
   WHERE tenant_id=p_tenant AND institution_id=p_institution AND student_profile_id=p_student
    AND consent_scope='ALL_PHOTOS' ORDER BY recorded_at DESC,consent_event_id DESC LIMIT 1),
  false)
$$;
REVOKE ALL ON FUNCTION app.fn_community_has_photo_consent(uuid,uuid,uuid,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_community_has_photo_consent(uuid,uuid,uuid,text) TO edu_app,edu_report;

CREATE OR REPLACE FUNCTION app.fn_community_photo_consent_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_linked boolean; v_institution uuid;
BEGIN
 SELECT institution_id INTO v_institution FROM app.student_profile
  WHERE tenant_id=NEW.tenant_id AND student_profile_id=NEW.student_profile_id;
 IF v_institution IS DISTINCT FROM NEW.institution_id THEN
  RAISE EXCEPTION 'CHILD_PHOTO_CONSENT_INSTITUTION_MISMATCH' USING ERRCODE='23514';
 END IF;
 SELECT EXISTS(SELECT 1 FROM app.student_guardian_link l
  JOIN app.guardian_profile g ON g.tenant_id=l.tenant_id AND g.guardian_profile_id=l.guardian_profile_id
  WHERE l.tenant_id=NEW.tenant_id AND l.student_profile_id=NEW.student_profile_id
   AND l.status='ACTIVE' AND g.user_account_id=NEW.consent_giver_user_id) INTO v_linked;
 IF NOT v_linked AND NEW.consent_status='WITHDRAWN' THEN
  SELECT EXISTS(SELECT 1 FROM app.community_photo_consent_event old
   WHERE old.tenant_id=NEW.tenant_id AND old.institution_id=NEW.institution_id
    AND old.student_profile_id=NEW.student_profile_id AND old.consent_giver_user_id=NEW.consent_giver_user_id
    AND old.consent_scope=NEW.consent_scope AND old.consent_status='GRANTED') INTO v_linked;
 END IF;
 IF NOT v_linked THEN
  RAISE EXCEPTION 'GUARDIAN_CONSENT_AUTHORITY_REQUIRED: consent was not recorded because the account is not the linked guardian. Next: ask a linked guardian to grant or withdraw their own consent. Contact your institution Admin if the guardian link is incorrect'
   USING ERRCODE='42501';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_photo_consent_guard BEFORE INSERT ON app.community_photo_consent_event
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_photo_consent_guard();

CREATE OR REPLACE FUNCTION app.fn_community_tag_consent_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_tenant uuid; v_post uuid; v_institution uuid; v_kind text;
BEGIN
 SELECT p.tenant_id,p.community_post_id,p.institution_id,p.audience_kind
  INTO v_tenant,v_post,v_institution,v_kind FROM app.community_post p
  WHERE p.tenant_id=NEW.tenant_id AND p.community_post_id=NEW.community_post_id;
 IF NOT FOUND THEN RAISE EXCEPTION 'COMMUNITY_POST_NOT_FOUND' USING ERRCODE='23503'; END IF;
 IF NOT app.fn_community_has_photo_consent(v_tenant,v_institution,NEW.student_profile_id,'COMMUNITY') THEN
  RAISE EXCEPTION 'CHILD_PHOTO_CONSENT_REQUIRED: the student photo tag was blocked because current guardian consent is missing. Next: ask a linked guardian to grant consent or remove the tag. Contact your institution Admin if the guardian link is incorrect'
   USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_tag_consent_guard BEFORE INSERT OR UPDATE ON app.community_post_student_tag
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_tag_consent_guard();

CREATE OR REPLACE FUNCTION app.fn_community_scan_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_scan text; v_status text; v_institution uuid; v_purpose text;
BEGIN
 SELECT scan_status,status,institution_id,purpose INTO v_scan,v_status,v_institution,v_purpose FROM app.file_object
  WHERE tenant_id=NEW.tenant_id AND file_id=NEW.file_id;
 IF v_scan IS DISTINCT FROM 'CLEAN' OR v_status IS DISTINCT FROM 'ACTIVE' OR v_institution IS DISTINCT FROM NEW.institution_id OR v_purpose IS DISTINCT FROM 'COMMUNITY_MEDIA' THEN
  RAISE EXCEPTION 'COMMUNITY_FILE_SCAN_PENDING: the attachment is hidden because its file scan is not CLEAN. Next: wait for the scanner to complete and retry. Contact your institution Admin if the scan remains pending'
   USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_attachment_scan_guard BEFORE INSERT OR UPDATE ON app.community_post_attachment
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_scan_guard();

CREATE OR REPLACE FUNCTION app.fn_community_public_student_name_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF TG_OP='UPDATE' AND NEW.post_text IS NOT DISTINCT FROM OLD.post_text
  AND NEW.status IS NOT DISTINCT FROM OLD.status AND NEW.audience_kind IS NOT DISTINCT FROM OLD.audience_kind THEN RETURN NEW; END IF;
 IF NEW.status='PUBLISHED' AND NEW.audience_kind='INSTITUTION' AND EXISTS(
  SELECT 1 FROM app.student_profile s WHERE s.tenant_id=NEW.tenant_id
   AND s.institution_id=NEW.institution_id AND s.status='ACTIVE'
   AND position(lower(s.full_name) in lower(NEW.post_text))>0
 ) THEN
  RAISE EXCEPTION 'PUBLIC_STUDENT_NAME_PROHIBITED: the institution-wide post was not published because it contains an active student's full name. Next: remove the name or narrow the audience to an approved class/section. Contact your institution Admin if the restriction appears incorrect's full name. Next: remove the student's full name and resubmit. Contact your institution Admin if you need help'
   USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_public_student_name_guard BEFORE INSERT OR UPDATE
 ON app.community_post FOR EACH ROW EXECUTE FUNCTION app.fn_community_public_student_name_guard();

CREATE OR REPLACE FUNCTION app.fn_community_comment_moderation_log()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status IS DISTINCT FROM OLD.status THEN
  IF NEW.moderation_reason IS NULL OR char_length(btrim(NEW.moderation_reason))=0 THEN
   RAISE EXCEPTION 'COMMUNITY_MODERATION_REASON_REQUIRED: the visibility change was not saved because a moderation reason is missing. Next: enter a reason and retry. Contact your institution Admin if moderation access is incorrect' USING ERRCODE='23514';
  END IF;
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,'COMMENT',NEW.community_comment_id,
   CASE WHEN NEW.status='HIDDEN' THEN 'HIDDEN' ELSE 'UNHIDDEN' END,NEW.updated_by,NEW.moderation_reason);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_comment_moderation_log AFTER UPDATE OF status ON app.community_comment
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_comment_moderation_log();

CREATE OR REPLACE FUNCTION app.fn_community_post_moderation_log()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status='REJECTED' THEN
  IF NEW.approval_reason IS NULL OR NEW.approved_by_user_id IS NULL THEN
   RAISE EXCEPTION 'COMMUNITY_REJECTION_REASON_REQUIRED: the post was not rejected because an approval reason is missing. Next: enter the rejection reason in the approval inbox. Contact your institution Admin if the request cannot be updated' USING ERRCODE='23514';
  END IF;
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,'POST',NEW.community_post_id,'REJECTED',NEW.approved_by_user_id,NEW.approval_reason);
 END IF;
 IF NEW.is_pinned IS DISTINCT FROM OLD.is_pinned THEN
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,'POST',NEW.community_post_id,
   CASE WHEN NEW.is_pinned THEN 'PINNED' ELSE 'UNPINNED' END,
   COALESCE(NEW.pinned_by_user_id,NEW.updated_by),COALESCE(NEW.pin_reason,'Post pin state changed'));
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_post_moderation_log AFTER UPDATE OF status,is_pinned ON app.community_post
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_post_moderation_log();

CREATE OR REPLACE FUNCTION app.fn_community_report_moderation_log()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status IN('ACTIONED','DISMISSED') THEN
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,'REPORT',NEW.community_post_report_id,
   CASE WHEN NEW.status='ACTIONED' THEN 'REPORT_ACTIONED' ELSE 'REPORT_DISMISSED' END,
   NEW.resolved_by_user_id,NEW.outcome_reason);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_report_moderation_log AFTER UPDATE OF status ON app.community_post_report
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_report_moderation_log();
CREATE OR REPLACE FUNCTION app.fn_community_comment_report_moderation_log()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status IN('ACTIONED','DISMISSED') THEN
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),NEW.institution_id,'REPORT',NEW.community_comment_report_id,
   CASE WHEN NEW.status='ACTIONED' THEN 'REPORT_ACTIONED' ELSE 'REPORT_DISMISSED' END,
   NEW.resolved_by_user_id,NEW.outcome_reason);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_comment_report_moderation_log AFTER UPDATE OF status ON app.community_comment_report
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_comment_report_moderation_log();

CREATE OR REPLACE FUNCTION app.fn_community_resolve_comment_queue()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status='HIDDEN' AND NEW.status IS DISTINCT FROM OLD.status THEN
  UPDATE app.community_moderation_queue
   SET status='RESOLVED',resolved_at=now(),resolved_by_user_id=NEW.updated_by,
       outcome_reason=NEW.moderation_reason
   WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id
    AND object_type='COMMENT' AND object_id=NEW.community_comment_id AND status='OPEN';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_resolve_comment_queue AFTER UPDATE OF status ON app.community_comment
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_resolve_comment_queue();

CREATE OR REPLACE FUNCTION app.fn_community_resolve_post_queue()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status='REJECTED' AND NEW.status IS DISTINCT FROM OLD.status THEN
  UPDATE app.community_moderation_queue
   SET status='RESOLVED',resolved_at=now(),resolved_by_user_id=NEW.approved_by_user_id,
       outcome_reason=NEW.approval_reason
   WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id
    AND object_type='POST' AND object_id=NEW.community_post_id AND status='OPEN';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_resolve_post_queue AFTER UPDATE OF status ON app.community_post
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_resolve_post_queue();

CREATE OR REPLACE FUNCTION app.fn_community_public_student_name_comment_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $
DECLARE v_audience_kind text;
BEGIN
 IF TG_OP='UPDATE' AND NEW.comment_text IS NOT DISTINCT FROM OLD.comment_text AND NEW.status IS NOT DISTINCT FROM OLD.status THEN RETURN NEW; END IF;
 IF NEW.status='HIDDEN' THEN RETURN NEW; END IF;
 SELECT audience_kind INTO v_audience_kind FROM app.community_post
  WHERE tenant_id=NEW.tenant_id AND community_post_id=NEW.community_post_id;
 IF v_audience_kind='INSTITUTION' AND EXISTS(
  SELECT 1 FROM app.student_profile s WHERE s.tenant_id=NEW.tenant_id
   AND s.institution_id=NEW.institution_id AND s.status='ACTIVE'
   AND position(lower(s.full_name) in lower(NEW.comment_text))>0
 ) THEN
  RAISE EXCEPTION 'PUBLIC_STUDENT_NAME_PROHIBITED: the comment was not posted because it includes an active student full name on an institution-wide post. Next: remove the name or contact your School Admin for guidance'
   USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $;
CREATE TRIGGER trg_community_public_student_name_comment_guard BEFORE INSERT OR UPDATE
 ON app.community_comment FOR EACH ROW EXECUTE FUNCTION app.fn_community_public_student_name_comment_guard();

CREATE OR REPLACE FUNCTION app.fn_community_comment_rate_limit()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_count integer;
BEGIN
 PERFORM pg_advisory_xact_lock(hashtextextended(NEW.tenant_id::text||':'||NEW.author_user_id::text,0));
 SELECT count(*) INTO v_count FROM app.community_comment
  WHERE tenant_id=NEW.tenant_id AND author_user_id=NEW.author_user_id
   AND created_at>now()-interval '1 minute';
 IF v_count>=10 THEN
  RAISE EXCEPTION 'COMMUNITY_COMMENT_RATE_LIMIT: the comment was not added because the per-person posting limit was reached. Next: wait one minute and retry. Contact your institution Admin if the limit appears incorrect' USING ERRCODE='P0001';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_comment_rate_limit BEFORE INSERT ON app.community_comment
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_comment_rate_limit();

CREATE OR REPLACE FUNCTION app.fn_community_flag_text()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_institution uuid; v_text text; v_id uuid; v_type text; v_word text;
BEGIN
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='community_post' AND NEW.post_text IS NOT DISTINCT FROM OLD.post_text THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='community_comment' AND NEW.comment_text IS NOT DISTINCT FROM OLD.comment_text THEN RETURN NEW; END IF;
 IF TG_TABLE_NAME='community_post' THEN
  v_institution:=NEW.institution_id; v_text:=NEW.post_text; v_id:=NEW.community_post_id; v_type:='POST';
 ELSE
  SELECT institution_id INTO v_institution FROM app.community_post
   WHERE tenant_id=NEW.tenant_id AND community_post_id=NEW.community_post_id;
  v_text:=NEW.comment_text; v_id:=NEW.community_comment_id; v_type:='COMMENT';
 END IF;
 SELECT match_text INTO v_word FROM app.community_word_filter
  WHERE tenant_id=NEW.tenant_id AND institution_id=v_institution AND is_active
   AND position(lower(match_text) in lower(v_text))>0 LIMIT 1;
 IF v_word IS NOT NULL THEN
  INSERT INTO app.community_moderation_queue(tenant_id,moderation_queue_id,institution_id,object_type,object_id,flag_reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),v_institution,v_type,v_id,'Configured language filter match');
  INSERT INTO app.community_moderation_log(tenant_id,moderation_log_id,institution_id,object_type,object_id,outcome,actor_user_id,reason)
  VALUES(NEW.tenant_id,gen_random_uuid(),v_institution,v_type,v_id,'FLAGGED',NEW.updated_by,'Configured language filter match');
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_community_post_word_filter AFTER INSERT OR UPDATE ON app.community_post
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_flag_text();
CREATE TRIGGER trg_community_comment_word_filter AFTER INSERT OR UPDATE OF comment_text ON app.community_comment
 FOR EACH ROW EXECUTE FUNCTION app.fn_community_flag_text();

-- The school-wide public-text safeguard is deliberately conservative: tagged students are not
-- named in the feed; full-name detection is performed by the service before publication.
COMMENT ON TABLE app.community_photo_consent_event IS 'Append-only guardian photo-consent events; latest event governs visibility. Withdrawal is a new event, never an update.';
COMMENT ON TABLE app.community_post_student_tag IS 'Student photo tags are blocked unless current COMMUNITY consent is recorded.';
COMMENT ON TABLE app.community_moderation_log IS 'Append-only record of every moderation outcome; source content is retained.';

DO $$
DECLARE t text;
BEGIN
 FOREACH t IN ARRAY ARRAY['community_post_attachment','community_photo_consent_event',
  'community_post_student_tag','community_post_reaction','community_comment','community_post_report','community_comment_report',
  'community_word_filter','community_moderation_log','community_moderation_queue'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
 END LOOP;
END $$;
GRANT SELECT,INSERT,UPDATE ON app.community_post TO edu_app;
GRANT SELECT,INSERT ON app.community_post_attachment,app.community_photo_consent_event,app.community_post_student_tag,app.community_post_reaction TO edu_app;
GRANT SELECT,INSERT,UPDATE ON app.community_comment,app.community_post_report,app.community_comment_report,app.community_word_filter,app.community_moderation_queue TO edu_app;
GRANT SELECT,INSERT ON app.community_moderation_log TO edu_app;
GRANT SELECT ON app.community_post,app.community_post_attachment,app.community_photo_consent_event,
 app.community_post_student_tag,app.community_post_reaction,app.community_comment,
 app.community_post_report,app.community_comment_report,app.community_word_filter,app.community_moderation_log,
 app.community_moderation_queue TO edu_report;

COMMIT;
