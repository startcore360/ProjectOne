BEGIN;
-- C2 room entity. Legacy timetable_slot.room_label is deliberately retained unchanged.
CREATE TABLE app.room (
 tenant_id uuid NOT NULL, room_id uuid NOT NULL, institution_id uuid NOT NULL,
 name text NOT NULL, kind text NOT NULL, capacity integer, status text NOT NULL DEFAULT 'ACTIVE',
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_room PRIMARY KEY(tenant_id,room_id),
 CONSTRAINT uq_room_tiid UNIQUE(tenant_id,institution_id,room_id),
 CONSTRAINT uq_room_name UNIQUE(tenant_id,institution_id,name),
 CONSTRAINT ck_room_name CHECK(char_length(name) BETWEEN 1 AND 100),
 CONSTRAINT ck_room_kind CHECK(kind IN ('CLASSROOM','LAB','GROUND','HALL','OTHER')),
 CONSTRAINT ck_room_capacity CHECK(capacity IS NULL OR capacity>=0),
 CONSTRAINT ck_room_status CHECK(status IN ('ACTIVE','INACTIVE')),
 CONSTRAINT ck_room_version CHECK(row_version>=1),
 CONSTRAINT fk_room_institution FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT
);
ALTER TABLE app.timetable_slot ADD COLUMN room_id uuid;
ALTER TABLE app.timetable_slot ADD CONSTRAINT fk_timetable_slot_room
 FOREIGN KEY(tenant_id,institution_id,room_id) REFERENCES app.room(tenant_id,institution_id,room_id) ON DELETE RESTRICT;
ALTER TABLE app.subject ADD COLUMN category text NOT NULL DEFAULT 'COMPULSORY';
UPDATE app.subject SET category=CASE WHEN is_elective THEN 'OPTIONAL' ELSE 'COMPULSORY' END;
ALTER TABLE app.subject ADD CONSTRAINT ck_subject_category CHECK(category IN ('COMPULSORY','OPTIONAL','LANGUAGE'));
ALTER TABLE app.subject ADD CONSTRAINT ck_subject_elective_category CHECK(is_elective=(category='OPTIONAL'));
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.room FOR EACH ROW EXECUTE FUNCTION app.fn_touch();
ALTER TABLE app.room ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.room FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.room USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.room AS RESTRICTIVE
 USING(institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE,DELETE ON app.room TO edu_app;
GRANT SELECT ON app.room TO edu_report;
COMMIT;
