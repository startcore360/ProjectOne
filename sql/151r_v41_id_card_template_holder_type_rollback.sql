-- Rollback of 151: designs are no longer split into student and staff designs.
BEGIN;
ALTER TABLE app.id_card_template DROP CONSTRAINT ck_id_card_template_holder_type;
ALTER TABLE app.id_card_template DROP COLUMN holder_type;
COMMIT;
