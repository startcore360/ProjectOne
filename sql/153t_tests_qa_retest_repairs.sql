BEGIN;
DO $$
BEGIN
    -- Messages: the in-app dispatch code must exist, or app.notification's foreign key refuses every message.
    IF NOT EXISTS (SELECT 1 FROM ref.notification_template WHERE trigger_code = 'COMMUNICATION_DISPATCH') THEN
        RAISE EXCEPTION 'QA_153: COMMUNICATION_DISPATCH notification template missing';
    END IF;

    -- NEW-02: no exam cycle may still wait for an exam-timetable approval that was already decided.
    IF EXISTS (
        SELECT 1 FROM app.exam_cycle c
          JOIN app.approval_request r ON r.tenant_id = c.tenant_id AND r.approval_request_id = c.approval_request_id
         WHERE c.status = 'PENDING_APPROVAL'
           AND r.process_code = 'EXAM_TIMETABLE'
           AND r.status IN ('APPROVED', 'REJECTED', 'CANCELLED')
    ) THEN
        RAISE EXCEPTION 'QA_153: exam cycle still PENDING_APPROVAL after its approval was decided';
    END IF;
END $$;
ROLLBACK;
