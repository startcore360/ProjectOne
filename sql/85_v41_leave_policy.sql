BEGIN;

ALTER TABLE app.staff_profile
    ADD COLUMN staff_category text;
ALTER TABLE app.staff_profile
    ADD CONSTRAINT ck_staff_profile_staff_category
    CHECK (staff_category IS NULL OR staff_category IN ('TEACHING','NON_TEACHING','CONTRACT'));
COMMENT ON COLUMN app.staff_profile.staff_category IS
    'Explicit staff leave category; set by an institution Admin. NULL blocks leave-policy actions until classified.';

-- C5: leave policy is owned by an institution and staff category.
-- CONTRACT is separate from teaching/non-teaching so contract staff can receive
-- a distinct policy regardless of their teaching assignment.
CREATE TABLE app.staff_leave_policy (
    tenant_id uuid NOT NULL,
    staff_leave_policy_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    staff_category text NOT NULL,
    leave_type_id uuid NOT NULL,
    days_per_year numeric(5,1),
    days_per_month numeric(5,2),
    leave_year_start_month smallint NOT NULL DEFAULT 4,
    carry_forward_limit numeric(5,1) NOT NULL DEFAULT 0,
    encashment_allowed boolean NOT NULL DEFAULT false,
    can_go_negative boolean NOT NULL DEFAULT false,
    document_required_after_days numeric(5,1),
    half_day_allowed boolean NOT NULL DEFAULT true,
    count_weekends boolean NOT NULL DEFAULT false,
    count_holidays boolean NOT NULL DEFAULT false,
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_staff_leave_policy PRIMARY KEY (tenant_id, staff_leave_policy_id),
    CONSTRAINT ck_staff_leave_policy_category CHECK (staff_category IN ('TEACHING','NON_TEACHING','CONTRACT')),
    CONSTRAINT ck_staff_leave_policy_entitlement CHECK (
        (days_per_year IS NOT NULL AND days_per_month IS NULL)
        OR (days_per_year IS NULL AND days_per_month IS NOT NULL)
    ),
    CONSTRAINT ck_staff_leave_policy_days_year CHECK (days_per_year IS NULL OR (days_per_year >= 0 AND days_per_year * 2 = floor(days_per_year * 2))),
    CONSTRAINT ck_staff_leave_policy_days_month CHECK (days_per_month IS NULL OR (days_per_month >= 0 AND days_per_month * 2 = floor(days_per_month * 2))),
    CONSTRAINT ck_staff_leave_policy_year_month CHECK (leave_year_start_month BETWEEN 1 AND 12),
    CONSTRAINT ck_staff_leave_policy_carry CHECK (carry_forward_limit >= 0 AND carry_forward_limit * 2 = floor(carry_forward_limit * 2)),
    CONSTRAINT ck_staff_leave_policy_document CHECK (document_required_after_days IS NULL OR (document_required_after_days >= 0 AND document_required_after_days * 2 = floor(document_required_after_days * 2))),
    CONSTRAINT ck_staff_leave_policy_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_staff_leave_policy_updated CHECK (updated_at >= created_at),
    CONSTRAINT fk_staff_leave_policy_tenant FOREIGN KEY (tenant_id)
        REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_policy_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_policy_leave_type FOREIGN KEY (tenant_id, institution_id, leave_type_id)
        REFERENCES app.leave_type (tenant_id, institution_id, leave_type_id) ON DELETE RESTRICT,
    CONSTRAINT uq_staff_leave_policy_tid UNIQUE (tenant_id, staff_leave_policy_id)
);

ALTER TABLE app.leave_balance
    ADD COLUMN balance_state text NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE app.leave_balance
    ADD CONSTRAINT ck_leave_balance_state
    CHECK (balance_state IN ('ACTIVE','MERGED','REVIEW_REQUIRED'));

