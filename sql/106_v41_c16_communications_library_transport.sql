-- C16 / 106. Additive communication, library and transport completion contracts.
-- Existing permission catalogues and confidential governance guards are deliberately untouched.
BEGIN;

-- Notices: retain the existing status lifecycle while introducing an approval state.
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_status;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_status
 CHECK(status IN ('DRAFT','PENDING_APPROVAL','PUBLISHED','ARCHIVED'));
ALTER TABLE app.notice_bulletin
 ADD COLUMN IF NOT EXISTS audience_kind text NOT NULL DEFAULT 'INSTITUTION',
 ADD COLUMN IF NOT EXISTS audience_id uuid,
 ADD COLUMN IF NOT EXISTS approval_required boolean NOT NULL DEFAULT false,
 ADD COLUMN IF NOT EXISTS approved_by_user_id uuid,
 ADD COLUMN IF NOT EXISTS approved_at timestamptz,
 ADD COLUMN IF NOT EXISTS approved_reason text;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_audience_kind;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_audience_kind
 CHECK(audience_kind IN ('INSTITUTION','CLASS','SECTION','DEPARTMENT','PROGRAM','SEMESTER','STAFF','PARENTS'));
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_approval_pair;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_approval_pair
 CHECK((approved_by_user_id IS NULL)=(approved_at IS NULL));
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_approval_reason;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_approval_reason
 CHECK(approved_reason IS NULL OR char_length(approved_reason) BETWEEN 1 AND 1000);

ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS notice_target_target_kind_check;
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS notice_target_check;
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS ck_notice_target_kind;
ALTER TABLE app.notice_target ADD CONSTRAINT ck_notice_target_kind
 CHECK(target_kind IN ('ROLE','DEPARTMENT','CLASS','SECTION','PROGRAM','SEMESTER','INSTITUTION','STAFF','PARENTS'));
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS ck_notice_target_reference;
ALTER TABLE app.notice_target ADD CONSTRAINT ck_notice_target_reference
 CHECK((target_kind='ROLE' AND role_code IS NOT NULL) OR (target_kind<>'ROLE' AND target_id IS NOT NULL));

CREATE INDEX IF NOT EXISTS ix_notice_audience
 ON app.notice_bulletin(tenant_id,institution_id,audience_kind,audience_id,status,expires_at);

-- Dispatch records retain the actor, audience and provider state needed for a truthful log.
ALTER TABLE app.message_dispatch
 ADD COLUMN IF NOT EXISTS dispatched_by_user_id uuid,
 ADD COLUMN IF NOT EXISTS recipient_group text NOT NULL DEFAULT 'INDIVIDUAL',
 ADD COLUMN IF NOT EXISTS provider_state text NOT NULL DEFAULT 'NOT_CONFIGURED',
 ADD COLUMN IF NOT EXISTS provider_name text,
 ADD COLUMN IF NOT EXISTS failure_code text;
ALTER TABLE app.message_dispatch DROP CONSTRAINT IF EXISTS ck_message_dispatch_recipient_group;
ALTER TABLE app.message_dispatch ADD CONSTRAINT ck_message_dispatch_recipient_group
 CHECK(recipient_group IN ('INDIVIDUAL','PARENT','STAFF','PARENT_GROUP','STAFF_GROUP'));
ALTER TABLE app.message_dispatch DROP CONSTRAINT IF EXISTS ck_message_dispatch_provider_state;
ALTER TABLE app.message_dispatch ADD CONSTRAINT ck_message_dispatch_provider_state
 CHECK(provider_state IN ('NOT_CONFIGURED','PENDING','ACCEPTED','DELIVERED','FAILED'));
ALTER TABLE app.message_template
 ADD COLUMN IF NOT EXISTS supported_variables jsonb NOT NULL DEFAULT '["child_name","class_name","program_name","semester_name"]'::jsonb;
ALTER TABLE app.message_template DROP CONSTRAINT IF EXISTS ck_message_template_variables;
ALTER TABLE app.message_template ADD CONSTRAINT ck_message_template_variables
 CHECK(jsonb_typeof(supported_variables)='array');

CREATE TABLE IF NOT EXISTS app.communication_opt_out (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, institution_id uuid NOT NULL,
 user_id uuid NOT NULL, channel text NOT NULL, purpose text NOT NULL DEFAULT 'GENERAL',
 opted_out boolean NOT NULL DEFAULT true, changed_at timestamptz NOT NULL DEFAULT now(),
 changed_by uuid NOT NULL,
 CONSTRAINT uq_communication_opt_out UNIQUE(tenant_id,institution_id,user_id,channel,purpose),
 CHECK(channel IN ('IN_APP','PUSH','SMS','EMAIL')),
 CHECK(purpose IN ('GENERAL','ACADEMIC','ATTENDANCE','BILLING','EMERGENCY'))
);
CREATE INDEX IF NOT EXISTS ix_communication_opt_out_user
 ON app.communication_opt_out(tenant_id,institution_id,user_id,opted_out);
