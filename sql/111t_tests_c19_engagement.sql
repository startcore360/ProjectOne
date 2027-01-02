-- C19 SQL contract tests. Authored for the reviewer; not run by this agent.
DO $c19_test$
DECLARE v_count integer; t text;
BEGIN
    IF to_regclass('app.engagement_daily_activity') IS NULL
       OR to_regclass('app.engagement_badge_award') IS NULL
       OR to_regclass('app.engagement_class_goal') IS NULL THEN
        RAISE EXCEPTION 'C19_SCHEMA_MISSING: engagement tables must exist';
    END IF;

    SELECT count(*) INTO v_count
      FROM pg_constraint
     WHERE conrelid='app.engagement_daily_activity'::regclass
       AND conname IN ('uq_engagement_daily_activity','ck_engagement_daily_subject_kind',
                       'ck_engagement_daily_activity_kind','ck_engagement_daily_counts','ck_engagement_daily_streak');
    IF v_count<>5 THEN RAISE EXCEPTION 'C19_DAILY_CONSTRAINTS_MISSING'; END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_trigger
                    WHERE tgrelid='app.engagement_badge_award'::regclass
                      AND tgname='trg_engagement_badge_append_only' AND NOT tgisinternal) THEN
        RAISE EXCEPTION 'C19_BADGE_APPEND_ONLY_TRIGGER_MISSING';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.engagement_daily_activity'::regclass AND relrowsecurity AND relforcerowsecurity)
       OR NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.engagement_badge_award'::regclass AND relrowsecurity AND relforcerowsecurity)
       OR NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.engagement_class_goal'::regclass AND relrowsecurity AND relforcerowsecurity) THEN
        RAISE EXCEPTION 'C19_RLS_NOT_FORCED';
    END IF;

    FOREACH t IN ARRAY ARRAY['engagement_daily_activity','engagement_badge_award','engagement_class_goal'] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_tenant')
           OR NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_institution') THEN
            RAISE EXCEPTION 'C19_TENANT_OR_INSTITUTION_POLICY_MISSING: %',t;
        END IF;
    END LOOP;

    IF NOT EXISTS (SELECT 1 FROM ref.setting_definition
                    WHERE setting_key='engagement.enabled' AND value_type='BOOLEAN'
                      AND default_value='false'::jsonb AND allowed_scope_levels @> ARRAY['INSTITUTION']) THEN
        RAISE EXCEPTION 'C19_FEATURE_SETTING_DEFINITION_MISSING';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                    WHERE conrelid='app.engagement_badge_award'::regclass
                      AND conname='uq_engagement_badge_award') THEN
        RAISE EXCEPTION 'C19_BADGE_IDEMPOTENCY_CONSTRAINT_MISSING';
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema='app' AND table_name='engagement_class_goal'
                  AND column_name='target_attendance_percent' AND column_default IS NOT NULL) THEN
        RAISE EXCEPTION 'C19_CLASS_GOAL_MUST_BE_EXPLICITLY_CONFIGURED';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_engagement_goal_section')
       OR NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_engagement_goal_program_semester')
       OR NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.engagement_class_goal'::regclass
                       AND conname='ck_engagement_class_goal_scope') THEN
        RAISE EXCEPTION 'C19_CLASS_GOAL_SCOPE_OR_IDEMPOTENCY_MISSING';
    END IF;
END $c19_test$;
