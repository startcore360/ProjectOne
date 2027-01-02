BEGIN;
-- Rollback of 156. Refuses when papers were already submitted, so no approval trail is lost silently.
DO $$
BEGIN
    IF to_regclass('app.exam_paper_submission') IS NOT NULL
       AND EXISTS (SELECT 1 FROM app.exam_paper_submission) THEN
        RAISE EXCEPTION 'ROLLBACK_156_BLOCKED: exam paper submissions exist; archive them before rolling back';
    END IF;
END $$;
DROP TABLE IF EXISTS app.exam_paper_submission;
DELETE FROM ref.notification_template t
 WHERE t.trigger_code = 'GRADING_SCHEME_CHANGED'
   AND NOT EXISTS (SELECT 1 FROM app.notification n WHERE n.trigger_code = t.trigger_code);
COMMIT;
