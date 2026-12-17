-- 151: an ID card design is for students or for staff.
-- A school wants a different card for students and for staff (other colours, other fields). Before this, one list of
-- designs served everyone. Existing designs become student designs (the common case); admins can add staff designs.
-- Rollback: 151r_...
BEGIN;

ALTER TABLE app.id_card_template ADD COLUMN holder_type text NOT NULL DEFAULT 'STUDENT';
ALTER TABLE app.id_card_template
  ADD CONSTRAINT ck_id_card_template_holder_type CHECK (holder_type IN ('STUDENT', 'STAFF'));

COMMENT ON COLUMN app.id_card_template.holder_type IS
  'Who this design is for: STUDENT or STAFF. Student cards use student designs, staff cards staff designs. [151]';

COMMIT;