CREATE TABLE app.leave_balance_duplicate_report (
    tenant_id uuid NOT NULL,
    report_id uuid NOT NULL,
    source_leave_balance_id uuid NOT NULL,
    institution_id uuid,
    staff_profile_id uuid NOT NULL,
    leave_type_id uuid NOT NULL,
    leave_year smallint NOT NULL,
    credited_days numeric(5,1) NOT NULL,
    used_days numeric(5,1) NOT NULL,
    credited_by uuid NOT NULL,
    source_created_at timestamptz NOT NULL,
    source_created_by uuid NOT NULL,
    source_updated_at timestamptz NOT NULL,
    source_updated_by uuid NOT NULL,
    source_row_version integer NOT NULL,
    resolution_status text NOT NULL,
    resolution_note text NOT NULL,
    detected_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_leave_balance_duplicate_report PRIMARY KEY (tenant_id,report_id),
    CONSTRAINT uq_leave_balance_duplicate_report_source UNIQUE (tenant_id,source_leave_balance_id),
    CONSTRAINT ck_leave_balance_duplicate_report_status CHECK (resolution_status IN ('MERGED','REVIEW_REQUIRED')),
    CONSTRAINT fk_leave_balance_duplicate_report_tenant FOREIGN KEY (tenant_id)
        REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uq_staff_leave_policy_scope
    ON app.staff_leave_policy (tenant_id, institution_id, staff_category, leave_type_id);
CREATE INDEX ix_staff_leave_policy_active
    ON app.staff_leave_policy (tenant_id, institution_id, staff_category)
    WHERE is_active;

DROP TRIGGER IF EXISTS trg_touch ON app.staff_leave_policy;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.staff_leave_policy
    FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.staff_leave_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_leave_policy FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_leave_policy;
CREATE POLICY p_tenant ON app.staff_leave_policy
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
CREATE POLICY p_institution ON app.staff_leave_policy AS RESTRICTIVE
    USING (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
        OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
        OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));

GRANT SELECT, INSERT, UPDATE, DELETE ON app.staff_leave_policy TO edu_app;
GRANT SELECT ON app.staff_leave_policy TO edu_report;

GRANT SELECT,INSERT,UPDATE ON app.leave_balance_duplicate_report TO edu_app;
GRANT SELECT ON app.leave_balance_duplicate_report TO edu_report;
ALTER TABLE app.leave_balance_duplicate_report ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.leave_balance_duplicate_report FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.leave_balance_duplicate_report
    USING (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
    WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.leave_balance_duplicate_report AS RESTRICTIVE
    USING (institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL'
        OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
    WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL'
        OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));

-- Provision the seven standard staff leave types for each existing institution.
-- The institution creator is the existing actor stamp; no synthetic user or credential is created.
INSERT INTO app.leave_type (
    tenant_id, leave_type_id, institution_id, audience, leave_code, leave_name,
    tracks_balance, is_loss_of_pay, is_default, status, created_by, updated_by
)
SELECT i.tenant_id, gen_random_uuid(), i.institution_id, 'STAFF', d.leave_code, d.leave_name,
       d.tracks_balance, d.is_loss_of_pay, true, 'ACTIVE', i.created_by, i.updated_by
  FROM app.institution i
 CROSS JOIN (VALUES
    ('CASUAL','Casual leave',true,false),
    ('SICK','Sick leave',true,false),
    ('EARNED','Earned leave',true,false),
    ('MATERNITY','Maternity leave',true,false),
    ('PATERNITY','Paternity leave',true,false),
    ('COMP_OFF','Compensatory off',true,false),
    ('LOSS_OF_PAY','Loss of pay',false,true)
 ) AS d(leave_code,leave_name,tracks_balance,is_loss_of_pay)
 WHERE NOT EXISTS (
    SELECT 1 FROM app.leave_type existing
     WHERE existing.tenant_id=i.tenant_id AND existing.institution_id=i.institution_id
       AND existing.audience='STAFF' AND existing.leave_code=d.leave_code
 );

