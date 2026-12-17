BEGIN;

-- Owner decision (2026-12-04): only the MAIN guardian of a student has a sign-in. The other guardians
-- (up to three in all) are listed as contacts. A contact has no login, so guardian_profile.user_account_id
-- may be empty. Everything that lets a guardian see a child joins on this column, so a contact can never
-- sign in or see anything: no row matches.
ALTER TABLE app.guardian_profile ALTER COLUMN user_account_id DROP NOT NULL;

COMMENT ON COLUMN app.guardian_profile.user_account_id IS
  'Sign-in of this guardian. Empty for a contact-only guardian (only the main guardian has a login).';

COMMIT;
