BEGIN;

DO $rollback$
DECLARE
  encrypted_rows bigint;
BEGIN
  SELECT count(*) INTO encrypted_rows
    FROM app.staff_payout_bank_revision
   WHERE account_number_ciphertext IS NOT NULL OR account_number_key_id IS NOT NULL;

  IF encrypted_rows > 0 THEN
    RAISE EXCEPTION
      'C12 BANK ENCRYPTION ROLLBACK REFUSED: % encrypted payout account row(s) would lose ciphertext/key metadata. Decrypt through the audited application migration utility and obtain an approved rollback plan first.',
      encrypted_rows;
  END IF;
END;
$rollback$;

DROP FUNCTION IF EXISTS app.fn_staff_payout_bank_encrypt_backfill(uuid,bytea,varchar,char);

ALTER TABLE app.staff_payout_bank_revision
  DROP CONSTRAINT IF EXISTS ck_staff_payout_bank_encryption_pair;
ALTER TABLE app.staff_payout_bank_revision
  DROP COLUMN IF EXISTS account_number_last4,
  DROP COLUMN IF EXISTS account_number_key_id,
  DROP COLUMN IF EXISTS account_number_ciphertext;

ALTER TABLE app.staff_payout_bank_revision
  ALTER COLUMN account_number SET NOT NULL,
  ADD CONSTRAINT staff_payout_bank_revision_account_number_check
    CHECK (length(btrim(account_number)) BETWEEN 6 AND 34 AND btrim(account_number) !~ '[^0-9]');

-- Restore the original append-only behavior after a safe, empty-data rollback.
CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_immutable()
RETURNS trigger LANGUAGE plpgsql AS $bank_immutable$
BEGIN
  RAISE EXCEPTION 'STAFF_PAYOUT_BANK_IMMUTABLE: Payout account revisions and decisions are append-only.'
    USING ERRCODE='23514';
END $bank_immutable$;

GRANT SELECT,INSERT,UPDATE,DELETE ON app.staff_payout_bank_revision TO edu_app;

COMMIT;