-- Seed only existing STAFF leave types. Defaults are deliberately conservative:
-- April leave year; casual 1/month; sick 6/year; earned 1/month with carry-forward;
-- maternity 180/year; paternity 15/year; comp-off and loss-of-pay start at zero.
-- Institutions can tune every value through the policy screen.
INSERT INTO app.staff_leave_policy (
    tenant_id, staff_leave_policy_id, institution_id, staff_category, leave_type_id,
    days_per_year, days_per_month, leave_year_start_month, carry_forward_limit,
    encashment_allowed, can_go_negative, document_required_after_days,
    half_day_allowed, count_weekends, count_holidays,
    created_by, updated_by
)
SELECT
    lt.tenant_id,
    gen_random_uuid(),
    lt.institution_id,
    category.staff_category,
    lt.leave_type_id,
    CASE
        WHEN upper(lt.leave_code) = 'SICK' THEN 6.0
        WHEN upper(lt.leave_code) IN ('MATERNITY','MATERNITY_PATERNITY') THEN 180.0
        WHEN upper(lt.leave_code) = 'PATERNITY' THEN 15.0
        WHEN upper(lt.leave_code) IN ('COMP_OFF','DUTY','LOSS_OF_PAY') THEN 0.0
        ELSE NULL
    END,
    CASE
        WHEN upper(lt.leave_code) IN ('CASUAL','EARNED') THEN 1.0
        ELSE NULL
    END,
    4,
    CASE WHEN upper(lt.leave_code) IN ('EARNED','COMP_OFF','DUTY') THEN 30.0 ELSE 0.0 END,
    upper(lt.leave_code) = 'EARNED',
    false,
    CASE WHEN upper(lt.leave_code) IN ('SICK','MATERNITY','MATERNITY_PATERNITY') THEN 2.0 ELSE NULL END,
    upper(lt.leave_code) NOT IN ('MATERNITY','PATERNITY','MATERNITY_PATERNITY'),
    false,
    false,
    lt.created_by,
    lt.updated_by
FROM app.leave_type lt
CROSS JOIN (VALUES ('TEACHING'), ('NON_TEACHING'), ('CONTRACT')) AS category(staff_category)
WHERE lt.audience = 'STAFF'
  AND lt.status = 'ACTIVE'
  AND upper(lt.leave_code) IN ('CASUAL','SICK','EARNED','MATERNITY','PATERNITY','MATERNITY_PATERNITY','COMP_OFF','DUTY','LOSS_OF_PAY')
ON CONFLICT (tenant_id, institution_id, staff_category, leave_type_id) DO NOTHING;

-- Snapshot every duplicate source row before reconciliation. Rows that cannot be
-- safely combined remain in the live table with REVIEW_REQUIRED state; no source
-- ledger row is deleted. Safe groups keep one ACTIVE canonical row and retain the
-- original duplicate rows as MERGED history.
CREATE OR REPLACE FUNCTION app.fn_reconcile_leave_balance_duplicates()
RETURNS void
LANGUAGE plpgsql
AS $fn$
DECLARE
    v_group record;
    v_ids uuid[];
    v_canonical uuid;
BEGIN
    FOR v_group IN
        SELECT tenant_id,staff_profile_id,leave_type_id,leave_year,
               count(*) AS row_count,
               count(DISTINCT institution_id)
                 + CASE WHEN count(*) FILTER (WHERE institution_id IS NULL)>0 THEN 1 ELSE 0 END
                 AS institution_variants,
               sum(credited_days) AS total_credited,
               sum(used_days) AS total_used
          FROM app.leave_balance
         WHERE balance_state='ACTIVE'
         GROUP BY tenant_id,staff_profile_id,leave_type_id,leave_year
        HAVING count(*)>1
    LOOP
        SELECT array_agg(leave_balance_id ORDER BY created_at,leave_balance_id)
          INTO v_ids
          FROM app.leave_balance
         WHERE tenant_id=v_group.tenant_id
           AND staff_profile_id=v_group.staff_profile_id
           AND leave_type_id=v_group.leave_type_id
           AND leave_year=v_group.leave_year
           AND balance_state='ACTIVE';

        INSERT INTO app.leave_balance_duplicate_report (
            tenant_id,report_id,source_leave_balance_id,institution_id,staff_profile_id,
            leave_type_id,leave_year,credited_days,used_days,credited_by,
            source_created_at,source_created_by,source_updated_at,source_updated_by,
            source_row_version,resolution_status,resolution_note
        )
        SELECT tenant_id,gen_random_uuid(),leave_balance_id,institution_id,staff_profile_id,
               leave_type_id,leave_year,credited_days,used_days,credited_by,
               created_at,created_by,updated_at,updated_by,row_version,
               CASE WHEN v_group.institution_variants=1
                          AND v_group.total_credited<=9999.9
                          AND v_group.total_used<=v_group.total_credited
                    THEN 'MERGED' ELSE 'REVIEW_REQUIRED' END,
               CASE WHEN v_group.institution_variants=1
                          AND v_group.total_credited<=9999.9
                          AND v_group.total_used<=v_group.total_credited
                    THEN 'Original source row retained here; values included in the canonical balance sum.'
                    ELSE 'Institution scope or aggregate amount is ambiguous; source rows retained for Admin/DBA review.'
               END
          FROM app.leave_balance
         WHERE tenant_id=v_group.tenant_id
           AND staff_profile_id=v_group.staff_profile_id
           AND leave_type_id=v_group.leave_type_id
           AND leave_year=v_group.leave_year
           AND balance_state='ACTIVE'
        ON CONFLICT (tenant_id,source_leave_balance_id) DO NOTHING;

        IF v_group.institution_variants=1
           AND v_group.total_credited<=9999.9
           AND v_group.total_used<=v_group.total_credited THEN
            v_canonical := v_ids[1];
            UPDATE app.leave_balance
               SET credited_days=v_group.total_credited,
                   used_days=v_group.total_used,
                   updated_at=now()
             WHERE tenant_id=v_group.tenant_id AND leave_balance_id=v_canonical;
            UPDATE app.leave_balance
               SET balance_state='MERGED',updated_at=now()
             WHERE tenant_id=v_group.tenant_id AND leave_balance_id=ANY(v_ids[2:array_length(v_ids,1)]);
        ELSE
            UPDATE app.leave_balance
               SET balance_state='REVIEW_REQUIRED',updated_at=now()
             WHERE tenant_id=v_group.tenant_id
               AND staff_profile_id=v_group.staff_profile_id
               AND leave_type_id=v_group.leave_type_id
               AND leave_year=v_group.leave_year
               AND balance_state='ACTIVE';
        END IF;
    END LOOP;
