-- 154 · ID cards without a sign-in account (user request 22 Dec 2026). Idempotent.
--
-- An identity card identifies a PERSON (a student or staff profile), not a login. sql/71 made
-- app.id_card_issuance.user_id NOT NULL and keyed "one active card" on the account, so a student without a
-- sign-in account (very common for young school children) could never get a card. The V4.0 spec does not
-- require an account for a card; this was our own sql/71 choice.
--
-- * user_id becomes optional (still filled when the person has an account: own-card listing and
--   self-service replacement keep working for them).
-- * "One active card" is now per student profile / per staff profile in the institution. The chk in sql/71
--   already guarantees exactly one of student_profile_id / staff_profile_id is set.

BEGIN;

ALTER TABLE app.id_card_issuance ALTER COLUMN user_id DROP NOT NULL;

DROP INDEX IF EXISTS app.uq_id_card_active_user;

CREATE UNIQUE INDEX IF NOT EXISTS uq_id_card_active_student
    ON app.id_card_issuance (tenant_id, institution_id, student_profile_id)
 WHERE status = 'ACTIVE' AND student_profile_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_id_card_active_staff
    ON app.id_card_issuance (tenant_id, institution_id, staff_profile_id)
 WHERE status = 'ACTIVE' AND staff_profile_id IS NOT NULL;

COMMIT;
