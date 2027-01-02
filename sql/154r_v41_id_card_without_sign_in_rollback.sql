-- Rollback for 154. Refuses (fails) if any card was issued without an account, because putting NOT NULL
-- back would then be impossible without deleting real cards. Revoke or reassign those cards first.
BEGIN;
DROP INDEX IF EXISTS app.uq_id_card_active_student;
DROP INDEX IF EXISTS app.uq_id_card_active_staff;
CREATE UNIQUE INDEX IF NOT EXISTS uq_id_card_active_user
    ON app.id_card_issuance (tenant_id, institution_id, user_id) WHERE status = 'ACTIVE';
ALTER TABLE app.id_card_issuance ALTER COLUMN user_id SET NOT NULL;
COMMIT;
