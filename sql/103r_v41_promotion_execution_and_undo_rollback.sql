-- Rollback C15 migration 103. Run only after promotion execution data has been archived.
BEGIN;
DROP INDEX IF EXISTS app.ix_promotion_run_item_execution;
ALTER TABLE app.promotion_run_item
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_target_section,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_override_reason,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_decision_reason,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_result_percentage,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_previous_outcome,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_override_reason,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_result_percentage,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_decision_reason,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_execution_message,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_execution_status;
ALTER TABLE app.promotion_run_item
    DROP COLUMN IF EXISTS overridden,
    DROP COLUMN IF EXISTS decision_reason,
    DROP COLUMN IF EXISTS result_percentage,
    DROP COLUMN IF EXISTS undone_at,
    DROP COLUMN IF EXISTS overridden,
    DROP COLUMN IF EXISTS decision_reason,
    DROP COLUMN IF EXISTS result_percentage,
    DROP COLUMN IF EXISTS previous_student_status_reason,
    DROP COLUMN IF EXISTS previous_student_status,
    DROP COLUMN IF EXISTS new_enrollment_id,
    DROP COLUMN IF EXISTS previous_ended_on,
    DROP COLUMN IF EXISTS previous_outcome,
    DROP COLUMN IF EXISTS previous_section_id,
    DROP COLUMN IF EXISTS executed_at,
    DROP COLUMN IF EXISTS execution_message,
    DROP COLUMN IF EXISTS execution_status;
ALTER TABLE app.promotion_run_item
    DROP CONSTRAINT IF EXISTS ck_promotion_run_item_decision;
ALTER TABLE app.promotion_run_item
    ADD CONSTRAINT ck_promotion_run_item_decision
    CHECK (decision IN ('PROMOTE','LEFT_OUT'));
ALTER TABLE app.promotion_run
    DROP CONSTRAINT IF EXISTS ck_promotion_run_execution_summary,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_approver_separation,
    DROP CONSTRAINT IF EXISTS ck_promotion_run_approved_actor_required;
ALTER TABLE app.promotion_run
    DROP COLUMN IF EXISTS execution_summary,
    DROP COLUMN IF EXISTS reverted_at,
    DROP COLUMN IF EXISTS undo_until,
    DROP COLUMN IF EXISTS approved_by;
ALTER TABLE app.promotion_run
    DROP CONSTRAINT IF EXISTS ck_promotion_run_status;
ALTER TABLE app.promotion_run
    ADD CONSTRAINT ck_promotion_run_status
    CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','EXECUTED'));
COMMIT;
