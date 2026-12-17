BEGIN;

CREATE TABLE app.timetable_pin (
 tenant_id uuid NOT NULL,
 timetable_pin_id uuid NOT NULL,
 institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL,
 section_id uuid,
 subject_group_id uuid,
 subject_allocation_id uuid,
 room_id uuid,
 day_of_week smallint NOT NULL,
 period_no smallint NOT NULL,
 pin_label text NOT NULL,
 status text NOT NULL DEFAULT 'ACTIVE',
 created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_timetable_pin PRIMARY KEY(tenant_id,timetable_pin_id),
 CONSTRAINT ck_timetable_pin_target CHECK(num_nonnulls(section_id,subject_group_id)=1),
 CONSTRAINT ck_timetable_pin_day CHECK(day_of_week BETWEEN 1 AND 7),
 CONSTRAINT ck_timetable_pin_period CHECK(period_no BETWEEN 1 AND 20),
 CONSTRAINT ck_timetable_pin_label CHECK(char_length(btrim(pin_label)) BETWEEN 1 AND 100),
 CONSTRAINT ck_timetable_pin_status CHECK(status IN ('ACTIVE','INACTIVE')),
 CONSTRAINT ck_timetable_pin_version CHECK(row_version>=1),
 CONSTRAINT ck_timetable_pin_updated CHECK(updated_at>=created_at),
 CONSTRAINT fk_timetable_pin_tenant FOREIGN KEY(tenant_id)
  REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_pin_institution FOREIGN KEY(tenant_id,institution_id)
  REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_pin_session FOREIGN KEY(tenant_id,academic_session_id)
  REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_pin_section FOREIGN KEY(tenant_id,institution_id,section_id)
  REFERENCES app.section(tenant_id,institution_id,section_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_pin_group FOREIGN KEY(tenant_id,institution_id,subject_group_id)
  REFERENCES app.subject_group(tenant_id,institution_id,subject_group_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_pin_allocation FOREIGN KEY(tenant_id,institution_id,subject_allocation_id)
  REFERENCES app.subject_allocation(tenant_id,institution_id,subject_allocation_id) ON DELETE RESTRICT,
 CONSTRAINT fk_timetable_pin_room FOREIGN KEY(tenant_id,institution_id,room_id)
  REFERENCES app.room(tenant_id,institution_id,room_id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uq_timetable_pin_section_period
 ON app.timetable_pin(tenant_id,institution_id,academic_session_id,section_id,day_of_week,period_no)
 WHERE status='ACTIVE' AND section_id IS NOT NULL;
CREATE UNIQUE INDEX uq_timetable_pin_group_period
 ON app.timetable_pin(tenant_id,institution_id,academic_session_id,subject_group_id,day_of_week,period_no)
 WHERE status='ACTIVE' AND subject_group_id IS NOT NULL;
CREATE UNIQUE INDEX uq_timetable_pin_room_period
 ON app.timetable_pin(tenant_id,institution_id,academic_session_id,room_id,day_of_week,period_no)
 WHERE status='ACTIVE' AND room_id IS NOT NULL;
CREATE INDEX ix_timetable_pin_session
 ON app.timetable_pin(tenant_id,institution_id,academic_session_id,status);

CREATE OR REPLACE FUNCTION app.fn_timetable_pin_scope_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
DECLARE v_section uuid; v_group uuid; v_session uuid; v_target_session uuid; v_target_status text;
BEGIN
 IF NEW.status<>'ACTIVE' THEN RETURN NEW; END IF;
 IF NEW.section_id IS NOT NULL THEN
  SELECT academic_session_id,status INTO v_target_session,v_target_status FROM app.section
   WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id AND section_id=NEW.section_id;
 ELSE
  SELECT co.academic_session_id,sg.status INTO v_target_session,v_target_status FROM app.subject_group sg
   JOIN app.course_offering co ON co.tenant_id=sg.tenant_id AND co.institution_id=sg.institution_id
    AND co.course_offering_id=sg.course_offering_id
   WHERE sg.tenant_id=NEW.tenant_id AND sg.institution_id=NEW.institution_id
    AND sg.subject_group_id=NEW.subject_group_id;
 END IF;
 IF NOT FOUND OR v_target_status<>'ACTIVE' OR v_target_session IS DISTINCT FROM NEW.academic_session_id THEN
  RAISE EXCEPTION 'TIMETABLE_PIN_TARGET_SESSION: choose an active class/group in the selected academic session'
   USING ERRCODE='23514';
 END IF;
 IF NEW.subject_allocation_id IS NULL THEN RETURN NEW; END IF;
 SELECT section_id,subject_group_id,co.academic_session_id
  INTO v_section,v_group,v_session
  FROM app.subject_allocation sa
  JOIN app.course_offering co ON co.tenant_id=sa.tenant_id AND co.institution_id=sa.institution_id
   AND co.course_offering_id=sa.course_offering_id
  JOIN app.staff_assignment st ON st.tenant_id=sa.tenant_id AND st.staff_assignment_id=sa.staff_assignment_id
  JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
  JOIN app.academic_session ac ON ac.tenant_id=co.tenant_id AND ac.academic_session_id=co.academic_session_id
 WHERE sa.tenant_id=NEW.tenant_id AND sa.institution_id=NEW.institution_id
  AND sa.subject_allocation_id=NEW.subject_allocation_id AND sa.status='ACTIVE'
  AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
  AND st.effective_from<=ac.end_date AND (st.effective_to IS NULL OR st.effective_to>=ac.start_date);
 IF NOT FOUND OR v_section IS DISTINCT FROM NEW.section_id OR v_group IS DISTINCT FROM NEW.subject_group_id
    OR v_session IS DISTINCT FROM NEW.academic_session_id THEN
  RAISE EXCEPTION 'TIMETABLE_PIN_ALLOCATION_SCOPE: choose an active allocation for the selected class/group and academic session'
   USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_timetable_pin_scope_guard BEFORE INSERT OR UPDATE ON app.timetable_pin
 FOR EACH ROW EXECUTE FUNCTION app.fn_timetable_pin_scope_guard();
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.timetable_pin
 FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.timetable_pin ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.timetable_pin FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.timetable_pin
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.timetable_pin AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE,DELETE ON app.timetable_pin TO edu_app;
GRANT SELECT ON app.timetable_pin TO edu_report;
COMMENT ON TABLE app.timetable_pin IS 'Admin-pinned lesson or blocked timetable period. A pin without an allocation blocks the target class/group period.';

COMMIT;
