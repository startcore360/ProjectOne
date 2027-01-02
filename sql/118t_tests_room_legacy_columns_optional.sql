BEGIN;
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'app' AND table_name = 'room'
           AND column_name IN ('room_number', 'room_type', 'capacity')
           AND is_nullable = 'NO'
    ) THEN
        RAISE EXCEPTION 'ROOM_LEGACY_COLUMNS_STILL_REQUIRED: C2 room insert (name, kind) would fail';
    END IF;
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'app' AND table_name = 'room'
           AND column_name IN ('name', 'kind') AND is_nullable = 'YES'
    ) AND NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conrelid = 'app.room'::regclass AND conname = 'ck_room_kind'
    ) THEN
        RAISE EXCEPTION 'ROOM_KIND_CHECK_MISSING';
    END IF;
END $$;
ROLLBACK;
