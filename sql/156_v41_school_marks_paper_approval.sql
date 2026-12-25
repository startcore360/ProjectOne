BEGIN;

-- School results, step A2 (QA retest 22 Dec): the spec's school marks chain (D1 Part II §7, AP-15/AP-16):
-- Subject Teacher enters -> Class Teacher reviews -> School Principal approves -> Principal or Admin publishes.
--
-- The marks screens keep writing app.exam_mark (T7). A teacher now SUBMITS one paper for one section; that
-- submission is the subject of a MARKS_SCHOOL approval request (ref.approval_chain_step 28/29: Class Teacher
-- reviews, own subject skipped -> School Principal). The final decision moves that section's marks to APPROVED
-- (read by the exam-cycle publish gate of migration 155) or REJECTED (sent back, with the reason).
--
-- Why a new table instead of app.marks_submission: marks_submission belongs to the D4 exam model and needs an
-- app.exam row; the marks entered by teachers live on app.exam_schedule (T7). Publishing is migration 155.

CREATE TABLE IF NOT EXISTS app.exam_paper_submission (
    tenant_id uuid NOT NULL,
    exam_paper_submission_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    exam_schedule_id uuid NOT NULL,
    section_id uuid NOT NULL,
    approval_request_id uuid NOT NULL,
    submitted_by_user_id uuid NOT NULL,
    status text NOT NULL DEFAULT 'SUBMITTED',
    decision_remark text,
    decided_by_user_id uuid,
    decided_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_exam_paper_submission PRIMARY KEY (tenant_id, exam_paper_submission_id),
    CONSTRAINT fk_exam_paper_submission_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution(tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_paper_submission_schedule FOREIGN KEY (tenant_id, exam_schedule_id)
        REFERENCES app.exam_schedule(tenant_id, exam_schedule_id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_paper_submission_section FOREIGN KEY (tenant_id, institution_id, section_id)
        REFERENCES app.section(tenant_id, institution_id, section_id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_paper_submission_request FOREIGN KEY (tenant_id, approval_request_id)
        REFERENCES app.approval_request(tenant_id, approval_request_id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_paper_submission_submitter FOREIGN KEY (tenant_id, submitted_by_user_id)
        REFERENCES app.user_account(tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_paper_submission_decider FOREIGN KEY (tenant_id, decided_by_user_id)
        REFERENCES app.user_account(tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_exam_paper_submission_status CHECK (status IN ('SUBMITTED','APPROVED','REJECTED','CANCELLED')),
    -- A sent-back paper always says why (AP rule: every rejection carries a remark).
    CONSTRAINT ck_exam_paper_submission_reason CHECK (status <> 'REJECTED' OR char_length(btrim(decision_remark)) >= 1),
    CONSTRAINT ck_exam_paper_submission_decided CHECK ((status IN ('SUBMITTED')) = (decided_at IS NULL)),
    CONSTRAINT ck_exam_paper_submission_remark CHECK (decision_remark IS NULL OR char_length(decision_remark) <= 1000),
    CONSTRAINT ck_exam_paper_submission_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_exam_paper_submission_upd CHECK (updated_at >= created_at)
);
COMMENT ON TABLE app.exam_paper_submission IS
    'One school exam paper submitted for one section, the subject of a MARKS_SCHOOL approval (Class Teacher, then Principal). Migration 156.';

-- One live submission per paper and section: a paper waiting or approved cannot be submitted again.
CREATE UNIQUE INDEX IF NOT EXISTS ux_exam_paper_submission_live
    ON app.exam_paper_submission (tenant_id, exam_schedule_id, section_id)
    WHERE status IN ('SUBMITTED','APPROVED');
CREATE INDEX IF NOT EXISTS ix_exam_paper_submission_request
    ON app.exam_paper_submission (tenant_id, approval_request_id);
CREATE INDEX IF NOT EXISTS ix_exam_paper_submission_submitter
    ON app.exam_paper_submission (tenant_id, submitted_by_user_id, status);

DROP TRIGGER IF EXISTS trg_touch ON app.exam_paper_submission;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.exam_paper_submission
    FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.exam_paper_submission ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.exam_paper_submission FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.exam_paper_submission;
CREATE POLICY p_tenant ON app.exam_paper_submission
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.exam_paper_submission;
CREATE POLICY p_institution ON app.exam_paper_submission AS RESTRICTIVE
    USING (current_setting('app.institution_scope', true) = 'ALL'
           OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (current_setting('app.institution_scope', true) = 'ALL'
           OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
GRANT SELECT, INSERT, UPDATE ON app.exam_paper_submission TO edu_app;

-- In-app notice to the Principal when the grading scheme changes (D1 §1360, C5).
INSERT INTO ref.notification_template (trigger_code, title_template, default_channels, priority_class, is_optional)
VALUES ('GRADING_SCHEME_CHANGED', 'Grading scheme changed', ARRAY['IN_APP'], 'NORMAL', false)
ON CONFLICT DO NOTHING;

COMMIT;
