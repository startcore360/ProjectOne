BEGIN;
-- C2 academic structures. 01_schema.sql remains immutable.
CREATE TABLE app.class_group (
 tenant_id uuid NOT NULL, class_group_id uuid NOT NULL, institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL, group_name text NOT NULL, display_order smallint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_class_group PRIMARY KEY (tenant_id,class_group_id),
 CONSTRAINT uq_class_group_tiid UNIQUE (tenant_id,institution_id,class_group_id),
 CONSTRAINT uq_class_group_session_name UNIQUE (tenant_id,institution_id,academic_session_id,group_name),
 CONSTRAINT ck_class_group_name CHECK (char_length(group_name) BETWEEN 1 AND 80),
 CONSTRAINT ck_class_group_order CHECK (display_order >= 0),
 CONSTRAINT ck_class_group_version CHECK (row_version >= 1),
 CONSTRAINT fk_class_group_institution FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_class_group_session FOREIGN KEY (tenant_id,academic_session_id) REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT
);
CREATE OR REPLACE FUNCTION app.fn_c2_session_institution_guard() RETURNS trigger LANGUAGE plpgsql AS $c2$
DECLARE v_institution uuid; v_group_session uuid;
BEGIN
 SELECT institution_id INTO v_institution FROM app.academic_session WHERE tenant_id=NEW.tenant_id AND academic_session_id=NEW.academic_session_id;
 IF NOT FOUND THEN RAISE EXCEPTION 'ACADEMIC_SESSION_NOT_FOUND: select an academic year in this tenant'; END IF;
 IF v_institution IS NOT NULL AND v_institution<>NEW.institution_id THEN RAISE EXCEPTION 'ACADEMIC_SESSION_INSTITUTION_MISMATCH: select an academic year belonging to this institution'; END IF;
 IF TG_TABLE_NAME='period_structure' AND NEW.class_group_id IS NOT NULL THEN
  SELECT academic_session_id INTO v_group_session FROM app.class_group
   WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id AND class_group_id=NEW.class_group_id;
  IF v_group_session IS NULL OR v_group_session<>NEW.academic_session_id THEN
   RAISE EXCEPTION 'PERIOD_STRUCTURE_GROUP_SESSION_MISMATCH: choose a class group from the same academic year';
  END IF;
 END IF;
 RETURN NEW;
END $c2$;
CREATE TRIGGER trg_class_group_session_guard BEFORE INSERT OR UPDATE OF institution_id,academic_session_id ON app.class_group
 FOR EACH ROW EXECUTE FUNCTION app.fn_c2_session_institution_guard();

CREATE TABLE app.class_group_member (
 tenant_id uuid NOT NULL, class_group_member_id uuid NOT NULL, institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL, class_group_id uuid NOT NULL, class_id uuid NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 CONSTRAINT pk_class_group_member PRIMARY KEY (tenant_id,class_group_member_id),
 CONSTRAINT uq_class_group_member_class UNIQUE (tenant_id,institution_id,academic_session_id,class_id),
 CONSTRAINT uq_class_group_member_group_class UNIQUE (tenant_id,class_group_id,class_id),
 CONSTRAINT fk_class_group_member_group FOREIGN KEY (tenant_id,institution_id,class_group_id) REFERENCES app.class_group(tenant_id,institution_id,class_group_id) ON DELETE RESTRICT,
 CONSTRAINT fk_class_group_member_class FOREIGN KEY (tenant_id,institution_id,class_id) REFERENCES app.school_class(tenant_id,institution_id,class_id) ON DELETE RESTRICT
);
CREATE TABLE app.period_structure (
 tenant_id uuid NOT NULL, period_structure_id uuid NOT NULL, institution_id uuid NOT NULL,
 academic_session_id uuid NOT NULL, structure_name text NOT NULL, institution_type text NOT NULL,
 class_group_id uuid, program_id uuid, program_year_id uuid, semester_id uuid,
 working_days smallint[] NOT NULL DEFAULT ARRAY[1,2,3,4,5]::smallint[],
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_period_structure PRIMARY KEY (tenant_id,period_structure_id),
 CONSTRAINT uq_period_structure_tiid UNIQUE (tenant_id,institution_id,period_structure_id),
 CONSTRAINT ck_period_structure_name CHECK (char_length(structure_name) BETWEEN 2 AND 100),
 CONSTRAINT ck_period_structure_type CHECK (institution_type IN ('SCHOOL','COLLEGE')),
 CONSTRAINT ck_period_structure_scope CHECK (
  (institution_type='SCHOOL' AND class_group_id IS NOT NULL AND program_id IS NULL AND program_year_id IS NULL AND semester_id IS NULL)
  OR (institution_type='COLLEGE' AND class_group_id IS NULL AND program_id IS NOT NULL AND num_nonnulls(program_year_id,semester_id)<=1)),
 CONSTRAINT ck_period_structure_days CHECK (cardinality(working_days) BETWEEN 1 AND 7 AND array_position(working_days,NULL) IS NULL),
 CONSTRAINT ck_period_structure_version CHECK (row_version>=1),
 CONSTRAINT fk_period_structure_institution FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CONSTRAINT fk_period_structure_session FOREIGN KEY (tenant_id,academic_session_id) REFERENCES app.academic_session(tenant_id,academic_session_id) ON DELETE RESTRICT,
 CONSTRAINT fk_period_structure_group FOREIGN KEY (tenant_id,institution_id,class_group_id) REFERENCES app.class_group(tenant_id,institution_id,class_group_id) ON DELETE RESTRICT,
 CONSTRAINT fk_period_structure_program FOREIGN KEY (tenant_id,institution_id,program_id) REFERENCES app.program(tenant_id,institution_id,program_id) ON DELETE RESTRICT,
 CONSTRAINT fk_period_structure_year FOREIGN KEY (tenant_id,institution_id,program_year_id) REFERENCES app.program_year(tenant_id,institution_id,program_year_id) ON DELETE RESTRICT,
 CONSTRAINT fk_period_structure_semester FOREIGN KEY (tenant_id,institution_id,semester_id) REFERENCES app.semester(tenant_id,institution_id,semester_id) ON DELETE RESTRICT
);
CREATE TRIGGER trg_period_structure_session_guard BEFORE INSERT OR UPDATE OF institution_id,academic_session_id,class_group_id ON app.period_structure
 FOR EACH ROW EXECUTE FUNCTION app.fn_c2_session_institution_guard();
