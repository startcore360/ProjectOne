DO $$
BEGIN
 IF (SELECT count(*) FROM ref.standard_role_action
      WHERE (role_code, action_code) IN (('COLLEGE_ADMIN','STAFF_RECORD_MANAGE'),('UNIVERSITY_ADMIN','STAFF_RECORD_MANAGE'),
        ('COLLEGE_ADMIN','STAFF_DOCUMENT_VERIFY'),('UNIVERSITY_ADMIN','STAFF_DOCUMENT_VERIFY'),
        ('COLLEGE_ADMIN','INSTITUTION_CREATE_DRAFT'),('SCHOOL_ADMIN','INSTITUTION_CREATE_DRAFT'))) <> 6 THEN
   RAISE EXCEPTION 'T116_OWNER_POST_GRANTS_MISSING';
 END IF;
 IF EXISTS (SELECT 1 FROM app.role_definition rd
             JOIN ref.standard_role_action s ON s.role_code = COALESCE(rd.base_standard_role, rd.role_code)
              AND s.action_code IN ('STAFF_RECORD_MANAGE','STAFF_DOCUMENT_VERIFY','INSTITUTION_CREATE_DRAFT')
            WHERE rd.role_origin='STANDARD' AND rd.role_code IN ('COLLEGE_ADMIN','SCHOOL_ADMIN','UNIVERSITY_ADMIN')
              AND NOT EXISTS (SELECT 1 FROM app.role_action ra WHERE ra.tenant_id=rd.tenant_id
                AND ra.role_definition_id=rd.role_definition_id AND ra.action_code=s.action_code)) THEN
   RAISE EXCEPTION 'T116_BACKFILL_INCOMPLETE';
 END IF;
 RAISE NOTICE 'T116 owner post grants: PASS';
END $$;
