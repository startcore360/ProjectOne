BEGIN;
CREATE TABLE IF NOT EXISTS app.staff_attendance_correction_request (
 tenant_id uuid NOT NULL, correction_request_id uuid NOT NULL, institution_id uuid NOT NULL,
 staff_user_id uuid NOT NULL, attendance_date date NOT NULL, requested_check_in_at timestamptz,
 requested_check_out_at timestamptz, reason text NOT NULL, approval_request_id uuid NOT NULL,
 requested_at timestamptz NOT NULL DEFAULT now(), requested_by uuid NOT NULL,
 CONSTRAINT pk_staff_attendance_correction_request PRIMARY KEY (tenant_id,correction_request_id),
 CONSTRAINT uq_staff_attendance_correction_approval UNIQUE (tenant_id,approval_request_id),
 CONSTRAINT fk_staff_attendance_correction_institution FOREIGN KEY (tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_attendance_correction_staff FOREIGN KEY (tenant_id,staff_user_id)
  REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_attendance_correction_requester FOREIGN KEY (tenant_id,requested_by)
  REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CONSTRAINT ck_staff_attendance_correction_reason CHECK (char_length(btrim(reason)) BETWEEN 10 AND 1000),
 CONSTRAINT ck_staff_attendance_correction_times CHECK (
  requested_check_out_at IS NULL OR requested_check_in_at IS NOT NULL
  AND requested_check_out_at>=requested_check_in_at)
);
CREATE TABLE IF NOT EXISTS app.staff_attendance_correction_decision (
 tenant_id uuid NOT NULL, correction_decision_id uuid NOT NULL, correction_request_id uuid NOT NULL,
 institution_id uuid NOT NULL, decision text NOT NULL, decided_by uuid NOT NULL,
 decided_at timestamptz NOT NULL DEFAULT now(), decision_note text,
 CONSTRAINT pk_staff_attendance_correction_decision PRIMARY KEY (tenant_id,correction_decision_id),
 CONSTRAINT fk_staff_attendance_correction_decision_request FOREIGN KEY (tenant_id,correction_request_id)
  REFERENCES app.staff_attendance_correction_request(tenant_id,correction_request_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_attendance_correction_decision_institution FOREIGN KEY (tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_attendance_correction_decision_actor FOREIGN KEY (tenant_id,decided_by)
  REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CONSTRAINT ck_staff_attendance_correction_decision CHECK (decision IN ('APPROVED','REJECTED')),
 CONSTRAINT ck_staff_attendance_correction_note CHECK (decision_note IS NULL OR char_length(btrim(decision_note)) BETWEEN 1 AND 1000)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_staff_attendance_correction_one_decision
 ON app.staff_attendance_correction_decision(tenant_id,correction_request_id);
CREATE OR REPLACE FUNCTION app.fn_staff_attendance_correction_append_only()
RETURNS trigger LANGUAGE plpgsql AS $guard$
BEGIN
 RAISE EXCEPTION 'STAFF_ATTENDANCE_CORRECTION_APPEND_ONLY: correction requests, decisions, and approved revisions cannot be changed or deleted';
END $guard$;
CREATE OR REPLACE FUNCTION app.fn_staff_attendance_correction_no_self_approval()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $sod$
DECLARE v_requester uuid;
BEGIN
 SELECT requested_by INTO v_requester FROM app.staff_attendance_correction_request
  WHERE tenant_id=NEW.tenant_id AND correction_request_id=NEW.correction_request_id;
 IF v_requester IS NULL THEN RAISE EXCEPTION 'STAFF_ATTENDANCE_CORRECTION_NOT_FOUND'; END IF;
 IF v_requester=NEW.decided_by THEN
  RAISE EXCEPTION 'STAFF_ATTENDANCE_CORRECTION_SELF_APPROVAL_FORBIDDEN';
 END IF;
 RETURN NEW;
END $sod$;
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_no_self_approval ON app.staff_attendance_correction_decision;
CREATE TRIGGER trg_staff_attendance_correction_no_self_approval
 BEFORE INSERT ON app.staff_attendance_correction_decision
 FOR EACH ROW EXECUTE FUNCTION app.fn_staff_attendance_correction_no_self_approval();
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_request_immutable ON app.staff_attendance_correction_request;
CREATE TRIGGER trg_staff_attendance_correction_request_immutable
 BEFORE UPDATE OR DELETE ON app.staff_attendance_correction_request
 FOR EACH ROW EXECUTE FUNCTION app.fn_staff_attendance_correction_append_only();
DROP TRIGGER IF EXISTS trg_staff_attendance_correction_decision_immutable ON app.staff_attendance_correction_decision;
CREATE TRIGGER trg_staff_attendance_correction_decision_immutable
 BEFORE UPDATE OR DELETE ON app.staff_attendance_correction_decision
 FOR EACH ROW EXECUTE FUNCTION app.fn_staff_attendance_correction_append_only();

DO $constraints$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_attendance_correction_request'::regclass AND conname='ck_staff_attendance_correction_value') THEN
  ALTER TABLE app.staff_attendance_correction_request ADD CONSTRAINT ck_staff_attendance_correction_value
   CHECK (requested_check_in_at IS NOT NULL OR requested_check_out_at IS NOT NULL);
 END IF;
END $constraints$;

-- Approved changes are append-only revisions. The original daily row is never rewritten.
CREATE TABLE IF NOT EXISTS app.staff_daily_attendance_revision (
 tenant_id uuid NOT NULL, revision_id uuid NOT NULL, daily_attendance_id uuid NOT NULL,
 correction_request_id uuid NOT NULL, institution_id uuid NOT NULL, staff_user_id uuid NOT NULL,
 attendance_date date NOT NULL, revision_no integer NOT NULL,
 check_in_at timestamptz, check_out_at timestamptz, worked_minutes integer NOT NULL,
 status text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 CONSTRAINT pk_staff_daily_attendance_revision PRIMARY KEY (tenant_id,revision_id),
 CONSTRAINT uq_staff_daily_attendance_revision_request UNIQUE (tenant_id,correction_request_id),
 CONSTRAINT uq_staff_daily_attendance_revision_number UNIQUE (tenant_id,daily_attendance_id,revision_no),
 CONSTRAINT fk_staff_daily_attendance_revision_daily FOREIGN KEY (tenant_id,daily_attendance_id)
  REFERENCES app.staff_daily_attendance(tenant_id,staff_daily_attendance_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_daily_attendance_revision_request FOREIGN KEY (tenant_id,correction_request_id)
  REFERENCES app.staff_attendance_correction_request(tenant_id,correction_request_id) ON DELETE RESTRICT,
 CONSTRAINT ck_staff_daily_attendance_revision_status CHECK (status IN ('PRESENT','LATE','HALF_DAY','ON_LEAVE','ABSENT','HOLIDAY','WEEKLY_OFF')),
 CONSTRAINT ck_staff_daily_attendance_revision_minutes CHECK (worked_minutes BETWEEN 0 AND 1440),
 CONSTRAINT ck_staff_daily_attendance_revision_times CHECK (check_out_at IS NULL OR check_in_at IS NOT NULL AND check_out_at>=check_in_at),
 CONSTRAINT ck_staff_daily_attendance_revision_number CHECK (revision_no>=1)
);
CREATE OR REPLACE FUNCTION app.fn_staff_daily_attendance_revision_scope_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $scope$
DECLARE v_daily app.staff_daily_attendance%ROWTYPE; v_request app.staff_attendance_correction_request%ROWTYPE;
BEGIN
 SELECT * INTO v_daily FROM app.staff_daily_attendance
  WHERE tenant_id=NEW.tenant_id AND staff_daily_attendance_id=NEW.daily_attendance_id;
 IF NOT FOUND OR v_daily.institution_id<>NEW.institution_id
    OR v_daily.staff_user_id<>NEW.staff_user_id OR v_daily.attendance_date<>NEW.attendance_date THEN
  RAISE EXCEPTION 'STAFF_ATTENDANCE_REVISION_SCOPE_MISMATCH';
 END IF;
 SELECT * INTO v_request FROM app.staff_attendance_correction_request
  WHERE tenant_id=NEW.tenant_id AND correction_request_id=NEW.correction_request_id;
 IF NOT FOUND OR v_request.institution_id<>NEW.institution_id
    OR v_request.staff_user_id<>NEW.staff_user_id OR v_request.attendance_date<>NEW.attendance_date THEN
  RAISE EXCEPTION 'STAFF_ATTENDANCE_REVISION_REQUEST_MISMATCH';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM app.staff_attendance_correction_decision
                 WHERE tenant_id=NEW.tenant_id AND correction_request_id=NEW.correction_request_id
                   AND decision='APPROVED') THEN
  RAISE EXCEPTION 'STAFF_ATTENDANCE_REVISION_REQUIRES_APPROVAL';
 END IF;
 RETURN NEW;
END $scope$;
DROP TRIGGER IF EXISTS trg_staff_daily_attendance_revision_scope_guard ON app.staff_daily_attendance_revision;
CREATE TRIGGER trg_staff_daily_attendance_revision_scope_guard
 BEFORE INSERT ON app.staff_daily_attendance_revision
 FOR EACH ROW EXECUTE FUNCTION app.fn_staff_daily_attendance_revision_scope_guard();
DROP TRIGGER IF EXISTS trg_staff_daily_attendance_revision_immutable ON app.staff_daily_attendance_revision;
CREATE TRIGGER trg_staff_daily_attendance_revision_immutable BEFORE UPDATE OR DELETE ON app.staff_daily_attendance_revision FOR EACH ROW EXECUTE FUNCTION app.fn_staff_attendance_correction_append_only();
CREATE INDEX IF NOT EXISTS ix_staff_daily_attendance_revision_current
 ON app.staff_daily_attendance_revision(tenant_id,daily_attendance_id,revision_no DESC);

ALTER TABLE app.staff_attendance_correction_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_attendance_correction_request FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_attendance_correction_request;
DROP POLICY IF EXISTS p_institution ON app.staff_attendance_correction_request;
CREATE POLICY p_tenant ON app.staff_attendance_correction_request USING
 (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.staff_attendance_correction_request AS RESTRICTIVE USING
 (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
ALTER TABLE app.staff_attendance_correction_decision ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_attendance_correction_decision FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_attendance_correction_decision;
DROP POLICY IF EXISTS p_institution ON app.staff_attendance_correction_decision;
CREATE POLICY p_tenant ON app.staff_attendance_correction_decision USING
 (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.staff_attendance_correction_decision AS RESTRICTIVE USING
 (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT ON app.staff_attendance_correction_request,app.staff_attendance_correction_decision TO edu_app;
GRANT SELECT ON app.staff_attendance_correction_request,app.staff_attendance_correction_decision TO edu_report;
ALTER TABLE app.staff_daily_attendance_revision ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_daily_attendance_revision FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_daily_attendance_revision;
DROP POLICY IF EXISTS p_institution ON app.staff_daily_attendance_revision;
CREATE POLICY p_tenant ON app.staff_daily_attendance_revision USING (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.staff_daily_attendance_revision AS RESTRICTIVE USING (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[])) WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT ON app.staff_daily_attendance_revision TO edu_app;
REVOKE UPDATE,DELETE ON app.staff_attendance_correction_request,app.staff_attendance_correction_decision,app.staff_daily_attendance_revision FROM edu_app;
GRANT SELECT ON app.staff_daily_attendance_revision TO edu_report;
COMMIT;