ALTER TABLE app.communication_opt_out ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.communication_opt_out FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.communication_opt_out;
DROP POLICY IF EXISTS p_institution ON app.communication_opt_out;
CREATE POLICY p_tenant ON app.communication_opt_out
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.communication_opt_out AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE ON app.communication_opt_out TO edu_app;
GRANT SELECT ON app.communication_opt_out TO edu_report;

-- Fine policy is explicitly per borrower class; the old institution default remains a fallback.
CREATE TABLE IF NOT EXISTS app.library_member_fine_policy (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, institution_id uuid NOT NULL,
 member_type text NOT NULL, grace_period_days integer NOT NULL DEFAULT 0,
 daily_amount numeric(12,2) NOT NULL, maximum_amount numeric(12,2) NOT NULL,
 max_renewals integer NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(),
 updated_by uuid NOT NULL,
 CONSTRAINT uq_library_member_fine_policy UNIQUE(tenant_id,institution_id,member_type),
 CHECK(member_type IN ('STUDENT','STAFF')),
 CHECK(grace_period_days>=0 AND daily_amount>=0 AND maximum_amount>=0 AND max_renewals>=0)
);
ALTER TABLE app.library_fine ADD COLUMN IF NOT EXISTS waived_amount numeric(12,2) NOT NULL DEFAULT 0;
ALTER TABLE app.library_fine DROP CONSTRAINT IF EXISTS ck_library_fine_waived_amount;
ALTER TABLE app.library_fine ADD CONSTRAINT ck_library_fine_waived_amount
 CHECK(waived_amount>=0 AND waived_amount<=amount-amount_paid);

-- Member-specific overload. The legacy three-argument function remains compatible for existing callers.
CREATE OR REPLACE FUNCTION app.fn_library_fine_amount(
 p_tenant uuid,p_institution uuid,p_due_date date,p_member_type text
) RETURNS numeric(12,2) LANGUAGE plpgsql STABLE AS $c16$
DECLARE pol app.library_member_fine_policy%ROWTYPE; days_late integer;
BEGIN
 IF p_member_type NOT IN ('STUDENT','STAFF') THEN
  RAISE EXCEPTION 'Unsupported library member type' USING ERRCODE='22023';
 END IF;
 SELECT * INTO pol FROM app.library_member_fine_policy
  WHERE tenant_id=p_tenant AND institution_id=p_institution AND member_type=p_member_type;
 IF NOT FOUND THEN RETURN app.fn_library_fine_amount(p_tenant,p_institution,p_due_date); END IF;
 days_late:=GREATEST(0,current_date-p_due_date-pol.grace_period_days);
 RETURN LEAST(pol.maximum_amount,pol.daily_amount*days_late)::numeric(12,2);
END $c16$;
REVOKE ALL ON FUNCTION app.fn_library_fine_amount(uuid,uuid,date,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_library_fine_amount(uuid,uuid,date,text) TO edu_app,edu_report;

CREATE UNIQUE INDEX IF NOT EXISTS uq_library_fine_scope_c16 ON app.library_fine(tenant_id,institution_id,id);
CREATE OR REPLACE VIEW app.v_student_library_dues_flag WITH (security_invoker=true) AS
 SELECT c.tenant_id,c.institution_id,c.borrower_user_id AS student_id,
        bool_or(c.returned_at IS NULL OR c.status IN ('ISSUED','OVERDUE','LOST')
          OR COALESCE(f.outstanding,0)>0) AS has_library_dues,
        COALESCE(sum(COALESCE(f.outstanding,0) +
          CASE WHEN c.returned_at IS NULL
               THEN app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
                    CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)
               ELSE 0 END),0)::numeric(12,2) AS outstanding_fine_balance
 FROM app.book_circulation c
 LEFT JOIN (SELECT circulation_id,sum(amount-amount_paid-waived_amount) AS outstanding
            FROM app.library_fine WHERE status='OUTSTANDING' GROUP BY circulation_id) f
   ON f.circulation_id=c.id
 GROUP BY c.tenant_id,c.institution_id,c.borrower_user_id;
GRANT SELECT ON app.v_student_library_dues_flag TO edu_app,edu_report;

CREATE TABLE IF NOT EXISTS app.library_fine_waiver (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, institution_id uuid NOT NULL,
 fine_id uuid NOT NULL, approval_request_id uuid NOT NULL, requested_by_user_id uuid NOT NULL, reason text NOT NULL,
 requested_at timestamptz NOT NULL DEFAULT now(), status text NOT NULL DEFAULT 'PENDING',
 decided_by_user_id uuid, decided_at timestamptz, decision_reason text,
 CONSTRAINT fk_library_fine_waiver_approval FOREIGN KEY(tenant_id,approval_request_id) REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT,
 CONSTRAINT uq_library_fine_waiver_approval UNIQUE(tenant_id,approval_request_id),
 CONSTRAINT fk_library_fine_waiver_fine FOREIGN KEY(tenant_id,institution_id,fine_id) REFERENCES app.library_fine(tenant_id,institution_id,id) ON DELETE RESTRICT,
 CHECK(char_length(reason) BETWEEN 1 AND 1000),
 CHECK(status IN ('PENDING','APPROVED','REJECTED')),
 CHECK((status='PENDING')=(decided_by_user_id IS NULL AND decided_at IS NULL)),
 CHECK(decision_reason IS NULL OR char_length(decision_reason) BETWEEN 1 AND 1000),
 CHECK(decided_by_user_id IS NULL OR decided_by_user_id<>requested_by_user_id)
);
ALTER TABLE app.book_circulation ADD COLUMN IF NOT EXISTS renewal_count integer NOT NULL DEFAULT 0;
ALTER TABLE app.book_circulation DROP CONSTRAINT IF EXISTS ck_book_circulation_renewal_count;
ALTER TABLE app.book_circulation ADD CONSTRAINT ck_book_circulation_renewal_count CHECK(renewal_count>=0);
CREATE INDEX IF NOT EXISTS ix_book_circulation_overdue
 ON app.book_circulation(tenant_id,institution_id,due_date) WHERE returned_at IS NULL;
