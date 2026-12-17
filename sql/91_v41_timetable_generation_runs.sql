BEGIN;

CREATE TABLE app.timetable_generation_run (
 tenant_id uuid NOT NULL,
 generation_run_id uuid NOT NULL,
 institution_id uuid NOT NULL,
 department_id uuid,
 academic_session_id uuid NOT NULL,
 valid_from date NOT NULL,
 valid_to date,
 scope_type text NOT NULL DEFAULT 'ALL',
 scope_section_id uuid,
 scope_teacher_id uuid,
 seed bigint NOT NULL,
 inputs_hash char(64) NOT NULL,
 soft_score numeric(10,2) NOT NULL DEFAULT 0,
 status text NOT NULL DEFAULT 'DRAFT',
 placed_period_count integer NOT NULL DEFAULT 0,
 unplaced_period_count integer NOT NULL DEFAULT 0,
 report_json jsonb NOT NULL DEFAULT '{}'::jsonb,
 completed_at timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_timetable_generation_run PRIMARY KEY(tenant_id,generation_run_id),
 CONSTRAINT uq_timetable_generation_run_scope UNIQUE(tenant_id,institution_id,generation_run_id),
 CONSTRAINT ck_timetable_generation_run_dates CHECK(valid_to IS NULL OR valid_to>=valid_from),
 CONSTRAINT ck_timetable_generation_run_scope CHECK(
  (scope_type='ALL' AND department_id IS NULL AND scope_section_id IS NULL AND scope_teacher_id IS NULL)
  OR (scope_type='DEPARTMENT' AND department_id IS NOT NULL AND scope_section_id IS NULL AND scope_teacher_id IS NULL)
  OR (scope_type='SECTION' AND scope_section_id IS NOT NULL AND scope_teacher_id IS NULL)
  OR (scope_type='TEACHER' AND scope_section_id IS NULL AND scope_teacher_id IS NOT NULL)),
 CONSTRAINT ck_timetable_generation_run_hash CHECK(inputs_hash ~ '^[0-9a-f]{64}$'),
 CONSTRAINT ck_timetable_generation_run_status CHECK(status IN ('DRAFT','PUBLISHED','SUPERSEDED','FAILED')),
 CONSTRAINT ck_timetable_generation_run_counts CHECK(placed_period_count>=0 AND unplaced_period_count>=0),
 CONSTRAINT ck_timetable_generation_run_report CHECK(jsonb_typeof(report_json)='object'),
 CONSTRAINT ck_timetable_generation_run_version CHECK(row_version>=1),
 CONSTRAINT ck_timetable_generation_run_updated CHECK(updated_at>=created_at),
 CONSTRAINT fk_timetable_generation_run_tenant FOREIGN KEY(tenant_id)
  REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_generation_run_institution FOREIGN KEY(tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_generation_run_department FOREIGN KEY(tenant_id,institution_id,department_id)
  REFERENCES app.department(tenant_id,institution_id,department_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_generation_run_session FOREIGN KEY(tenant_id,academic_session_id)
  REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_generation_run_section FOREIGN KEY(tenant_id,institution_id,scope_section_id)
  REFERENCES app.section(tenant_id,institution_id,section_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_generation_run_teacher FOREIGN KEY(tenant_id,scope_teacher_id)
  REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT
);

ALTER TABLE app.timetable_slot ADD COLUMN generation_run_id uuid;
ALTER TABLE app.timetable_slot ADD CONSTRAINT fk_timetable_slot_generation_run
 FOREIGN KEY(tenant_id,institution_id,generation_run_id)
 REFERENCES app.timetable_generation_run(tenant_id,institution_id,generation_run_id) ON DELETE RESTRICT;
CREATE INDEX ix_timetable_slot_generation_run
 ON app.timetable_slot(tenant_id,institution_id,generation_run_id) WHERE generation_run_id IS NOT NULL;
CREATE INDEX ix_timetable_generation_run_session
 ON app.timetable_generation_run(tenant_id,institution_id,academic_session_id,created_at DESC);

-- A generated DRAFT is deliberately excluded from the legacy overlap indexes so it
-- can be reviewed alongside the currently published timetable. Manual DRAFT slots
-- and all PUBLISHED slots remain protected. The generator validates all draft pairs;
-- publishing re-enters these database exclusions after superseding the replaced rows.
ALTER TABLE app.timetable_slot DROP CONSTRAINT ex_timetable_teacher_no_overlap;
ALTER TABLE app.timetable_slot ADD CONSTRAINT ex_timetable_teacher_no_overlap
 EXCLUDE USING gist (tenant_id WITH =,teacher_id WITH =,day_of_week WITH =,
  daterange(valid_from,valid_to,'[]') WITH &&,
  tsrange(date '2000-01-03'+start_time,date '2000-01-03'+end_time,'[)') WITH &&)
 WHERE ((status='PUBLISHED' OR (status='DRAFT' AND generation_run_id IS NULL)) AND teacher_id IS NOT NULL);
ALTER TABLE app.timetable_slot DROP CONSTRAINT ex_timetable_room_no_overlap;
ALTER TABLE app.timetable_slot ADD CONSTRAINT ex_timetable_room_no_overlap
 EXCLUDE USING gist (tenant_id WITH =,institution_id WITH =,room_id WITH =,day_of_week WITH =,
  daterange(valid_from,valid_to,'[]') WITH &&,
  tsrange(date '2000-01-03'+start_time,date '2000-01-03'+end_time,'[)') WITH &&)
 WHERE ((status='PUBLISHED' OR (status='DRAFT' AND generation_run_id IS NULL)) AND room_id IS NOT NULL);

CREATE TRIGGER trg_touch BEFORE UPDATE ON app.timetable_generation_run
 FOR EACH ROW EXECUTE FUNCTION app.fn_touch();
ALTER TABLE app.timetable_generation_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.timetable_generation_run FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.timetable_generation_run
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.timetable_generation_run AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE ON app.timetable_generation_run TO edu_app;
GRANT SELECT ON app.timetable_generation_run TO edu_report;

COMMENT ON TABLE app.timetable_generation_run IS 'Deterministic C7 generation attempt, reproducibility inputs and human-readable placement report.';
COMMENT ON COLUMN app.timetable_slot.generation_run_id IS 'Non-null only for generated draft slots; database clash exclusions activate again when a slot is published.';

COMMIT;