CREATE OR REPLACE FUNCTION app.fn_class_group_member_session_guard() RETURNS trigger LANGUAGE plpgsql AS $member$
DECLARE v_session uuid;
BEGIN
 SELECT academic_session_id INTO v_session FROM app.class_group
  WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id AND class_group_id=NEW.class_group_id;
 IF v_session IS NULL OR v_session<>NEW.academic_session_id THEN
  RAISE EXCEPTION 'CLASS_GROUP_SESSION_MISMATCH: assign the class to a group in the same academic year';
 END IF;
 RETURN NEW;
END $member$;
CREATE TRIGGER trg_class_group_member_session_guard BEFORE INSERT OR UPDATE OF institution_id,academic_session_id,class_group_id ON app.class_group_member
 FOR EACH ROW EXECUTE FUNCTION app.fn_class_group_member_session_guard();

CREATE UNIQUE INDEX uq_period_structure_school_group_session ON app.period_structure(tenant_id,institution_id,academic_session_id,class_group_id) WHERE class_group_id IS NOT NULL;
CREATE UNIQUE INDEX uq_period_structure_program_base ON app.period_structure(tenant_id,institution_id,academic_session_id,program_id) WHERE program_id IS NOT NULL AND program_year_id IS NULL AND semester_id IS NULL;
CREATE UNIQUE INDEX uq_period_structure_program_year ON app.period_structure(tenant_id,institution_id,academic_session_id,program_id,program_year_id) WHERE program_year_id IS NOT NULL;
CREATE UNIQUE INDEX uq_period_structure_program_semester ON app.period_structure(tenant_id,institution_id,academic_session_id,program_id,semester_id) WHERE semester_id IS NOT NULL;
CREATE TABLE app.period_slot (
 tenant_id uuid NOT NULL, period_slot_id uuid NOT NULL, institution_id uuid NOT NULL, period_structure_id uuid NOT NULL,
 slot_order smallint NOT NULL, period_no smallint, start_time time NOT NULL, end_time time NOT NULL,
 is_break boolean NOT NULL DEFAULT false, break_label text,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_period_slot PRIMARY KEY (tenant_id,period_slot_id),
 CONSTRAINT uq_period_slot_order UNIQUE (tenant_id,period_structure_id,slot_order),
 CONSTRAINT ck_period_slot_order CHECK (slot_order BETWEEN 1 AND 40),
 CONSTRAINT ck_period_slot_period_no CHECK ((is_break AND period_no IS NULL) OR (NOT is_break AND period_no IS NOT NULL AND period_no BETWEEN 1 AND 20)),
 CONSTRAINT ck_period_slot_time CHECK (end_time>start_time),
 CONSTRAINT ck_period_slot_break_label CHECK (break_label IS NULL OR char_length(break_label) BETWEEN 1 AND 60),
 CONSTRAINT ck_period_slot_version CHECK (row_version>=1),
 CONSTRAINT fk_period_slot_structure FOREIGN KEY (tenant_id,institution_id,period_structure_id) REFERENCES app.period_structure(tenant_id,institution_id,period_structure_id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX uq_period_slot_period_no ON app.period_slot(tenant_id,period_structure_id,period_no) WHERE NOT is_break;
CREATE OR REPLACE FUNCTION app.fn_period_structure_days_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d smallint;
BEGIN
 IF cardinality(NEW.working_days) NOT BETWEEN 1 AND 7 THEN RAISE EXCEPTION 'PERIOD_STRUCTURE_DAYS_INVALID: select 1 to 7 working days'; END IF;
 FOREACH d IN ARRAY NEW.working_days LOOP IF d NOT BETWEEN 1 AND 7 THEN RAISE EXCEPTION 'PERIOD_STRUCTURE_DAYS_INVALID: ISO days must be 1 to 7'; END IF; END LOOP;
 IF cardinality(ARRAY(SELECT DISTINCT x FROM unnest(NEW.working_days) x))<>cardinality(NEW.working_days) THEN RAISE EXCEPTION 'PERIOD_STRUCTURE_DAYS_DUPLICATE: working days must be unique'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_period_structure_days_guard BEFORE INSERT OR UPDATE OF working_days ON app.period_structure FOR EACH ROW EXECUTE FUNCTION app.fn_period_structure_days_guard();
CREATE OR REPLACE FUNCTION app.fn_period_slot_overlap_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF EXISTS (SELECT 1 FROM app.period_slot p WHERE p.tenant_id=NEW.tenant_id AND p.period_structure_id=NEW.period_structure_id
   AND p.period_slot_id<>NEW.period_slot_id
   AND ((p.slot_order<NEW.slot_order AND p.end_time>NEW.start_time)
     OR (p.slot_order>NEW.slot_order AND p.start_time<NEW.end_time))) THEN
  RAISE EXCEPTION 'PERIOD_SLOT_ORDER_INVALID: slots must follow their order and cannot overlap';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_period_slot_overlap_guard BEFORE INSERT OR UPDATE OF start_time,end_time,slot_order ON app.period_slot FOR EACH ROW EXECUTE FUNCTION app.fn_period_slot_overlap_guard();
CREATE OR REPLACE FUNCTION app.fn_period_slot_published_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE st app.period_structure%ROWTYPE;
BEGIN
 IF TG_OP='UPDATE' AND OLD.period_no IS NOT DISTINCT FROM NEW.period_no AND OLD.start_time IS NOT DISTINCT FROM NEW.start_time
   AND OLD.end_time IS NOT DISTINCT FROM NEW.end_time AND OLD.slot_order IS NOT DISTINCT FROM NEW.slot_order THEN RETURN NEW; END IF;
 SELECT * INTO st FROM app.period_structure WHERE tenant_id=OLD.tenant_id AND period_structure_id=OLD.period_structure_id;
 IF EXISTS (
  SELECT 1 FROM app.timetable_slot ts
  LEFT JOIN app.section sec ON sec.tenant_id=ts.tenant_id AND sec.section_id=ts.section_id
  LEFT JOIN app.subject_group sg ON sg.tenant_id=ts.tenant_id AND sg.institution_id=ts.institution_id AND sg.subject_group_id=ts.subject_group_id
  LEFT JOIN app.course_offering co ON co.tenant_id=sg.tenant_id AND co.institution_id=sg.institution_id AND co.course_offering_id=sg.course_offering_id
  LEFT JOIN app.class_group_member gm ON gm.tenant_id=ts.tenant_id AND gm.institution_id=ts.institution_id
    AND gm.academic_session_id=ts.academic_session_id AND gm.class_id=COALESCE(sec.class_id,co.class_id)
  WHERE ts.tenant_id=OLD.tenant_id AND ts.institution_id=OLD.institution_id
    AND ts.academic_session_id=st.academic_session_id AND ts.status='PUBLISHED' AND (ts.period_no=OLD.period_no OR (TG_OP='UPDATE' AND ts.period_no=NEW.period_no))
    AND ((st.class_group_id IS NOT NULL AND gm.class_group_id=st.class_group_id)
      OR (st.program_id IS NOT NULL AND EXISTS (
       SELECT 1 FROM app.semester sem JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
       WHERE sem.tenant_id=ts.tenant_id AND sem.semester_id=COALESCE(sec.semester_id,co.semester_id) AND py.program_id=st.program_id
        AND (st.program_year_id IS NULL OR py.program_year_id=st.program_year_id)
        AND (st.semester_id IS NULL OR sem.semester_id=st.semester_id))))
 ) THEN RAISE EXCEPTION 'PUBLISHED_TIMETABLE_PROTECTED: published timetable slots depend on this period'; END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
END $$;
CREATE TRIGGER trg_period_slot_published_guard BEFORE DELETE OR UPDATE ON app.period_slot FOR EACH ROW EXECUTE FUNCTION app.fn_period_slot_published_guard();
DO $rls$
DECLARE t text;
BEGIN
 FOREACH t IN ARRAY ARRAY['class_group','period_structure','period_slot'] LOOP
  EXECUTE format('CREATE TRIGGER trg_touch BEFORE UPDATE ON app.%I FOR EACH ROW EXECUTE FUNCTION app.fn_touch()',t);
 END LOOP;
 FOREACH t IN ARRAY ARRAY['class_group','class_group_member','period_structure','period_slot'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t);
  EXECUTE format('GRANT SELECT ON app.%I TO edu_report',t);
 END LOOP;
END $rls$;
COMMIT;
