-- C8: reporting projections over canonical fee invoices, allocations and ledger records.
BEGIN;

CREATE OR REPLACE VIEW app.v_fee_collection_detail
WITH (security_invoker = true)
AS
SELECT p.tenant_id,
       p.institution_id,
       (p.paid_at AT TIME ZONE 'Asia/Kolkata')::date AS collection_date,
       p.method AS payment_method,
       sp.student_profile_id,
       sp.full_name AS student_name,
       COALESCE(sc.class_name, pr.program_name) AS class_or_program,
       py.label AS program_year,
       sem.label AS semester,
       pa.allocated_amount AS collected_amount
  FROM app.payment p
  JOIN app.payment_allocation pa
    ON pa.tenant_id=p.tenant_id AND pa.payment_id=p.payment_id
  JOIN app.student_installment si
    ON si.tenant_id=pa.tenant_id
   AND si.student_installment_id=pa.student_installment_id
  JOIN app.fee_assignment fa
    ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id
  JOIN app.student_enrollment e
    ON e.tenant_id=fa.tenant_id AND e.enrollment_id=fa.enrollment_id
  JOIN app.student_profile sp
    ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
  JOIN app.fee_structure fs
    ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id
  LEFT JOIN app.school_class sc
    ON sc.tenant_id=fs.tenant_id AND sc.class_id=fs.class_id
  LEFT JOIN app.semester sem
    ON sem.tenant_id=fs.tenant_id AND sem.semester_id=fs.semester_id
  LEFT JOIN app.program_year py
    ON py.tenant_id=fs.tenant_id AND py.program_year_id=COALESCE(fs.program_year_id, sem.program_year_id)
  LEFT JOIN app.program pr
    ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
 WHERE p.status='PAID'
   AND p.paid_at IS NOT NULL;

CREATE OR REPLACE VIEW app.v_fee_dues_detail
WITH (security_invoker = true)
AS
SELECT inv.tenant_id,
       inv.institution_id,
       inv.student_fee_account_id,
       inv.student_profile_id,
       sp.full_name AS student_name,
       sp.student_code,
       inv.invoice_id,
       inv.installment_no,
       inv.due_date,
       inv.base_amount,
       inv.concession_amount,
       inv.scholarship_amount,
       inv.late_fee_amount,
       inv.paid_amount,
       inv.outstanding_amount,
       inv.status,
       COALESCE(sc.class_name, pr.program_name) AS class_or_program,
       py.label AS program_year,
       sem.label AS semester
  FROM app.v_fee_invoice inv
  JOIN app.student_profile sp
    ON sp.tenant_id=inv.tenant_id AND sp.student_profile_id=inv.student_profile_id
  LEFT JOIN LATERAL (
      SELECT e.section_id
        FROM app.student_enrollment e
       WHERE e.tenant_id=inv.tenant_id
         AND e.student_profile_id=inv.student_profile_id
         AND e.institution_id=inv.institution_id
         AND e.outcome='IN_PROGRESS'
       ORDER BY e.started_on DESC, e.created_at DESC
       LIMIT 1
  ) current_enrollment ON true
  LEFT JOIN app.section s
    ON s.tenant_id=inv.tenant_id AND s.section_id=current_enrollment.section_id
  LEFT JOIN app.school_class sc
    ON sc.tenant_id=s.tenant_id AND sc.class_id=s.class_id
  LEFT JOIN app.semester sem
    ON sem.tenant_id=s.tenant_id AND sem.semester_id=s.semester_id
  LEFT JOIN app.program_year py
    ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
  LEFT JOIN app.program pr
    ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
 WHERE inv.outstanding_amount > 0;

CREATE INDEX IF NOT EXISTS ix_payment_paid_report
    ON app.payment (tenant_id, institution_id, paid_at, method)
    WHERE status='PAID' AND paid_at IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_student_installment_due_report
    ON app.student_installment (tenant_id, institution_id, due_date, student_fee_account_id)
    WHERE status='UNPAID';

COMMENT ON VIEW app.v_fee_collection_detail IS
    'C8 collection reporting projection. Amounts are canonical payment allocations; no parallel collection ledger.';
COMMENT ON VIEW app.v_fee_dues_detail IS
    'C8 overdue-first dues projection over the canonical v_fee_invoice read model.';

GRANT SELECT ON app.v_fee_collection_detail, app.v_fee_dues_detail TO edu_app, edu_report;

COMMIT;