CREATE OR REPLACE VIEW app.v_library_overdue AS
 SELECT c.tenant_id,c.institution_id,c.id AS circulation_id,c.book_id,b.title,c.copy_id,
        c.borrower_user_id,c.borrower_role,c.due_date,
        GREATEST(0,current_date-c.due_date) AS calendar_days_overdue,
        GREATEST(0,app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
          CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)-COALESCE(w.waived_amount,0)) AS accrued_fine
 FROM app.book_circulation c
 JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
 LEFT JOIN LATERAL (SELECT sum(f.waived_amount) AS waived_amount FROM app.library_fine f
   WHERE f.tenant_id=c.tenant_id AND f.institution_id=c.institution_id AND f.circulation_id=c.id) w ON true
 WHERE c.returned_at IS NULL AND c.due_date<current_date;
GRANT SELECT ON app.v_library_overdue TO edu_app,edu_report;

DO $$
DECLARE t text;
BEGIN
 FOREACH t IN ARRAY ARRAY['library_member_fine_policy','library_fine_waiver'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('DROP POLICY IF EXISTS p_tenant ON app.%I',t);
  EXECUTE format('DROP POLICY IF EXISTS p_institution ON app.%I',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE ON app.%I TO edu_app',t);
  EXECUTE format('GRANT SELECT ON app.%I TO edu_report',t);
 END LOOP;
END $$;

-- Driver and allocation details; the existing stop_id remains the pickup stop for compatibility.
ALTER TABLE app.vehicle ADD COLUMN IF NOT EXISTS driver_user_id uuid;
ALTER TABLE app.transport_route ADD COLUMN IF NOT EXISTS driver_user_id uuid;
ALTER TABLE app.route_stop ADD COLUMN IF NOT EXISTS fee_structure_reference text;
ALTER TABLE app.transport_allocation ADD COLUMN IF NOT EXISTS pickup_stop_id uuid;
ALTER TABLE app.transport_allocation ADD COLUMN IF NOT EXISTS drop_stop_id uuid;
UPDATE app.transport_allocation SET pickup_stop_id=stop_id WHERE pickup_stop_id IS NULL;
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS fk_allocation_pickup_stop_scope;
ALTER TABLE app.transport_allocation ADD CONSTRAINT fk_allocation_pickup_stop_scope
 FOREIGN KEY(tenant_id,institution_id,pickup_stop_id)
 REFERENCES app.route_stop(tenant_id,institution_id,id);
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS fk_allocation_drop_stop_scope;
ALTER TABLE app.transport_allocation ADD CONSTRAINT fk_allocation_drop_stop_scope
 FOREIGN KEY(tenant_id,institution_id,drop_stop_id)
 REFERENCES app.route_stop(tenant_id,institution_id,id);
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS ck_allocation_pickup_stop_matches;
ALTER TABLE app.transport_allocation ADD CONSTRAINT ck_allocation_pickup_stop_matches
 CHECK(pickup_stop_id=stop_id);
CREATE INDEX IF NOT EXISTS ix_transport_manifest
 ON app.transport_allocation(tenant_id,institution_id,route_id,status,pickup_stop_id);

CREATE OR REPLACE VIEW app.v_transport_route_manifest AS
 SELECT r.tenant_id,r.institution_id,r.id AS route_id,r.route_name,r.vehicle_number,
        r.driver_name,r.driver_phone,r.total_capacity,r.allocated_seats,
        s.id AS stop_id,s.stop_name,s.stop_order,s.pickup_time,s.drop_time,
        a.passenger_user_id,COALESCE(a.pickup_stop_id,a.stop_id) AS pickup_stop_id,a.drop_stop_id
 FROM app.transport_route r
 JOIN app.route_stop s ON s.tenant_id=r.tenant_id AND s.institution_id=r.institution_id
  AND s.route_id=r.id
 LEFT JOIN app.transport_allocation a ON a.tenant_id=r.tenant_id
  AND a.institution_id=r.institution_id AND a.route_id=r.id AND a.status='ACTIVE'
  AND (COALESCE(a.pickup_stop_id,a.stop_id)=s.id OR a.drop_stop_id=s.id);
GRANT SELECT ON app.v_transport_route_manifest TO edu_app,edu_report;

COMMIT;
