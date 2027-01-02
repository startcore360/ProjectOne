BEGIN;
-- Only safe while no room has NULL legacy values; backfill them first if any exist.
UPDATE app.room SET room_number = left(name, 40) WHERE room_number IS NULL;
UPDATE app.room SET room_type = 'LECTURE_HALL' WHERE room_type IS NULL;
UPDATE app.room SET capacity = 1 WHERE capacity IS NULL;
ALTER TABLE app.room ALTER COLUMN room_number SET NOT NULL;
ALTER TABLE app.room ALTER COLUMN room_type SET NOT NULL;
ALTER TABLE app.room ALTER COLUMN capacity SET NOT NULL;
COMMIT;
