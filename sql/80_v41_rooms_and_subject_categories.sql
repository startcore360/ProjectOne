BEGIN;
-- C2 room entity. Compatible with migration 65, which may have already created
-- app.room and timetable_slot.room_id. The legacy room_number/building/room_type
-- columns and their constraints are intentionally preserved.
CREATE TABLE IF NOT EXISTS app.room (
 tenant_id uuid NOT NULL, room_id uuid NOT NULL, institution_id uuid NOT NULL,
 name text, kind text, capacity integer, status text NOT NULL DEFAULT 'ACTIVE',
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL, row_version integer NOT NULL DEFAULT 1
);

-- On a database where migration 65 ran first, these are additive C2 columns.
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS name text;
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS kind text;
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS capacity integer;
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS status text NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS created_by uuid NOT NULL;
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS updated_by uuid NOT NULL;
ALTER TABLE app.room ADD COLUMN IF NOT EXISTS row_version integer NOT NULL DEFAULT 1;

-- Keep the 65 room vocabulary intact. C2's display name and kind are separate
-- fields; the backfill is lossless because room_number/room_type remain present.
DO $backfill$
BEGIN
 IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number') THEN
  EXECUTE 'UPDATE app.room SET name=room_number WHERE name IS NULL';
 END IF;
 IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_type') THEN
  EXECUTE $sql$UPDATE app.room SET kind=CASE WHEN room_type='LAB' THEN 'LAB' ELSE 'OTHER' END WHERE kind IS NULL$sql$;
 END IF;
END
$backfill$;
UPDATE app.room SET kind='OTHER' WHERE kind IS NULL;
ALTER TABLE app.room ALTER COLUMN name SET NOT NULL;
ALTER TABLE app.room ALTER COLUMN kind SET DEFAULT 'OTHER';
ALTER TABLE app.room ALTER COLUMN kind SET NOT NULL;

DO $room_constraints$
DECLARE v_room regclass := 'app.room'::regclass;
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='pk_room') THEN
  ALTER TABLE app.room ADD CONSTRAINT pk_room PRIMARY KEY(tenant_id,room_id);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='uq_room_name') THEN
  ALTER TABLE app.room ADD CONSTRAINT uq_room_name UNIQUE(tenant_id,institution_id,name);
 END IF;
 -- Migration 65's uq_room_identity has exactly the same key as C2's uq_room_tiid.
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='uq_room_tiid')
    AND NOT EXISTS (SELECT 1 FROM pg_constraint c WHERE c.conrelid=v_room AND c.contype='u'
      AND c.conkey=ARRAY[(SELECT attnum FROM pg_attribute WHERE attrelid=v_room AND attname='tenant_id'),
                         (SELECT attnum FROM pg_attribute WHERE attrelid=v_room AND attname='institution_id'),
                         (SELECT attnum FROM pg_attribute WHERE attrelid=v_room AND attname='room_id')]::smallint[]) THEN
  ALTER TABLE app.room ADD CONSTRAINT uq_room_tiid UNIQUE(tenant_id,institution_id,room_id);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='ck_room_name') THEN
  ALTER TABLE app.room ADD CONSTRAINT ck_room_name CHECK(char_length(name) BETWEEN 1 AND 100);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='ck_room_kind') THEN
  ALTER TABLE app.room ADD CONSTRAINT ck_room_kind CHECK(kind IN ('CLASSROOM','LAB','GROUND','HALL','OTHER'));
 END IF;
 -- Preserve migration 65's stricter capacity, status and row-version constraints.
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='ck_room_capacity') THEN
  ALTER TABLE app.room ADD CONSTRAINT ck_room_capacity CHECK(capacity IS NULL OR capacity>=0);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='ck_room_status') THEN
  ALTER TABLE app.room ADD CONSTRAINT ck_room_status CHECK(status IN ('ACTIVE','INACTIVE'));
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='ck_room_version') THEN
  ALTER TABLE app.room ADD CONSTRAINT ck_room_version CHECK(row_version>=1);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid=v_room AND conname='fk_room_institution') THEN
  ALTER TABLE app.room ADD CONSTRAINT fk_room_institution
   FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT;
 END IF;
END
$room_constraints$;

ALTER TABLE app.timetable_slot ADD COLUMN IF NOT EXISTS room_id uuid;
DO $slot_fk$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_slot'::regclass AND conname='fk_timetable_slot_room') THEN
  ALTER TABLE app.timetable_slot ADD CONSTRAINT fk_timetable_slot_room
   FOREIGN KEY(tenant_id,institution_id,room_id) REFERENCES app.room(tenant_id,institution_id,room_id) ON DELETE RESTRICT;
 END IF;
END
$slot_fk$;

-- Subject categories are C2-owned. Backfill only newly introduced NULL values,
-- so a safe re-application never overwrites an Admin's later category choice.
ALTER TABLE app.subject ADD COLUMN IF NOT EXISTS category text;
UPDATE app.subject SET category=CASE WHEN is_elective THEN 'OPTIONAL' ELSE 'COMPULSORY' END
 WHERE category IS NULL;
ALTER TABLE app.subject ALTER COLUMN category SET DEFAULT 'COMPULSORY';
ALTER TABLE app.subject ALTER COLUMN category SET NOT NULL;
DO $subject_constraints$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject'::regclass AND conname='ck_subject_category') THEN
  ALTER TABLE app.subject ADD CONSTRAINT ck_subject_category CHECK(category IN ('COMPULSORY','OPTIONAL','LANGUAGE'));
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject'::regclass AND conname='ck_subject_elective_category') THEN
  ALTER TABLE app.subject ADD CONSTRAINT ck_subject_elective_category CHECK(is_elective=(category='OPTIONAL'));
 END IF;
END
$subject_constraints$;

-- Migration 65 already establishes room RLS and both policies. Create only
-- missing protections; on a standalone C2 install this block establishes them.
ALTER TABLE app.room ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.room FORCE ROW LEVEL SECURITY;
DO $room_policies$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='room' AND policyname='p_tenant') THEN
  CREATE POLICY p_tenant ON app.room USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
   WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='room' AND policyname='p_institution') THEN
  CREATE POLICY p_institution ON app.room AS RESTRICTIVE
   USING(institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
   WITH CHECK(institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
 END IF;
END
$room_policies$;

DO $room_trigger$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.room'::regclass AND tgname='trg_touch' AND NOT tgisinternal) THEN
  CREATE TRIGGER trg_touch BEFORE UPDATE ON app.room FOR EACH ROW EXECUTE FUNCTION app.fn_touch();
 END IF;
END
$room_trigger$;
GRANT SELECT,INSERT,UPDATE,DELETE ON app.room TO edu_app;
GRANT SELECT ON app.room TO edu_report;
COMMENT ON TABLE app.room IS 'Institution-owned physical timetable resource.';
COMMENT ON COLUMN app.timetable_slot.room_id IS 'Room entity; room_label remains for legacy schedules.';
COMMIT;
