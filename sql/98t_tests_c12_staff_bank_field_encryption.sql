-- C12 bank field-encryption schema contract. No key material or account number is used.
DO $tests$
DECLARE
  v_cipher_type text;
  v_key_type text;
  v_legacy_nullable text;
  v_last4_type text;
  v_constraint boolean;
  v_backfill_function boolean;
  v_update_grant boolean;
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
  SELECT data_type INTO v_last4_type
    FROM information_schema.columns
   WHERE table_schema='app' AND table_name='staff_payout_bank_revision'
     AND column_name='account_number_last4';
  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid='app.staff_payout_bank_revision'::regclass
       AND conname='ck_staff_payout_bank_encryption_pair'
  ) INTO v_constraint;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
     WHERE n.nspname='app' AND p.proname='fn_staff_payout_bank_encrypt_backfill'
  ) INTO v_backfill_function;
  SELECT has_table_privilege('edu_app','app.staff_payout_bank_revision','UPDATE')
    INTO v_update_grant;

  IF v_cipher_type <> 'bytea' OR v_key_type <> 'character varying'
     OR v_legacy_nullable <> 'YES' OR v_last4_type <> 'character'
     OR NOT v_constraint OR NOT v_backfill_function OR v_update_grant THEN
    RAISE EXCEPTION 'DB-C12-98-01: encrypted bank storage/backfill contract is incomplete';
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
