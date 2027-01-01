-- 177: two trigger functions shared by several tables no longer read a column the other table does not have.
-- WHAT: app.fn_community_flag_text (109) and app.fn_payroll_line_lock_guard (89) check the table in an outer IF and
--       read that table's columns only inside it. Rules, error texts and rights are unchanged.
-- WHY:  PL/pgSQL looks up every NEW/OLD column of a condition, even when an earlier part of it is already false.
--       So every community post and comment failed with 'record "new" has no field ...', and so did every payroll adjustment.
-- NOTE: the word filter could never finish before, so matching posts and comments reach the moderation queue from now on.
-- SAFE: CREATE OR REPLACE keeps the owner, grants and triggers. No table or row changes.
-- Idempotent. Rollback: 177r_v41_shared_trigger_fixes_rollback.sql.
BEGIN;

CREATE OR REPLACE FUNCTION app.fn_community_flag_text()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
DECLARE v_institution uuid; v_text text; v_id uuid; v_type text; v_word text;
BEGIN
 -- Keep the table check outside: never join it with AND to a column of only one table.
 IF TG_TABLE_NAME='community_post' THEN
  IF TG_OP='UPDATE' AND NEW.post_text IS NOT DISTINCT FROM OLD.post_text THEN RETURN NEW; END IF;
  v_institution:=NEW.institution_id; v_text:=NEW.post_text; v_id:=NEW.community_post_id; v_type:='POST';
 ELSE
  IF TG_OP='UPDATE' AND NEW.comment_text IS NOT DISTINCT FROM OLD.comment_text THEN RETURN NEW; END IF;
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

CREATE OR REPLACE FUNCTION app.fn_payroll_line_lock_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_tenant uuid; v_run uuid; v_line uuid; v_status text;
BEGIN
 IF TG_OP='DELETE' THEN
   v_tenant:=OLD.tenant_id;
   IF TG_TABLE_NAME='payroll_adjustment' THEN v_line:=OLD.payroll_line_id; ELSE v_run:=OLD.payroll_run_id; END IF;
 ELSE
   v_tenant:=NEW.tenant_id;
   IF TG_TABLE_NAME='payroll_adjustment' THEN v_line:=NEW.payroll_line_id; ELSE v_run:=NEW.payroll_run_id; END IF;
 END IF;
 -- Keep the table check outside: never join it with AND to a column of only one table.
 IF TG_OP='UPDATE' THEN
   IF TG_TABLE_NAME='payroll_line' THEN
     IF NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
       OR NEW.institution_id IS DISTINCT FROM OLD.institution_id
       OR NEW.payroll_run_id IS DISTINCT FROM OLD.payroll_run_id
       OR NEW.staff_profile_id IS DISTINCT FROM OLD.staff_profile_id THEN
       RAISE EXCEPTION 'PAYROLL_LINE_IDENTITY_IMMUTABLE: A payroll line cannot be moved to another staff member or month.' USING ERRCODE='23514';
     END IF;
   ELSIF TG_TABLE_NAME='payroll_adjustment' THEN
     IF NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
       OR NEW.institution_id IS DISTINCT FROM OLD.institution_id
       OR NEW.payroll_line_id IS DISTINCT FROM OLD.payroll_line_id THEN
       RAISE EXCEPTION 'PAYROLL_ADJUSTMENT_IDENTITY_IMMUTABLE: An adjustment cannot be moved to another staff line.' USING ERRCODE='23514';
     END IF;
   END IF;
 END IF;
 IF v_line IS NOT NULL THEN
   SELECT payroll_run_id INTO v_run FROM app.payroll_line WHERE tenant_id=v_tenant AND payroll_line_id=v_line;
 END IF;
 SELECT status INTO v_status FROM app.payroll_run WHERE tenant_id=v_tenant AND payroll_run_id=v_run;
 IF v_status IS NULL THEN RAISE EXCEPTION 'PAYROLL_RUN_REQUIRED: Payroll run is unavailable.' USING ERRCODE='23503'; END IF;
 IF v_status<>'DRAFT' THEN
   RAISE EXCEPTION 'PAYROLL_MONTH_LOCKED: This payroll has been submitted; an approved unlock must return it to draft before any line or adjustment can change.' USING ERRCODE='23514';
 END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
END $$;

COMMIT;
