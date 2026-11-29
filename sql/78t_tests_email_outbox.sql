BEGIN;
INSERT INTO app.tenant_local (tenant_id,tenant_type) VALUES ('c7800000-0000-0000-0000-00000000a000','STANDALONE_COLLEGE');
INSERT INTO app.user_account (tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by)
VALUES ('c7800000-0000-0000-0000-00000000a000','c7800000-0000-0000-0000-00000000a101','STAFF','C1 Outbox Test Admin','c1-outbox-admin@example.test','ACTIVE','c7800000-0000-0000-0000-00000000a101','c7800000-0000-0000-0000-00000000a101');
INSERT INTO app.email_outbox (tenant_id,email_outbox_id,to_address,template_name,payload_json,status,attempts,created_by,updated_by)
VALUES ('c7800000-0000-0000-0000-00000000a000','c7800000-0000-0000-0000-00000000a201','new-user@example.test','WELCOME_NEW_USER','{"displayName":"New User","institutionName":"Test College","message":"Your Admin will share your sign-in details."}','PENDING',0,'c7800000-0000-0000-0000-00000000a101','c7800000-0000-0000-0000-00000000a101');
SET LOCAL ROLE edu_app;SELECT set_config('app.tenant_id','c7800000-0000-0000-0000-00000000a000',true);
DO $test$
DECLARE v_payload text;v_claimed uuid;
BEGIN
 SELECT payload_json INTO v_payload FROM app.email_outbox WHERE email_outbox_id='c7800000-0000-0000-0000-00000000a201';
 IF v_payload ~* '"(password|temporaryPassword|temporary_password|tempPassword)"[[:space:]]*:' THEN RAISE EXCEPTION 'EMAIL_OUTBOX_CONTAINS_PASSWORD_FIELD';END IF;
 SELECT email_outbox_id INTO v_claimed FROM app.email_outbox WHERE status='PENDING' AND next_attempt_at<=now() ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED;
 IF v_claimed IS DISTINCT FROM 'c7800000-0000-0000-0000-00000000a201'::uuid THEN RAISE EXCEPTION 'EMAIL_OUTBOX_SKIP_LOCKED_CLAIM_FAILED';END IF;
 PERFORM set_config('app.tenant_id','c7800000-0000-0000-0000-00000000afff',true);
 IF (SELECT count(*) FROM app.email_outbox)<>0 THEN RAISE EXCEPTION 'EMAIL_OUTBOX_TENANT_ISOLATION_FAILED';END IF;
END $test$;
RESET ROLE;ROLLBACK;
