-- C19 — daily engagement activity, append-only badges and shared class goals.
-- All source activity is materialized by the application job; no personal data is stored in logs.
BEGIN;

INSERT INTO ref.setting_definition
    (setting_key,value_type,default_value,allowed_scope_levels,validation,owner_action_code,is_overridable,source_ref)
VALUES
    ('engagement.enabled','BOOLEAN','false'::jsonb,ARRAY['INSTITUTION'],'{}'::jsonb,'STRUCTURE_MANAGE',false,'C19')
ON CONFLICT (setting_key) DO NOTHING;

CREATE TABLE app.engagement_daily_activity (
    tenant_id uuid NOT NULL,
    engagement_daily_activity_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    subject_kind text NOT NULL,
    subject_id uuid NOT NULL,
    activity_kind text NOT NULL,
    activity_date date NOT NULL,
    qualifies boolean NOT NULL,
    excused boolean NOT NULL DEFAULT false,
    quantity integer NOT NULL DEFAULT 0,
    success_count integer NOT NULL DEFAULT 0,
    current_streak integer NOT NULL DEFAULT 0,
    best_streak integer NOT NULL DEFAULT 0,
    computed_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_engagement_daily_activity PRIMARY KEY (tenant_id,engagement_daily_activity_id),
    CONSTRAINT uq_engagement_daily_activity UNIQUE
        (tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date),
    CONSTRAINT fk_engagement_daily_activity_tenant
        FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_engagement_daily_activity_institution
        FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
    CONSTRAINT ck_engagement_daily_subject_kind CHECK (subject_kind IN ('STUDENT','STAFF')),
    CONSTRAINT ck_engagement_daily_activity_kind CHECK
        (activity_kind IN ('ATTENDANCE','HOMEWORK_ON_TIME','LIBRARY_ON_TIME','TEACHER_MARKING','TEACHER_HOMEWORK_CHECK')),
    CONSTRAINT ck_engagement_daily_counts CHECK
        (quantity>=0 AND success_count>=0 AND success_count<=quantity),
    CONSTRAINT ck_engagement_daily_streak CHECK (current_streak>=0 AND best_streak>=current_streak)
);
CREATE INDEX ix_engagement_daily_subject
    ON app.engagement_daily_activity(tenant_id,institution_id,subject_kind,subject_id,activity_kind,activity_date DESC);
CREATE INDEX ix_engagement_daily_date
    ON app.engagement_daily_activity(tenant_id,institution_id,activity_date,activity_kind);

CREATE TABLE app.engagement_badge_award (
    tenant_id uuid NOT NULL,
    engagement_badge_award_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    subject_kind text NOT NULL,
    subject_id uuid NOT NULL,
    badge_code text NOT NULL,
    earned_on date NOT NULL,
    reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    CONSTRAINT pk_engagement_badge_award PRIMARY KEY (tenant_id,engagement_badge_award_id),
    CONSTRAINT uq_engagement_badge_award UNIQUE
        (tenant_id,institution_id,subject_kind,subject_id,badge_code),
    CONSTRAINT fk_engagement_badge_tenant
        FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_engagement_badge_institution
        FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
    CONSTRAINT ck_engagement_badge_subject_kind CHECK (subject_kind IN ('STUDENT','STAFF')),
    CONSTRAINT ck_engagement_badge_code CHECK (badge_code ~ '^[A-Z0-9_]{3,80}$'),
    CONSTRAINT ck_engagement_badge_reason CHECK (char_length(btrim(reason)) BETWEEN 1 AND 240)
);
CREATE INDEX ix_engagement_badge_subject
    ON app.engagement_badge_award(tenant_id,institution_id,subject_kind,subject_id,earned_on DESC);
CREATE TRIGGER trg_engagement_badge_append_only
    BEFORE UPDATE OR DELETE ON app.engagement_badge_award
    FOR EACH ROW EXECUTE FUNCTION app.fn_append_only();

CREATE TABLE app.engagement_class_goal (
    tenant_id uuid NOT NULL,
    engagement_class_goal_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    section_id uuid,
    program_id uuid,
    semester_id uuid,
    goal_month date NOT NULL,
    target_attendance_percent numeric(5,2) NOT NULL DEFAULT 90.00,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_engagement_class_goal PRIMARY KEY (tenant_id,engagement_class_goal_id),
    CONSTRAINT fk_engagement_class_goal_tenant
        FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_engagement_class_goal_institution
        FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_engagement_class_goal_section
        FOREIGN KEY (tenant_id,institution_id,section_id) REFERENCES app.section(tenant_id,institution_id,section_id) ON DELETE RESTRICT,
    CONSTRAINT fk_engagement_class_goal_program
        FOREIGN KEY (tenant_id,institution_id,program_id) REFERENCES app.program(tenant_id,institution_id,program_id) ON DELETE RESTRICT,
    CONSTRAINT fk_engagement_class_goal_semester
        FOREIGN KEY (tenant_id,institution_id,semester_id) REFERENCES app.semester(tenant_id,institution_id,semester_id) ON DELETE RESTRICT,
    CONSTRAINT ck_engagement_class_goal_scope CHECK (
        (section_id IS NOT NULL AND program_id IS NULL AND semester_id IS NULL)
        OR (section_id IS NULL AND program_id IS NOT NULL AND semester_id IS NOT NULL)),
    CONSTRAINT ck_engagement_class_goal_month CHECK (extract(day FROM goal_month)=1),
    CONSTRAINT ck_engagement_class_goal_target CHECK (target_attendance_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_engagement_class_goal_version CHECK (row_version>=1),
    CONSTRAINT ck_engagement_class_goal_updated CHECK (updated_at>=created_at)
);
CREATE UNIQUE INDEX uq_engagement_goal_section
    ON app.engagement_class_goal(tenant_id,institution_id,section_id,goal_month) WHERE section_id IS NOT NULL;
CREATE UNIQUE INDEX uq_engagement_goal_program_semester
    ON app.engagement_class_goal(tenant_id,institution_id,program_id,semester_id,goal_month) WHERE program_id IS NOT NULL;
CREATE INDEX ix_engagement_class_goal_month
    ON app.engagement_class_goal(tenant_id,institution_id,goal_month,section_id,program_id,semester_id);

DO $c19$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['engagement_daily_activity','engagement_badge_award','engagement_class_goal'] LOOP
        EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
        EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
        EXECUTE format('DROP POLICY IF EXISTS p_tenant ON app.%I',t);
        EXECUTE format('DROP POLICY IF EXISTS p_institution ON app.%I',t);
        EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
        EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
    END LOOP;
END $c19$;

CREATE TRIGGER trg_touch BEFORE UPDATE ON app.engagement_class_goal
    FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

GRANT SELECT,INSERT ON app.engagement_daily_activity TO edu_app;
GRANT SELECT ON app.engagement_daily_activity TO edu_report;
GRANT SELECT,INSERT ON app.engagement_badge_award TO edu_app;
GRANT SELECT ON app.engagement_badge_award TO edu_report;
GRANT SELECT,INSERT,UPDATE ON app.engagement_class_goal TO edu_app;
GRANT SELECT ON app.engagement_class_goal TO edu_report;

COMMIT;
