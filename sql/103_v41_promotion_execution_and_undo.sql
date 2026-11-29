-- C15 step 1: persist promotion preview decisions, isolated execution outcomes and guarded undo.
BEGIN;

ALTER TABLE app.promotion_run
    DROP CONSTRAINT IF EXISTS ck_promotion_run_status;
ALTER TABLE app.promotion_run
    ADD CONSTRAINT ck_promotion_run_status
    CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED',
                      'EXECUTED','PARTIAL_EXECUTED','REVERTED'));
ALTER TABLE app.promotion_run
    ADD COLUMN IF NOT EXISTS approved_by uuid,
    ADD COLUMN IF NOT EXISTS undo_until timestamptz,
    ADD COLUMN IF NOT EXISTS reverted_at timestamptz,
    ADD COLUMN IF NOT EXISTS execution_summary jsonb NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE app.promotion_run
    ADD CONSTRAINT ck_promotion_run_execution_summary
    CHECK (jsonb_typeof(execution_summary) = 'object'),
    ADD CONSTRAINT ck_promotion_run_approver_separation
    CHECK (approved_by IS NULL OR approved_by <> created_by),
    ADD CONSTRAINT ck_promotion_run_approved_actor_required
    CHECK (status NOT IN ('APPROVED','EXECUTED','PARTIAL_EXECUTED','REVERTED') OR approved_by IS NOT NULL);

ALTER TABLE app.promotion_run_item
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_decision;
ALTER TABLE app.promotion_run_item
    ADD CONSTRAINT ck_promotion_run_item_decision
    CHECK (decision IN ('PROMOTE','DETAIN','GRADUATE','LEFT_OUT'));
ALTER TABLE app.promotion_run_item
    ADD COLUMN IF NOT EXISTS result_percentage numeric(5,2),
    ADD COLUMN IF NOT EXISTS decision_reason text,
    ADD COLUMN IF NOT EXISTS overridden boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS execution_status text NOT NULL DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS execution_message text,
    ADD COLUMN IF NOT EXISTS executed_at timestamptz,
    ADD COLUMN IF NOT EXISTS previous_section_id uuid,
    ADD COLUMN IF NOT EXISTS previous_outcome text,
    ADD COLUMN IF NOT EXISTS previous_ended_on date,
    ADD COLUMN IF NOT EXISTS new_enrollment_id uuid,
    ADD COLUMN IF NOT EXISTS undone_at timestamptz,
    ADD COLUMN IF NOT EXISTS result_percentage numeric(6,2),
    ADD COLUMN IF NOT EXISTS decision_reason text,
    ADD COLUMN IF NOT EXISTS overridden boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS previous_student_status text,
    ADD COLUMN IF NOT EXISTS previous_student_status_reason text;

ALTER TABLE app.promotion_run_item
    ADD CONSTRAINT ck_promotion_run_item_result_percentage
    CHECK (result_percentage IS NULL OR result_percentage BETWEEN 0 AND 100),
    ADD CONSTRAINT ck_promotion_run_item_decision_reason
    CHECK (decision_reason IS NULL OR char_length(decision_reason) BETWEEN 1 AND 500),
    ADD CONSTRAINT ck_promotion_run_item_override_reason
    CHECK (NOT overridden OR decision_reason IS NOT NULL),
    ADD CONSTRAINT ck_promotion_run_item_execution_status
    CHECK (execution_status IN ('PENDING','SUCCEEDED','FAILED','UNDONE')),
    ADD CONSTRAINT ck_promotion_run_item_execution_message
    CHECK (execution_message IS NULL OR char_length(execution_message) <= 500),
    ADD CONSTRAINT ck_promotion_run_item_target_section
    CHECK ((decision IN ('PROMOTE','DETAIN') AND target_section_id IS NOT NULL)
        OR (decision IN ('GRADUATE','LEFT_OUT') AND target_section_id IS NULL)),
    ADD CONSTRAINT ck_promotion_run_item_decision_reason
    CHECK (decision_reason IS NULL OR char_length(decision_reason) BETWEEN 1 AND 500),
    ADD CONSTRAINT ck_promotion_run_item_result_percentage
    CHECK (result_percentage IS NULL OR result_percentage BETWEEN 0 AND 100),
    ADD CONSTRAINT ck_promotion_run_item_override_reason
    CHECK (NOT overridden OR (decision_reason IS NOT NULL AND char_length(btrim(decision_reason)) > 0)),
    ADD CONSTRAINT ck_promotion_run_item_previous_outcome
    CHECK (previous_outcome IS NULL OR previous_outcome IN
           ('IN_PROGRESS','PROMOTED','DETAINED','WITHDRAWN','TRANSFERRED','DROPPED','GRADUATED'));

CREATE INDEX IF NOT EXISTS ix_promotion_run_item_execution
    ON app.promotion_run_item (tenant_id,institution_id,promotion_run_id,execution_status);

COMMENT ON COLUMN app.promotion_run.approved_by IS
    'Distinct user account that approved this run; must differ from created_by.';
COMMENT ON COLUMN app.promotion_run.undo_until IS
    'Seven-day undo deadline; undo is additionally blocked by new-section attendance or marks.';
COMMENT ON COLUMN app.promotion_run.execution_summary IS
    'Aggregate counts and plain-language per-student outcome totals; contains no student PII.';
COMMENT ON COLUMN app.promotion_run_item.execution_status IS
    'Per-student outcome so one failed enrollment never blocks other students.';
COMMENT ON COLUMN app.promotion_run_item.previous_section_id IS
    'Original section captured for safe reversal.';
COMMENT ON COLUMN app.promotion_run_item.new_enrollment_id IS
    'New enrollment created by a successful promotion; null for detained or failed students.';

COMMIT;
