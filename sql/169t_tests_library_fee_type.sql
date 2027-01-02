-- Tests for 169: LIBRARY is allowed, every older type still is, anything else is refused. Leaves no rows behind.
BEGIN;
DO $tests$
DECLARE
    v_tenant uuid := gen_random_uuid();
    v_actor  uuid := gen_random_uuid();
    v_type   text;
BEGIN
    PERFORM set_config('app.tenant_id', v_tenant::text, true);
    PERFORM set_config('app.institution_scope', 'ALL', true);
    INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (v_tenant, 'STANDALONE_SCHOOL');
    FOREACH v_type IN ARRAY ARRAY['ACADEMIC', 'HOSTEL', 'MESS', 'TRANSPORT', 'APPLICATION', 'OTHER', 'LIBRARY'] LOOP
        BEGIN
            INSERT INTO app.fee_head (tenant_id, fee_head_id, fee_head_code, fee_head_name, category, created_by, updated_by)
            VALUES (v_tenant, gen_random_uuid(), 'T169_' || v_type, 'T169 ' || v_type, v_type, v_actor, v_actor);
        EXCEPTION WHEN check_violation THEN
            RAISE EXCEPTION '169-01 FAIL fee head type % must be allowed', v_type;
        END;
    END LOOP;
    BEGIN
        INSERT INTO app.fee_head (tenant_id, fee_head_id, fee_head_code, fee_head_name, category, created_by, updated_by)
        VALUES (v_tenant, gen_random_uuid(), 'T169_BAD', 'T169 bad', 'BOOKS', v_actor, v_actor);
        RAISE EXCEPTION '169-02 FAIL an unknown fee head type must be refused';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    -- The application reverses a charge without locking the ledger, because it must never have this right.
    IF has_any_column_privilege('edu_app', 'app.ledger_entry', 'UPDATE')
       OR has_table_privilege('edu_app', 'app.ledger_entry', 'DELETE') THEN
        RAISE EXCEPTION '169-03 FAIL the ledger must stay append-only for the application role';
    END IF;
    RAISE NOTICE '169 checks passed';
END $tests$;
ROLLBACK;
