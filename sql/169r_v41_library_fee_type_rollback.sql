-- Rollback of 169_v41_library_fee_type.sql: restores the fee head types of 01.
-- Refuses while a LIBRARY fee head exists: charges can point to it, so it is never deleted or changed here.
BEGIN;
DO $guard$
BEGIN
    IF EXISTS (SELECT 1 FROM app.fee_head WHERE category = 'LIBRARY') THEN
        RAISE EXCEPTION 'ROLLBACK_169_REFUSED: fee heads of the type LIBRARY exist; give them another type before rollback';
    END IF;
END $guard$;
ALTER TABLE app.fee_head DROP CONSTRAINT ck_fee_head_category;
ALTER TABLE app.fee_head ADD CONSTRAINT ck_fee_head_category
    CHECK (category IN ('ACADEMIC', 'HOSTEL', 'MESS', 'TRANSPORT', 'APPLICATION', 'OTHER'));
COMMIT;
