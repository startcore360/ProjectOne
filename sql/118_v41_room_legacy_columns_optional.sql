BEGIN;

-- Migration 80 added the C2 room columns (name, kind) beside migration 65's legacy
-- columns (room_number, room_type, capacity) but left the legacy ones NOT NULL. Every
-- room created through the C2 API (Timetable and Period Structure) writes only
-- name/kind/capacity, so the insert failed with a not-null error (HTTP 422).
-- The C2 columns are now the source of truth; the legacy ones become optional.
-- Existing rows and the legacy unique/check constraints are untouched (NULLs pass them).
ALTER TABLE app.room ALTER COLUMN room_number DROP NOT NULL;
ALTER TABLE app.room ALTER COLUMN room_type DROP NOT NULL;
ALTER TABLE app.room ALTER COLUMN capacity DROP NOT NULL;

COMMIT;