END;
$fn$;

-- The migration role owns this table. Temporarily remove FORCE so the owner can
-- inspect every tenant's legacy balances during the migration; restore FORCE before commit.
ALTER TABLE app.leave_balance NO FORCE ROW LEVEL SECURITY;
SELECT app.fn_reconcile_leave_balance_duplicates();
ALTER TABLE app.leave_balance FORCE ROW LEVEL SECURITY;

CREATE UNIQUE INDEX uq_leave_balance_staff_type_year_active
    ON app.leave_balance (tenant_id,staff_profile_id,leave_type_id,leave_year)
    WHERE balance_state='ACTIVE';

-- Replace the legacy hard ceiling (used_days <= credited_days) with a policy-aware
-- guard. Negative balances are possible only when the matching institution/category policy
-- explicitly permits them; absence of a policy always fails closed.
ALTER TABLE app.leave_balance DROP CONSTRAINT IF EXISTS ck_leave_balance_r1;

CREATE OR REPLACE FUNCTION app.fn_staff_leave_balance_policy_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $fn$
DECLARE
    v_category text;
    v_can_go_negative boolean;
BEGIN
    IF NEW.used_days <= NEW.credited_days THEN
        RETURN NEW;
    END IF;

    SELECT staff_category INTO v_category
      FROM app.staff_profile
     WHERE tenant_id = NEW.tenant_id AND staff_profile_id = NEW.staff_profile_id;

    IF v_category IS NULL THEN
        RAISE EXCEPTION 'STAFF_CATEGORY_REQUIRED: Set the staff category first on the staff profile before using this leave policy.'
            USING ERRCODE = '23514';
    END IF;

    SELECT policy.can_go_negative INTO v_can_go_negative
      FROM app.staff_leave_policy policy
     WHERE policy.tenant_id = NEW.tenant_id
       AND policy.institution_id = NEW.institution_id
       AND policy.leave_type_id = NEW.leave_type_id
       AND policy.staff_category = v_category
       AND policy.is_active;

    IF COALESCE(v_can_go_negative, false) IS NOT TRUE THEN
        RAISE EXCEPTION 'LEAVE_BALANCE_NEGATIVE_NOT_ALLOWED: policy does not allow a negative balance'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$fn$;

DROP TRIGGER IF EXISTS trg_staff_leave_balance_policy_guard ON app.leave_balance;
CREATE TRIGGER trg_staff_leave_balance_policy_guard
    BEFORE INSERT OR UPDATE OF credited_days, used_days, institution_id, staff_profile_id, leave_type_id
    ON app.leave_balance
    FOR EACH ROW EXECUTE FUNCTION app.fn_staff_leave_balance_policy_guard();

COMMIT;
