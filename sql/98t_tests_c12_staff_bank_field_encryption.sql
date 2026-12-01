-- C12 bank field-encryption schema contract. No key material or account number is used.
DO $tests$
DECLARE
  v_cipher_type text;
  v_key_type text;
  v_legacy_nullable text;
  v_constraint boolean;
BEGIN
  SELECT data_type INTO v_cipher_type
    FROM information_schema.columns
   WHERE table_schema='app' AND table_name='staff_payout_bank_revision'
     AND column_name='account_number_ciphertext';
  SELECT data_type INTO v_key_type
    FROM information_schema.columns
   WHERE table_schema='app' AND table_name='staff_payout_bank_revision'
     AND column_name='account_number_key_id';
  SELECT is_nullable INTO v_legacy_nullable
    FROM information_schema.columns
   WHERE table_schema='app' AND table_name='staff_payout_bank_revision'
     AND column_name='account_number';
  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid='app.staff_payout_bank_revision'::regclass
       AND conname='ck_staff_payout_bank_encryption_pair'
  ) INTO v_constraint;

  IF v_cipher_type <> 'bytea' OR v_key_type <> 'character varying'
     OR v_legacy_nullable <> 'NO' OR NOT v_constraint THEN
    RAISE EXCEPTION 'DB-C12-98-01: encrypted bank storage metadata contract is incomplete';
  END IF;
  IF EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema='app' AND table_name='staff_payout_bank_revision'
       AND column_name IN ('account_number_ciphertext','account_number_key_id')
       AND column_default IS NOT NULL
  ) THEN
    RAISE EXCEPTION 'DB-C12-98-02: encryption columns must not have unsafe placeholder defaults';
  END IF;
END;
$tests$;
