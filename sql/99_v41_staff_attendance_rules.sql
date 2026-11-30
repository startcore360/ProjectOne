BEGIN;

-- C13 daily attendance is deliberately separate from the immutable V4.1 capture
-- ledger (app.staff_attendance_checkin, migration 76).
CREATE TABLE IF NOT EXISTS app.staff_attendance_rule (
 tenant_id uuid NOT NULL, staff_attendance_rule_id uuid NOT NULL, institution_id uuid NOT NULL,
 period_structure_id uuid, grace_minutes smallint NOT NULL DEFAULT 0,
 late_after_minutes smallint NOT NULL DEFAULT 0, half_day_minutes smallint NOT NULL DEFAULT 180,
 minimum_full_day_minutes smallint NOT NULL DEFAULT 360,
 weekly_off_days smallint[] NOT NULL DEFAULT ARRAY[7]::smallint[],
 alternate_saturday_off boolean NOT NULL DEFAULT false, alternate_saturday_anchor date,
 effective_from date NOT NULL DEFAULT CURRENT_DATE, effective_to date,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_staff_attendance_rule PRIMARY KEY (tenant_id,staff_attendance_rule_id),
 CONSTRAINT uq_staff_attendance_rule_scope UNIQUE (tenant_id,institution_id,staff_attendance_rule_id),
 CONSTRAINT fk_staff_attendance_rule_institution FOREIGN KEY (tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT ck_staff_attendance_rule_minutes CHECK (grace_minutes BETWEEN 0 AND 240
  AND late_after_minutes BETWEEN 0 AND 720 AND half_day_minutes BETWEEN 1 AND 1440
  AND minimum_full_day_minutes BETWEEN 1 AND 1440),
 CONSTRAINT ck_staff_attendance_rule_days CHECK (cardinality(weekly_off_days) BETWEEN 0 AND 7
  AND array_position(weekly_off_days,NULL) IS NULL
  AND weekly_off_days <@ ARRAY[1,2,3,4,5,6,7]::smallint[]),
 CONSTRAINT ck_staff_attendance_rule_saturday CHECK (NOT alternate_saturday_off OR alternate_saturday_anchor IS NOT NULL),
 CONSTRAINT ck_staff_attendance_rule_dates CHECK (effective_to IS NULL OR effective_to>=effective_from),
 CONSTRAINT ck_staff_attendance_rule_version CHECK (row_version>=1)
);
ALTER TABLE app.staff_attendance_rule ADD COLUMN IF NOT EXISTS shift_start_time time;
ALTER TABLE app.staff_attendance_rule ADD COLUMN IF NOT EXISTS shift_end_time time;
ALTER TABLE app.staff_attendance_rule ADD COLUMN IF NOT EXISTS timezone text;
ALTER TABLE app.staff_attendance_rule DROP CONSTRAINT IF EXISTS ck_staff_attendance_rule_saturday;
ALTER TABLE app.staff_attendance_rule ADD CONSTRAINT ck_staff_attendance_rule_saturday
 CHECK (NOT alternate_saturday_off OR
        (alternate_saturday_anchor IS NOT NULL AND extract(isodow FROM alternate_saturday_anchor)=6));

DO $constraints$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_attendance_rule'::regclass AND conname='ck_staff_attendance_rule_shift') THEN
  ALTER TABLE app.staff_attendance_rule ADD CONSTRAINT ck_staff_attendance_rule_shift
   CHECK ((shift_start_time IS NULL AND shift_end_time IS NULL) OR
          (shift_start_time IS NOT NULL AND shift_end_time IS NOT NULL AND shift_end_time>shift_start_time));
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_attendance_rule'::regclass AND conname='ck_staff_attendance_rule_timezone') THEN
  ALTER TABLE app.staff_attendance_rule ADD CONSTRAINT ck_staff_attendance_rule_timezone
   CHECK (timezone IS NULL OR char_length(timezone) BETWEEN 1 AND 80);
 END IF;
END $constraints$;
CREATE UNIQUE INDEX IF NOT EXISTS uq_staff_attendance_rule_current ON app.staff_attendance_rule(tenant_id,institution_id)
 WHERE effective_to IS NULL;

CREATE TABLE IF NOT EXISTS app.staff_daily_attendance (
 tenant_id uuid NOT NULL, staff_daily_attendance_id uuid NOT NULL, institution_id uuid NOT NULL,
 staff_user_id uuid NOT NULL, attendance_date date NOT NULL,
 check_in_at timestamptz, check_out_at timestamptz, worked_minutes integer NOT NULL DEFAULT 0,
 status text NOT NULL, source_checkin_id uuid,
 shift_start_at timestamptz, shift_end_at timestamptz, calculated_at timestamptz NOT NULL DEFAULT now(), is_finalized boolean NOT NULL DEFAULT false,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_staff_daily_attendance PRIMARY KEY (tenant_id,staff_daily_attendance_id),
 CONSTRAINT uq_staff_daily_attendance_day UNIQUE (tenant_id,staff_user_id,attendance_date),
 CONSTRAINT fk_staff_daily_attendance_institution FOREIGN KEY (tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_daily_attendance_staff FOREIGN KEY (tenant_id,staff_user_id)
  REFERENCES app.user_account(tenant_id,user_account_id) ON DELETE RESTRICT,
 CONSTRAINT fk_staff_daily_attendance_capture FOREIGN KEY (tenant_id,source_checkin_id)
  REFERENCES app.staff_attendance_checkin(tenant_id,staff_attendance_checkin_id) ON DELETE RESTRICT,
 CONSTRAINT ck_staff_daily_attendance_status CHECK (status IN ('PRESENT','LATE','HALF_DAY','ON_LEAVE','ABSENT','HOLIDAY','WEEKLY_OFF')),
 CONSTRAINT ck_staff_daily_attendance_minutes CHECK (worked_minutes>=0 AND worked_minutes<=1440),
 CONSTRAINT ck_staff_daily_attendance_times CHECK (check_out_at IS NULL OR check_in_at IS NOT NULL AND check_out_at>=check_in_at),
 CONSTRAINT ck_staff_daily_attendance_row_version CHECK (row_version>=1)
);
ALTER TABLE app.staff_daily_attendance ADD COLUMN IF NOT EXISTS is_finalized boolean NOT NULL DEFAULT false;
CREATE INDEX IF NOT EXISTS ix_staff_daily_attendance_month ON app.staff_daily_attendance(tenant_id,institution_id,attendance_date,staff_user_id);
CREATE INDEX IF NOT EXISTS ix_staff_daily_attendance_status ON app.staff_daily_attendance(tenant_id,institution_id,attendance_date,status);

-- The day result is mutable only for a subsequent check-out/calculation. Capture data
-- itself remains in migration 76 and is never updated here.
ALTER TABLE app.staff_attendance_rule ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_attendance_rule FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_attendance_rule;
DROP POLICY IF EXISTS p_institution ON app.staff_attendance_rule;
CREATE POLICY p_tenant ON app.staff_attendance_rule USING
 (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.staff_attendance_rule AS RESTRICTIVE USING
 (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
ALTER TABLE app.staff_daily_attendance ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_daily_attendance FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_daily_attendance;
DROP POLICY IF EXISTS p_institution ON app.staff_daily_attendance;
CREATE POLICY p_tenant ON app.staff_daily_attendance USING
 (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.staff_daily_attendance AS RESTRICTIVE USING
 (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE,DELETE ON app.staff_attendance_rule,app.staff_daily_attendance TO edu_app;
GRANT SELECT ON app.staff_attendance_rule,app.staff_daily_attendance TO edu_report;

-- Idempotent EOD materialization. The caller supplies holiday/approved-leave facts
-- from the canonical C5 and academic-calendar read ports; no parallel holiday list.
CREATE OR REPLACE FUNCTION app.fn_staff_attendance_eod(
 p_tenant_id uuid,p_institution_id uuid,p_staff_user_id uuid,p_day date,
 p_shift_start timestamptz,p_shift_end timestamptz,p_is_holiday boolean,
 p_has_approved_leave boolean,p_actor uuid
) RETURNS uuid LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $fn$
DECLARE v_rule app.staff_attendance_rule%ROWTYPE; v_capture app.staff_attendance_checkin%ROWTYPE;
 v_status text; v_id uuid; v_weekday smallint; v_alternate_week_off boolean;
BEGIN
 IF p_tenant_id IS DISTINCT FROM NULLIF(current_setting('app.tenant_id',true),'')::uuid THEN
  RAISE EXCEPTION 'ATTENDANCE_TENANT_SCOPE_MISMATCH';
 END IF;
 IF p_shift_start IS NULL OR p_shift_end IS NULL OR p_shift_end<=p_shift_start THEN
  RAISE EXCEPTION 'ATTENDANCE_SHIFT_INVALID';
 END IF;
 SELECT * INTO v_rule FROM app.staff_attendance_rule
  WHERE tenant_id=p_tenant_id AND institution_id=p_institution_id
   AND effective_from<=p_day AND (effective_to IS NULL OR effective_to>=p_day)
  ORDER BY effective_from DESC LIMIT 1;
 IF NOT FOUND THEN RAISE EXCEPTION 'STAFF_ATTENDANCE_RULE_NOT_CONFIGURED'; END IF;
 v_weekday:=extract(isodow FROM p_day)::smallint;
 v_alternate_week_off:=v_rule.alternate_saturday_off AND v_weekday=6
   AND mod(((p_day-v_rule.alternate_saturday_anchor)/7),2)=1;
 IF p_is_holiday THEN v_status:='HOLIDAY';
 ELSIF v_weekday=ANY(v_rule.weekly_off_days) OR v_alternate_week_off THEN v_status:='WEEKLY_OFF';
 ELSIF p_has_approved_leave THEN v_status:='ON_LEAVE';
 ELSE
  SELECT * INTO v_capture FROM app.staff_attendance_checkin
   WHERE tenant_id=p_tenant_id AND institution_id=p_institution_id
    AND staff_user_id=p_staff_user_id AND attendance_date=p_day
    AND status='PRESENT';
  IF FOUND THEN
   v_status:=CASE WHEN v_capture.captured_at >
      p_shift_start + make_interval(mins => v_rule.grace_minutes + v_rule.late_after_minutes)
     THEN 'LATE' ELSE 'PRESENT' END;
  ELSIF now()>=p_shift_end THEN v_status:='ABSENT';
  ELSE RETURN NULL;
  END IF;
 END IF;
 SELECT staff_daily_attendance_id INTO v_id FROM app.staff_daily_attendance
  WHERE tenant_id=p_tenant_id AND institution_id=p_institution_id
   AND staff_user_id=p_staff_user_id AND attendance_date=p_day;
 IF v_id IS NULL THEN
  v_id:=gen_random_uuid();
  INSERT INTO app.staff_daily_attendance(tenant_id,staff_daily_attendance_id,institution_id,staff_user_id,
   attendance_date,check_in_at,source_checkin_id,shift_start_at,shift_end_at,status,created_by,updated_by)
  VALUES(p_tenant_id,v_id,p_institution_id,p_staff_user_id,p_day,
   CASE WHEN v_capture.staff_attendance_checkin_id IS NOT NULL THEN v_capture.captured_at END,
   CASE WHEN v_capture.staff_attendance_checkin_id IS NOT NULL THEN v_capture.staff_attendance_checkin_id END,
   p_shift_start,p_shift_end,v_status,p_actor,p_actor)
  ON CONFLICT (tenant_id,staff_user_id,attendance_date) DO NOTHING
  RETURNING staff_daily_attendance_id INTO v_id;
  IF v_id IS NULL THEN
   SELECT staff_daily_attendance_id INTO v_id FROM app.staff_daily_attendance
    WHERE tenant_id=p_tenant_id AND institution_id=p_institution_id
     AND staff_user_id=p_staff_user_id AND attendance_date=p_day;
   IF v_id IS NULL THEN
    RAISE EXCEPTION 'STAFF_ATTENDANCE_DAY_ALREADY_RECORDED_IN_ANOTHER_INSTITUTION';
   END IF;
  END IF;
 END IF;
 RETURN v_id;
END $fn$;
REVOKE ALL ON FUNCTION app.fn_staff_attendance_eod(uuid,uuid,uuid,date,timestamptz,timestamptz,boolean,boolean,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_staff_attendance_eod(uuid,uuid,uuid,date,timestamptz,timestamptz,boolean,boolean,uuid) TO edu_app;

COMMIT;
