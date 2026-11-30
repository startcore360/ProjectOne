-- C16 migration 106 acceptance checks. Written only; run by sql/run_all.sh.
DO $$
DECLARE t text; fn text; fine numeric(12,2); tenant uuid:=gen_random_uuid(); inst uuid:=gen_random_uuid();
BEGIN
 FOREACH t IN ARRAY ARRAY['communication_opt_out','library_member_fine_policy','library_fine_waiver'] LOOP
  IF to_regclass('app.'||t) IS NULL THEN RAISE EXCEPTION 'C16-106 missing app.%',t; END IF;
  IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid=to_regclass('app.'||t)) THEN
   RAISE EXCEPTION 'C16-106 RLS/FORCE RLS missing on app.%',t;
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_tenant')
   OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_institution' AND permissive='RESTRICTIVE') THEN
   RAISE EXCEPTION 'C16-106 tenant/institution isolation policies missing on app.%',t;
  END IF;
 END LOOP;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='notice_bulletin' AND column_name='approval_required')
 OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='notice_bulletin' AND column_name='audience_kind') THEN
  RAISE EXCEPTION 'C16-106 notice audience and approval columns missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.notice_bulletin'::regclass AND conname='ck_notice_audience_kind') THEN
  RAISE EXCEPTION 'C16-106 supported notice audience constraint missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.notice_bulletin'::regclass
  AND conname='ck_notice_audience_kind' AND pg_get_constraintdef(oid) LIKE '%PARENTS%'
  AND pg_get_constraintdef(oid) LIKE '%STAFF%' AND pg_get_constraintdef(oid) LIKE '%SECTION%'
  AND pg_get_constraintdef(oid) LIKE '%PROGRAM%') THEN
  RAISE EXCEPTION 'C16-106 notice audience choices are incomplete';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='notice_bulletin' AND column_name='approved_by_user_id')
 OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='notice_bulletin' AND column_name='expires_at') THEN
  RAISE EXCEPTION 'C16-106 notice approval and expiry fields missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.notice_target'::regclass AND conname='fk_notice_target_scope') THEN
  RAISE EXCEPTION 'C16-106 tenant/institution scoped notice target FK missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.notice_target'::regclass AND conname='ck_notice_target_reference') THEN
  RAISE EXCEPTION 'C16-106 notice role/target reference guard is missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='message_dispatch' AND column_name='dispatched_by_user_id')
 OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='message_dispatch' AND column_name='provider_state') THEN
  RAISE EXCEPTION 'C16-106 dispatch actor/provider audit fields missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.message_dispatch'::regclass
  AND conname='ck_message_dispatch_recipient_group'
  AND pg_get_constraintdef(oid) LIKE '%PARENT_GROUP%'
  AND pg_get_constraintdef(oid) LIKE '%STAFF_GROUP%') THEN
  RAISE EXCEPTION 'C16-106 parent/staff group dispatch metadata missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
  AND table_name='message_template' AND column_name='supported_variables') THEN
  RAISE EXCEPTION 'C16-106 message template variables missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.communication_opt_out'::regclass
  AND pg_get_constraintdef(oid) LIKE '%IN_APP%' AND pg_get_constraintdef(oid) LIKE '%SMS%'
  AND pg_get_constraintdef(oid) LIKE '%EMAIL%') THEN
  RAISE EXCEPTION 'C16-106 channel opt-out must include all supported channels';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.message_dispatch'::regclass AND conname='ck_message_dispatch_provider_state') THEN
  RAISE EXCEPTION 'C16-106 dispatch must distinguish provider-not-configured from delivery';
 END IF;
 IF to_regprocedure('app.fn_library_fine_amount(uuid,uuid,date,text)') IS NULL THEN
  RAISE EXCEPTION 'C16-106 member-specific fine function missing';
 END IF;
 fn:=pg_get_viewdef('app.v_student_library_dues_flag'::regclass,true);
 IF position('STUDENT' IN fn)=0 OR position('STAFF' IN fn)=0 THEN
  RAISE EXCEPTION 'C16-106 library No-Dues view does not use member-specific fine policies';
 END IF;
 INSERT INTO app.library_member_fine_policy
  (id,tenant_id,institution_id,member_type,grace_period_days,daily_amount,maximum_amount,max_renewals,updated_by)
 VALUES
  (gen_random_uuid(),tenant,inst,'STUDENT',2,10,25,1,gen_random_uuid()),
  (gen_random_uuid(),tenant,inst,'STAFF',5,2,12,3,gen_random_uuid());
 fine:=app.fn_library_fine_amount(tenant,inst,current_date-2,'STUDENT');
 IF fine<>0 THEN RAISE EXCEPTION 'C16-106 grace-day boundary failed: %',fine; END IF;
 fine:=app.fn_library_fine_amount(tenant,inst,current_date-3,'STUDENT');
 IF fine<>10 THEN RAISE EXCEPTION 'C16-106 first billable day failed: %',fine; END IF;
 fine:=app.fn_library_fine_amount(tenant,inst,current_date-20,'STUDENT');
 IF fine<>25 THEN RAISE EXCEPTION 'C16-106 maximum fine cap failed: %',fine; END IF;
 fine:=app.fn_library_fine_amount(tenant,inst,current_date-6,'STAFF');
 IF fine<>2 THEN RAISE EXCEPTION 'C16-106 staff-specific grace/rate failed: %',fine; END IF;
 IF to_regclass('app.v_library_overdue') IS NULL OR to_regclass('app.v_transport_route_manifest') IS NULL THEN
  RAISE EXCEPTION 'C16-106 overdue list or driver manifest view missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
  AND table_name='library_fine_waiver' AND column_name='approval_request_id')
 OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
  AND table_name='library_fine' AND column_name='waived_amount') THEN
  RAISE EXCEPTION 'C16-106 library waiver approval link or waived balance missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.library_fine_waiver'::regclass
  AND pg_get_constraintdef(oid) LIKE '%decided_by_user_id%requested_by_user_id%') THEN
  RAISE EXCEPTION 'C16-106 fine waiver must require a different approver';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='transport_allocation' AND column_name='pickup_stop_id')
 OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='transport_allocation' AND column_name='drop_stop_id') THEN
  RAISE EXCEPTION 'C16-106 transport pickup/drop allocation fields missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_transport_capacity_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C16-106 existing atomic seat-capacity guard missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.transport_allocation'::regclass AND conname='fk_allocation_pickup_stop_scope')
 OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.transport_allocation'::regclass AND conname='fk_allocation_drop_stop_scope')
 OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.transport_allocation'::regclass AND conname='ck_allocation_pickup_stop_matches') THEN
  RAISE EXCEPTION 'C16-106 pickup/drop stops must be institution-scoped to the selected route';
 END IF;
 fn:=pg_get_functiondef('app.fn_transport_capacity_guard()'::regprocedure);
 IF position('total_capacity' IN fn)=0 THEN RAISE EXCEPTION 'C16-106 capacity guard no longer checks vehicle/route capacity'; END IF;
 DELETE FROM app.library_member_fine_policy WHERE tenant_id=tenant AND institution_id=inst;
END $$;
