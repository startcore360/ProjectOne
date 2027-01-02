BEGIN;
INSERT INTO app.tenant_local (tenant_id,tenant_type) VALUES ('c7000000-0000-0000-0000-00000000a000','STANDALONE_SCHOOL');
INSERT INTO app.user_account (tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by)
VALUES ('c7000000-0000-0000-0000-00000000a000','c7000000-0000-0000-0000-00000000a101','STAFF','C1 Sheet Test Admin','c1-sheet-admin@example.test','ACTIVE','c7000000-0000-0000-0000-00000000a101','c7000000-0000-0000-0000-00000000a101');
INSERT INTO app.file_object (tenant_id,file_id,purpose,storage_key,original_filename,content_type,size_bytes,sha256,uploaded_by,created_by,updated_by)
VALUES ('c7000000-0000-0000-0000-00000000a000','c7000000-0000-0000-0000-00000000a201','IMPORT_SOURCE','c1/test.csv','test.csv','text/csv',1,repeat('0',64),'c7000000-0000-0000-0000-00000000a101','c7000000-0000-0000-0000-00000000a101','c7000000-0000-0000-0000-00000000a101');
INSERT INTO app.import_job (tenant_id,import_job_id,import_kind,uploaded_by,source_file_id,status,import_mode,total_rows,valid_rows,error_rows,started_at,finished_at,created_by,updated_by)
VALUES ('c7000000-0000-0000-0000-00000000a000','c7000000-0000-0000-0000-00000000a301','USERS','c7000000-0000-0000-0000-00000000a101','c7000000-0000-0000-0000-00000000a201','COMPLETED','GOOD_ROWS_ONLY',1,1,0,now(),now(),'c7000000-0000-0000-0000-00000000a101','c7000000-0000-0000-0000-00000000a101');
INSERT INTO app.import_sign_in_sheet (tenant_id,import_job_id,requesting_user_id,status,expires_at,created_by,updated_by)
VALUES ('c7000000-0000-0000-0000-00000000a000','c7000000-0000-0000-0000-00000000a301','c7000000-0000-0000-0000-00000000a101','AVAILABLE',now()+interval '10 minutes','c7000000-0000-0000-0000-00000000a101','c7000000-0000-0000-0000-00000000a101');
SET LOCAL ROLE edu_app;
SELECT set_config('app.tenant_id','c7000000-0000-0000-0000-00000000a000',true);
DO $test$
DECLARE v_updated integer;
BEGIN
 IF (SELECT count(*) FROM app.import_sign_in_sheet)<>1 THEN RAISE EXCEPTION 'SIGN_IN_SHEET_TENANT_ROW_NOT_VISIBLE'; END IF;
 PERFORM set_config('app.tenant_id','c7000000-0000-0000-0000-00000000afff',true);
 IF (SELECT count(*) FROM app.import_sign_in_sheet)<>0 THEN RAISE EXCEPTION 'SIGN_IN_SHEET_TENANT_ISOLATION_FAILED'; END IF;
 PERFORM set_config('app.tenant_id','c7000000-0000-0000-0000-00000000a000',true);
 UPDATE app.import_sign_in_sheet SET status='DOWNLOADED',downloaded_at=now()
  WHERE tenant_id='c7000000-0000-0000-0000-00000000a000' AND import_job_id='c7000000-0000-0000-0000-00000000a301'
    AND requesting_user_id='c7000000-0000-0000-0000-00000000a101' AND status='AVAILABLE' AND expires_at>now() AND downloaded_at IS NULL;
 GET DIAGNOSTICS v_updated=ROW_COUNT;IF v_updated<>1 THEN RAISE EXCEPTION 'FIRST_SIGN_IN_SHEET_CLAIM_FAILED: %',v_updated;END IF;
 UPDATE app.import_sign_in_sheet SET status='DOWNLOADED',downloaded_at=now()
  WHERE tenant_id='c7000000-0000-0000-0000-00000000a000' AND import_job_id='c7000000-0000-0000-0000-00000000a301'
    AND requesting_user_id='c7000000-0000-0000-0000-00000000a101' AND status='AVAILABLE' AND expires_at>now() AND downloaded_at IS NULL;
 GET DIAGNOSTICS v_updated=ROW_COUNT;IF v_updated<>0 THEN RAISE EXCEPTION 'SECOND_SIGN_IN_SHEET_CLAIM_WAS_NOT_REFUSED: %',v_updated;END IF;
 UPDATE app.import_sign_in_sheet SET status='EXPIRED',downloaded_at=NULL
  WHERE tenant_id='c7000000-0000-0000-0000-00000000a000' AND import_job_id='c7000000-0000-0000-0000-00000000a301'
    AND requesting_user_id='c7000000-0000-0000-0000-00000000a101' AND status='DOWNLOADED';
 GET DIAGNOSTICS v_updated=ROW_COUNT;IF v_updated<>1 THEN RAISE EXCEPTION 'LOST_SIGN_IN_SHEET_WAS_NOT_MARKED_EXPIRED: %',v_updated;END IF;
END $test$;
RESET ROLE;ROLLBACK;
