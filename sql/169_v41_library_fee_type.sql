-- EDU 360 V4.1 / 169 - a fee item (fee head) can be of the type LIBRARY (UD-43).
-- Fines for late books are charged to a fee head of this type. Before, no head could have it, so the charge of a
-- student's fine was always refused. The list only grows: existing fee heads are not changed.
-- Idempotent: a second apply changes nothing. Rollback: 169r_v41_library_fee_type_rollback.sql.
BEGIN;
ALTER TABLE app.fee_head DROP CONSTRAINT IF EXISTS ck_fee_head_category;
ALTER TABLE app.fee_head ADD CONSTRAINT ck_fee_head_category
    CHECK (category IN ('ACADEMIC', 'HOSTEL', 'MESS', 'TRANSPORT', 'APPLICATION', 'OTHER', 'LIBRARY'));
COMMIT;
