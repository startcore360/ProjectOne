BEGIN;

-- C12 / C6 follow-up: add authenticated-encryption storage without discarding
-- legacy plaintext. The controlled JDK backfill performs the data conversion;
-- this migration never stores encryption key material.
ALTER TABLE app.staff_payout_bank_revision
  ADD COLUMN account_number_ciphertext bytea,
  ADD COLUMN account_number_key_id varchar(100),
  ADD COLUMN account_number_last4 char(4);

ALTER TABLE app.staff_payout_bank_revision
  ALTER COLUMN account_number DROP NOT NULL,
  DROP CONSTRAINT staff_payout_bank_revision_account_number_check;

ALTER TABLE app.staff_payout_bank_revision
  ADD CONSTRAINT ck_staff_payout_bank_encryption_pair
  CHECK (
    (
      account_number IS NOT NULL
      AND account_number_ciphertext IS NULL
      AND account_number_key_id IS NULL
      AND account_number_last4 IS NULL
      AND length(btrim(account_number)) BETWEEN 6 AND 34
      AND btrim(account_number) !~ '[^0-9]'
    )
    OR
    (
      account_number IS NULL
      AND account_number_ciphertext IS NOT NULL
      AND octet_length(account_number_ciphertext) >= 29
      AND account_number_key_id IS NOT NULL
      AND length(btrim(account_number_key_id)) BETWEEN 1 AND 100
      AND account_number_last4 ~ '^[0-9]{4}$'
    )
  );

COMMENT ON COLUMN app.staff_payout_bank_revision.account_number_ciphertext IS
  'C12 AES-GCM ciphertext for the payout account number. Legacy plaintext remains only until the controlled JDK backfill runs.';
COMMENT ON COLUMN app.staff_payout_bank_revision.account_number_key_id IS
  'C12 key identifier used to decrypt account_number_ciphertext; never stores key material.';
COMMENT ON COLUMN app.staff_payout_bank_revision.account_number_last4 IS
  'C12 last four digits used only for masked Admin views; not sufficient to reconstruct the account number.';

-- Preserve append-only revisions except for the narrowly shaped, tenant-scoped
-- plaintext-to-ciphertext conversion and key rotation performed by the utility.
CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_immutable()
RETURNS trigger
LANGUAGE plpgsql
AS $bank_immutable$
BEGIN
  IF TG_OP = 'UPDATE'
     AND TG_TABLE_NAME = 'staff_payout_bank_revision'
     AND current_setting('app.bank_encryption_backfill', true) = 'on'
     AND NEW.account_number IS NULL
     AND NEW.account_number_ciphertext IS NOT NULL
     AND octet_length(NEW.account_number_ciphertext) >= 29
     AND NEW.account_number_key_id IS NOT NULL
     AND length(btrim(NEW.account_number_key_id)) BETWEEN 1 AND 100
     AND NEW.account_number_last4 ~ '^[0-9]{4}$'
     AND (
       (
         OLD.account_number IS NOT NULL
         AND OLD.account_number_ciphertext IS NULL
         AND NEW.account_number_last4 = right(OLD.account_number, 4)
       )
       OR
       (
         OLD.account_number IS NULL
         AND OLD.account_number_ciphertext IS NOT NULL
         AND NEW.account_number_last4 = OLD.account_number_last4
         AND NEW.account_number_key_id IS DISTINCT FROM OLD.account_number_key_id
       )
     )
     AND (to_jsonb(NEW) - ARRAY['account_number','account_number_ciphertext','account_number_key_id','account_number_last4'])
         = (to_jsonb(OLD) - ARRAY['account_number','account_number_ciphertext','account_number_key_id','account_number_last4']) THEN
    RETURN NEW;
  END IF;

  RAISE EXCEPTION 'STAFF_PAYOUT_BANK_IMMUTABLE: Payout account revisions and decisions are append-only except the controlled C12 encryption backfill.'
    USING ERRCODE = '23514';
END;
$bank_immutable$;

CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_encrypt_backfill(
  p_revision_id uuid,
  p_ciphertext bytea,
  p_key_id varchar,
  p_last4 char(4)
)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, app
AS $bank_backfill$
DECLARE
  v_tenant_id uuid;
BEGIN
  v_tenant_id := NULLIF(current_setting('app.tenant_id', true), '')::uuid;
  IF v_tenant_id IS NULL THEN
    RAISE EXCEPTION 'BANK_ENCRYPTION_TENANT_CONTEXT_REQUIRED'
      USING ERRCODE = '42501';
  END IF;

  IF p_ciphertext IS NULL
     OR octet_length(p_ciphertext) < 29
     OR p_key_id IS NULL
     OR length(btrim(p_key_id)) NOT BETWEEN 1 AND 100
     OR p_last4 IS NULL
     OR p_last4 !~ '^[0-9]{4}$' THEN
    RAISE EXCEPTION 'BANK_ENCRYPTION_BACKFILL_ARGUMENT_INVALID'
      USING ERRCODE = '22023';
  END IF;

  PERFORM set_config('app.bank_encryption_backfill', 'on', true);
  UPDATE app.staff_payout_bank_revision
     SET account_number = NULL,
         account_number_ciphertext = p_ciphertext,
         account_number_key_id = p_key_id,
         account_number_last4 = p_last4
   WHERE tenant_id = v_tenant_id
     AND staff_payout_bank_revision_id = p_revision_id
     AND (
       (account_number IS NOT NULL AND account_number_ciphertext IS NULL)
       OR
       (
         account_number IS NULL
         AND account_number_ciphertext IS NOT NULL
         AND account_number_key_id IS DISTINCT FROM p_key_id
       )
     );

  RETURN FOUND;
END;
$bank_backfill$;

REVOKE ALL ON FUNCTION app.fn_staff_payout_bank_encrypt_backfill(uuid,bytea,varchar,char) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_staff_payout_bank_encrypt_backfill(uuid,bytea,varchar,char) TO edu_app;

-- Bank revisions remain immutable to normal application SQL. The only write
-- route is the SECURITY DEFINER backfill function above.
REVOKE UPDATE, DELETE ON app.staff_payout_bank_revision FROM edu_app;

COMMIT;
