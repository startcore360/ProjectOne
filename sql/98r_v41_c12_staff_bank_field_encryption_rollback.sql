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

ALTER TABLE app.staff_payout_bank_revision
  DROP CONSTRAINT IF EXISTS ck_staff_payout_bank_encryption_pair;
ALTER TABLE app.staff_payout_bank_revision
  DROP COLUMN IF EXISTS account_number_key_id,
  DROP COLUMN IF EXISTS account_number_ciphertext;

COMMIT;
