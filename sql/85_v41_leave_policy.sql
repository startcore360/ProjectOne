BEGIN;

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

CREATE UNIQUE INDEX uq_staff_leave_policy_scope
    ON app.staff_leave_policy (tenant_id, institution_id, staff_category, leave_type_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_leave_balance_staff_type_year
    ON app.leave_balance (tenant_id, staff_profile_id, leave_type_id, leave_year);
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

    SELECT CASE
             WHEN upper(COALESCE(p.employment_type, '')) = 'CONTRACT' THEN 'CONTRACT'
             WHEN upper(COALESCE(sa.designation, '')) ~ '(TEACHER|FACULTY|PROFESSOR|LECTURER|HOD|HEAD.?OF.?DEPARTMENT)' THEN 'TEACHING'
             ELSE 'NON_TEACHING'
           END
      INTO v_category
      FROM app.staff_profile p
      JOIN app.staff_assignment sa
        ON sa.tenant_id = p.tenant_id AND sa.staff_profile_id = p.staff_profile_id
       AND sa.institution_id = NEW.institution_id AND sa.status = 'ACTIVE'
     WHERE p.tenant_id = NEW.tenant_id AND p.staff_profile_id = NEW.staff_profile_id
     ORDER BY sa.effective_from DESC
     LIMIT 1;

    IF v_category IS NOT NULL THEN
        SELECT policy.can_go_negative INTO v_can_go_negative
          FROM app.staff_leave_policy policy
         WHERE policy.tenant_id = NEW.tenant_id
           AND policy.institution_id = NEW.institution_id
           AND policy.leave_type_id = NEW.leave_type_id
           AND policy.staff_category = v_category
           AND policy.is_active;
    END IF;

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
