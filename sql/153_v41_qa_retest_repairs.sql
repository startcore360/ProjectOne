-- 153 · QA retest 22 Dec 2026 repairs. Idempotent: safe to run again.
--
-- 1. In-app messages (retest "Messages delivery"): InAppDispatchProvider writes app.notification with
--    trigger_code 'COMMUNICATION_DISPATCH', but app.notification.trigger_code has a foreign key to
--    ref.notification_template and that code was never seeded (142 seeded the approval/fee codes only),
--    so every in-app message failed with "Check provider health".
-- 2. Exam timetables (NEW-02): ApprovalInboxService never called ExamTimetableApprovalOutcomeHandler, so a
--    decided EXAM_TIMETABLE approval left its exam cycle at PENDING_APPROVAL. The code is fixed; this applies
--    the outcome the handler would have applied to cycles already decided (approved -> SCHEDULED,
--    rejected/cancelled -> DRAFT), exactly as ExamTimetableApprovalOutcomeHandler does.
-- 3. In-app messages that failed for reason 1 are queued once more so the recipients receive them.

BEGIN;

INSERT INTO ref.notification_template (trigger_code, title_template, default_channels, priority_class, is_optional)
VALUES ('COMMUNICATION_DISPATCH', 'New EDU 360 message', ARRAY['IN_APP'], 'NORMAL', false)
ON CONFLICT DO NOTHING;

UPDATE app.exam_cycle c
   SET status = CASE WHEN r.status = 'APPROVED' THEN 'SCHEDULED' ELSE 'DRAFT' END,
       approval_request_id = CASE WHEN r.status = 'APPROVED' THEN c.approval_request_id ELSE NULL END,
       updated_at = now(),
       row_version = c.row_version + 1
  FROM app.approval_request r
 WHERE r.tenant_id = c.tenant_id
   AND r.approval_request_id = c.approval_request_id
   AND r.process_code = 'EXAM_TIMETABLE'
   AND r.subject_type = 'EXAM_CYCLE'
   AND r.status IN ('APPROVED', 'REJECTED', 'CANCELLED')
   AND c.status = 'PENDING_APPROVAL';

WITH retry AS (
    UPDATE app.message_dispatch d
       SET status = 'QUEUED', provider_state = 'PENDING', failure_reason = NULL, claimed_at = NULL
     WHERE d.channel = 'IN_APP'
       AND d.status = 'FAILED'
       AND d.recipient_user_id IS NOT NULL
       AND d.failure_reason = 'Message delivery could not be completed. Check provider health and contact Communications Operations.'
    RETURNING d.tenant_id, d.campaign_id
)
UPDATE app.communication_campaign c
   SET status = 'QUEUED'
  FROM retry
 WHERE c.tenant_id = retry.tenant_id AND c.id = retry.campaign_id AND c.status = 'FAILED';

-- 4. CI-026 (decided 22 Dec 2026): the public verify page also accepts the printed certificate NUMBER, not only
--    the long signed code. Numbers are unique per tenant only, so a number found in more than one tenant returns
--    nothing (the page then asks for the code). Same columns and limited disclosure as fn_public_certificate_verify;
--    the endpoint keeps its per-address rate limit. Exact match only, no pattern search.
CREATE OR REPLACE FUNCTION app.fn_public_certificate_verify_by_number(p_number text)
RETURNS TABLE(verification_status text, student_name text, program_name text, certificate_type text,
              issued_at timestamptz, institution_name text)
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path TO 'pg_catalog', 'app'
SET row_security TO 'off'
AS $$
 SELECT CASE WHEN ci.revoked_at IS NULL THEN 'VALID' ELSE 'REVOKED' END,
        sp.full_name,
        COALESCE(pr.program_name,'Not recorded'),
        ct.type,
        ci.issued_at,
        inst.institution_name
   FROM app.certificate_issuance ci
   JOIN app.certificate_request cr ON cr.tenant_id=ci.tenant_id AND cr.certificate_request_id=ci.certificate_request_id
   JOIN app.student_profile sp ON sp.tenant_id=cr.tenant_id AND sp.student_profile_id=cr.student_id
   LEFT JOIN app.program pr ON pr.tenant_id=sp.tenant_id AND pr.program_id=sp.program_id
   JOIN app.certificate_template ct ON ct.tenant_id=cr.tenant_id AND ct.certificate_template_id=cr.template_id
   JOIN app.institution inst ON inst.tenant_id=ci.tenant_id AND inst.institution_id=ci.institution_id
  WHERE ci.certificate_number = upper(btrim(p_number))
    AND (SELECT count(*) FROM app.certificate_issuance x WHERE x.certificate_number = upper(btrim(p_number))) = 1
$$;
REVOKE ALL ON FUNCTION app.fn_public_certificate_verify_by_number(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_public_certificate_verify_by_number(text) TO edu_app;

COMMIT;
