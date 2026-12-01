BEGIN;

-- C12 / C6 follow-up: prepare authenticated-encryption storage without discarding
-- or rewriting the legacy plaintext value. The JDK AES-GCM backfill/cutover must
-- be performed by the controlled application migration utility before plaintext
-- is retired. This SQL migration deliberately does not invent or persist a key.
ALTER TABLE app.staff_payout_bank_revision
  ADD COLUMN account_number_ciphertext bytea,
  ADD COLUMN account_number_key_id varchar(100);

ALTER TABLE app.staff_payout_bank_revision
  ADD CONSTRAINT ck_staff_payout_bank_encryption_pair
  CHECK (
    (account_number_ciphertext IS NULL AND account_number_key_id IS NULL)
    OR
    (account_number_ciphertext IS NOT NULL
      AND octet_length(account_number_ciphertext) >= 29
      AND account_number_key_id IS NOT NULL
      AND length(btrim(account_number_key_id)) BETWEEN 1 AND 100)
  );

COMMENT ON COLUMN app.staff_payout_bank_revision.account_number_ciphertext IS
  'C12 AES-GCM ciphertext for the payout account number. NULL until the controlled JDK migration utility encrypts the legacy value.';
COMMENT ON COLUMN app.staff_payout_bank_revision.account_number_key_id IS
  'C12 key identifier used to decrypt account_number_ciphertext; never stores key material.';

COMMIT;
