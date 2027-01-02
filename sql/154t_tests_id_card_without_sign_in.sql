BEGIN;
DO $$
BEGIN
    -- A card no longer needs a sign-in account.
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'app' AND table_name = 'id_card_issuance'
           AND column_name = 'user_id' AND is_nullable = 'NO'
    ) THEN
        RAISE EXCEPTION 'QA_154: id_card_issuance.user_id must be optional';
    END IF;

    -- One active card per person is enforced on the profile, not the account.
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'app' AND indexname = 'uq_id_card_active_student') THEN
        RAISE EXCEPTION 'QA_154: one-active-card-per-student index missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'app' AND indexname = 'uq_id_card_active_staff') THEN
        RAISE EXCEPTION 'QA_154: one-active-card-per-staff index missing';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'app' AND indexname = 'uq_id_card_active_user') THEN
        RAISE EXCEPTION 'QA_154: the old per-account index must be gone';
    END IF;

    -- Card holder is still exactly one student OR one staff profile (sql/71 check kept).
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid = 'app.id_card_issuance'::regclass AND contype = 'c'
           AND pg_get_constraintdef(oid) LIKE '%student_profile_id IS NOT NULL%staff_profile_id IS NOT NULL%'
    ) THEN
        RAISE EXCEPTION 'QA_154: exactly-one-holder check missing';
    END IF;
END $$;
ROLLBACK;
