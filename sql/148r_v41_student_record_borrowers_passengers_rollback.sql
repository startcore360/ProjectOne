-- Rollback of 148. Refused while any row is recorded only by the student record (it would lose its borrower/passenger).
BEGIN;
DO $$
BEGIN
 IF EXISTS (SELECT 1 FROM app.book_circulation WHERE borrower_user_id IS NULL)
    OR EXISTS (SELECT 1 FROM app.library_reservation WHERE borrower_user_id IS NULL)
    OR EXISTS (SELECT 1 FROM app.transport_allocation WHERE passenger_user_id IS NULL) THEN
  RAISE EXCEPTION 'ROLLBACK_148_BLOCKED: rows exist for students without a sign-in account';
 END IF;
END $$;

DROP VIEW IF EXISTS app.v_student_library_dues_flag;
CREATE VIEW app.v_student_library_dues_flag WITH (security_invoker=true) AS
 SELECT c.tenant_id,c.institution_id,c.borrower_user_id AS student_id,
        bool_or(c.returned_at IS NULL OR c.status IN ('ISSUED','OVERDUE','LOST')
          OR COALESCE(f.outstanding,0)>0) AS has_library_dues,
        COALESCE(sum(COALESCE(f.outstanding,0) +
          CASE WHEN c.returned_at IS NULL
               THEN app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
                    CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)
               ELSE 0 END),0)::numeric(12,2) AS outstanding_fine_balance
 FROM app.book_circulation c
 LEFT JOIN (SELECT circulation_id,sum(amount-amount_paid-waived_amount) AS outstanding
            FROM app.library_fine WHERE status='OUTSTANDING' GROUP BY circulation_id) f
   ON f.circulation_id=c.id
 GROUP BY c.tenant_id,c.institution_id,c.borrower_user_id;
GRANT SELECT ON app.v_student_library_dues_flag TO edu_app,edu_report;

DROP VIEW IF EXISTS app.v_library_overdue;
CREATE VIEW app.v_library_overdue AS
 SELECT c.tenant_id,c.institution_id,c.id AS circulation_id,c.book_id,b.title,c.copy_id,
        c.borrower_user_id,c.borrower_role,c.due_date,
        GREATEST(0,current_date-c.due_date) AS calendar_days_overdue,
        GREATEST(0,app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
          CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)-COALESCE(w.waived_amount,0)) AS accrued_fine
 FROM app.book_circulation c
 JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
 LEFT JOIN LATERAL (SELECT sum(f.waived_amount) AS waived_amount FROM app.library_fine f
   WHERE f.tenant_id=c.tenant_id AND f.institution_id=c.institution_id AND f.circulation_id=c.id) w ON true
 WHERE c.returned_at IS NULL AND c.due_date<current_date;
GRANT SELECT ON app.v_library_overdue TO edu_app,edu_report;

DROP VIEW IF EXISTS app.v_transport_route_manifest;
CREATE VIEW app.v_transport_route_manifest AS
 SELECT r.tenant_id,r.institution_id,r.id AS route_id,r.route_name,r.vehicle_number,
        r.driver_name,r.driver_phone,r.total_capacity,r.allocated_seats,
        s.id AS stop_id,s.stop_name,s.stop_order,s.pickup_time,s.drop_time,
        a.passenger_user_id,COALESCE(a.pickup_stop_id,a.stop_id) AS pickup_stop_id,a.drop_stop_id
 FROM app.transport_route r
 JOIN app.route_stop s ON s.tenant_id=r.tenant_id AND s.institution_id=r.institution_id
  AND s.route_id=r.id
 LEFT JOIN app.transport_allocation a ON a.tenant_id=r.tenant_id
  AND a.institution_id=r.institution_id AND a.route_id=r.id AND a.status='ACTIVE'
  AND (COALESCE(a.pickup_stop_id,a.stop_id)=s.id OR a.drop_stop_id=s.id);
GRANT SELECT ON app.v_transport_route_manifest TO edu_app,edu_report;

CREATE OR REPLACE VIEW app.v_student_transport_unlinked_dues
WITH (security_invoker=true) AS
 SELECT a.tenant_id,a.institution_id,sp.student_profile_id,
        count(*)::bigint AS unlinked_allocations,
        COALESCE(sum(s.fee_amount),0)::numeric(14,2) AS unlinked_fee_amount
 FROM app.transport_allocation a
 JOIN app.student_profile sp ON sp.tenant_id=a.tenant_id AND sp.user_account_id=a.passenger_user_id
 JOIN app.route_stop s ON s.tenant_id=a.tenant_id AND s.institution_id=a.institution_id
  AND s.id=a.stop_id
 LEFT JOIN app.transport_fee_link l ON l.tenant_id=a.tenant_id
  AND l.transport_allocation_id=a.id
 WHERE a.status='ACTIVE' AND s.fee_amount>0 AND l.id IS NULL
 GROUP BY a.tenant_id,a.institution_id,sp.student_profile_id;
GRANT SELECT ON app.v_student_transport_unlinked_dues TO edu_app,edu_report;

DROP INDEX IF EXISTS app.uq_transport_active_student_passenger;
DROP INDEX IF EXISTS app.ix_book_circulation_student;
ALTER TABLE app.book_circulation     DROP CONSTRAINT IF EXISTS ck_book_circulation_borrower_present;
ALTER TABLE app.library_reservation  DROP CONSTRAINT IF EXISTS ck_library_reservation_borrower_present;
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS ck_transport_allocation_passenger_present;
ALTER TABLE app.book_circulation     DROP COLUMN IF EXISTS borrower_student_profile_id;
ALTER TABLE app.library_reservation  DROP COLUMN IF EXISTS borrower_student_profile_id;
ALTER TABLE app.transport_allocation DROP COLUMN IF EXISTS passenger_student_profile_id;
ALTER TABLE app.message_dispatch     DROP COLUMN IF EXISTS recipient_student_profile_id;
ALTER TABLE app.book_circulation     ALTER COLUMN borrower_user_id SET NOT NULL;
ALTER TABLE app.library_reservation  ALTER COLUMN borrower_user_id SET NOT NULL;
ALTER TABLE app.transport_allocation ALTER COLUMN passenger_user_id SET NOT NULL;
COMMIT;
