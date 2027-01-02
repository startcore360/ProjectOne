BEGIN;

CREATE TABLE app.subject_weekly_requirement (
 tenant_id uuid NOT NULL,
 requirement_id uuid NOT NULL,
 institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL,
 subject_allocation_id uuid NOT NULL,
 periods_per_week smallint NOT NULL,
 max_per_day smallint,
 needs_double_period boolean NOT NULL DEFAULT false,
 required_room_kind text,
 preferred_part_of_day text NOT NULL DEFAULT 'ANY',
 created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_subject_weekly_requirement PRIMARY KEY(tenant_id,requirement_id),
 CONSTRAINT uq_subject_weekly_requirement_scope UNIQUE(tenant_id,institution_id,subject_allocation_id),
 CONSTRAINT ck_subject_weekly_requirement_periods CHECK(periods_per_week BETWEEN 1 AND 40),
 CONSTRAINT ck_subject_weekly_requirement_max_day CHECK(max_per_day IS NULL OR max_per_day BETWEEN 1 AND 20),
 CONSTRAINT ck_subject_weekly_requirement_part CHECK(preferred_part_of_day IN ('ANY','MORNING','AFTERNOON')),
 CONSTRAINT ck_subject_weekly_requirement_room CHECK(required_room_kind IS NULL OR required_room_kind IN ('CLASSROOM','LAB','GROUND','HALL','OTHER')),
 CONSTRAINT ck_subject_weekly_requirement_version CHECK(row_version>=1),
 CONSTRAINT ck_subject_weekly_requirement_updated CHECK(updated_at>=created_at),
 CONSTRAINT fk_subject_weekly_requirement_tenant FOREIGN KEY(tenant_id)
  REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
 CONSTRAINT fk_subject_weekly_requirement_institution FOREIGN KEY(tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_subject_weekly_requirement_session FOREIGN KEY(tenant_id,academic_session_id)
  REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT,
 CONSTRAINT fk_subject_weekly_requirement_allocation FOREIGN KEY(tenant_id,institution_id,subject_allocation_id)
  REFERENCES app.subject_allocation(tenant_id,institution_id,subject_allocation_id) ON DELETE RESTRICT
);

CREATE TABLE app.teacher_availability (
 tenant_id uuid NOT NULL,
 teacher_availability_id uuid NOT NULL,
 institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL,
 staff_profile_id uuid NOT NULL,
 working_days smallint[] NOT NULL DEFAULT ARRAY[1,2,3,4,5]::smallint[],
 unavailable_slots jsonb NOT NULL DEFAULT '[]'::jsonb,
 max_periods_per_day smallint NOT NULL DEFAULT 6,
 max_periods_per_week smallint NOT NULL DEFAULT 30,
 created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_teacher_availability PRIMARY KEY(tenant_id,teacher_availability_id),
 CONSTRAINT uq_teacher_availability_scope UNIQUE(tenant_id,institution_id,academic_session_id,staff_profile_id),
 CONSTRAINT ck_teacher_availability_days CHECK(cardinality(working_days) BETWEEN 1 AND 7
  AND array_position(working_days,NULL) IS NULL
  AND working_days <@ ARRAY[1,2,3,4,5,6,7]::smallint[]),
 CONSTRAINT ck_teacher_availability_unavailable CHECK(jsonb_typeof(unavailable_slots)='array'),
 CONSTRAINT ck_teacher_availability_day_limit CHECK(max_periods_per_day BETWEEN 1 AND 20),
 CONSTRAINT ck_teacher_availability_week_limit CHECK(max_periods_per_week BETWEEN 1 AND 140),
 CONSTRAINT ck_teacher_availability_version CHECK(row_version>=1),
 CONSTRAINT ck_teacher_availability_updated CHECK(updated_at>=created_at),
 CONSTRAINT fk_teacher_availability_tenant FOREIGN KEY(tenant_id)
  REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
 CONSTRAINT fk_teacher_availability_institution FOREIGN KEY(tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_teacher_availability_session FOREIGN KEY(tenant_id,academic_session_id)
  REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT,
 CONSTRAINT fk_teacher_availability_staff FOREIGN KEY(tenant_id,staff_profile_id)
  REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT
);

CREATE TABLE app.timetable_substitute_suggestion (
 tenant_id uuid NOT NULL,
 suggestion_id uuid NOT NULL,
 suggestion_batch_id uuid NOT NULL,
 institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL,
 subject_allocation_id uuid NOT NULL,
 absent_date date NOT NULL,
 period_no smallint NOT NULL,
 suggested_staff_profile_id uuid NOT NULL,
 status text NOT NULL DEFAULT 'SUGGESTED',
 created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_timetable_substitute_suggestion PRIMARY KEY(tenant_id,suggestion_id),
 CONSTRAINT uq_timetable_substitute_suggestion_batch UNIQUE(tenant_id,suggestion_batch_id,suggested_staff_profile_id),
 CONSTRAINT ck_timetable_substitute_suggestion_period CHECK(period_no BETWEEN 1 AND 20),
 CONSTRAINT ck_timetable_substitute_suggestion_status CHECK(status IN ('SUGGESTED','SELECTED','DISMISSED')),
 CONSTRAINT ck_timetable_substitute_suggestion_version CHECK(row_version>=1),
 CONSTRAINT ck_timetable_substitute_suggestion_updated CHECK(updated_at>=created_at),
 CONSTRAINT fk_timetable_substitute_suggestion_tenant FOREIGN KEY(tenant_id)
  REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_substitute_suggestion_institution FOREIGN KEY(tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_substitute_suggestion_session FOREIGN KEY(tenant_id,academic_session_id)
  REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_substitute_suggestion_allocation FOREIGN KEY(tenant_id,institution_id,subject_allocation_id)
  REFERENCES app.subject_allocation(tenant_id,institution_id,subject_allocation_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_substitute_suggestion_staff FOREIGN KEY(tenant_id,suggested_staff_profile_id)
  REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT
);

CREATE INDEX ix_subject_weekly_requirement_session
 ON app.subject_weekly_requirement(tenant_id,institution_id,academic_session_id);
CREATE INDEX ix_teacher_availability_session
 ON app.teacher_availability(tenant_id,institution_id,academic_session_id,staff_profile_id);
CREATE INDEX ix_timetable_substitute_suggestion_date
 ON app.timetable_substitute_suggestion(tenant_id,institution_id,absent_date,period_no);

DO $c7_rls$
DECLARE t text;
BEGIN
 FOREACH t IN ARRAY ARRAY['subject_weekly_requirement','teacher_availability','timetable_substitute_suggestion'] LOOP
  EXECUTE format('DROP TRIGGER IF EXISTS trg_touch ON app.%I',t);
  EXECUTE format('CREATE TRIGGER trg_touch BEFORE UPDATE ON app.%I FOR EACH ROW EXECUTE FUNCTION app.fn_touch()',t);
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t);
  EXECUTE format('GRANT SELECT ON app.%I TO edu_report',t);
 END LOOP;
END
$c7_rls$;

COMMENT ON TABLE app.subject_weekly_requirement IS 'Weekly teaching demand for an existing active subject allocation; teacher assignment is never duplicated.';
COMMENT ON TABLE app.timetable_substitute_suggestion IS 'Date-specific substitute candidates saved as separate suggestion records; suggestions do not modify timetable slots.';
COMMENT ON TABLE app.teacher_availability IS 'Teacher working days, unavailable day/period pairs and timetable load limits for one academic session.';
COMMENT ON COLUMN app.teacher_availability.unavailable_slots IS 'JSON array of {dayOfWeek,periodNo} pairs; validated by the C7 service before persistence.';

COMMIT;
