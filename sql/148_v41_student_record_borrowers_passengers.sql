-- 148: Library, Transport and Messages work for every student through the student record, not only students
-- who have a sign-in account. A school usually keeps student login off, so before this no student could borrow a
-- book, take a transport seat or be messaged, and certificate No-Dues refused every student without an account
-- ("no linked library borrower account").
--
-- Rule: a student is always recorded by app.student_profile (the new *_student_profile_id column). If that student
-- also has a sign-in account, the account id is stored as well, so their in-app access keeps working. Staff stay
-- recorded by their sign-in account only. At least one of the two must be present.
-- Rollback: 148r_...
BEGIN;

-- ---------------------------------------------------------------- columns
ALTER TABLE app.book_circulation    ADD COLUMN IF NOT EXISTS borrower_student_profile_id uuid;
ALTER TABLE app.library_reservation ADD COLUMN IF NOT EXISTS borrower_student_profile_id uuid;
ALTER TABLE app.transport_allocation ADD COLUMN IF NOT EXISTS passenger_student_profile_id uuid;
ALTER TABLE app.message_dispatch    ADD COLUMN IF NOT EXISTS recipient_student_profile_id uuid;

ALTER TABLE app.book_circulation     ALTER COLUMN borrower_user_id DROP NOT NULL;
ALTER TABLE app.library_reservation  ALTER COLUMN borrower_user_id DROP NOT NULL;
ALTER TABLE app.transport_allocation ALTER COLUMN passenger_user_id DROP NOT NULL;

-- ---------------------------------------------------------------- back-fill existing student rows
UPDATE app.book_circulation c SET borrower_student_profile_id=sp.student_profile_id
  FROM app.student_profile sp
 WHERE sp.tenant_id=c.tenant_id AND sp.user_account_id=c.borrower_user_id AND c.borrower_student_profile_id IS NULL;
UPDATE app.library_reservation r SET borrower_student_profile_id=sp.student_profile_id
  FROM app.student_profile sp
 WHERE sp.tenant_id=r.tenant_id AND sp.user_account_id=r.borrower_user_id AND r.borrower_student_profile_id IS NULL;
UPDATE app.transport_allocation a SET passenger_student_profile_id=sp.student_profile_id
  FROM app.student_profile sp
 WHERE sp.tenant_id=a.tenant_id AND sp.user_account_id=a.passenger_user_id AND a.passenger_student_profile_id IS NULL;
UPDATE app.message_dispatch d SET recipient_student_profile_id=sp.student_profile_id
  FROM app.student_profile sp
 WHERE sp.tenant_id=d.tenant_id AND sp.user_account_id=d.recipient_user_id AND d.recipient_student_profile_id IS NULL;

-- ---------------------------------------------------------------- rules
DO $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_book_circulation_borrower_present') THEN
  ALTER TABLE app.book_circulation ADD CONSTRAINT ck_book_circulation_borrower_present
   CHECK (borrower_user_id IS NOT NULL OR borrower_student_profile_id IS NOT NULL);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_library_reservation_borrower_present') THEN
  ALTER TABLE app.library_reservation ADD CONSTRAINT ck_library_reservation_borrower_present
   CHECK (borrower_user_id IS NOT NULL OR borrower_student_profile_id IS NOT NULL);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_transport_allocation_passenger_present') THEN
  ALTER TABLE app.transport_allocation ADD CONSTRAINT ck_transport_allocation_passenger_present
   CHECK (passenger_user_id IS NOT NULL OR passenger_student_profile_id IS NOT NULL);
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_book_circulation_student') THEN
  ALTER TABLE app.book_circulation ADD CONSTRAINT fk_book_circulation_student
   FOREIGN KEY (tenant_id, borrower_student_profile_id) REFERENCES app.student_profile(tenant_id, student_profile_id) ON DELETE RESTRICT;
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_library_reservation_student') THEN
  ALTER TABLE app.library_reservation ADD CONSTRAINT fk_library_reservation_student
   FOREIGN KEY (tenant_id, borrower_student_profile_id) REFERENCES app.student_profile(tenant_id, student_profile_id) ON DELETE RESTRICT;
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_transport_allocation_student') THEN
  ALTER TABLE app.transport_allocation ADD CONSTRAINT fk_transport_allocation_student
   FOREIGN KEY (tenant_id, passenger_student_profile_id) REFERENCES app.student_profile(tenant_id, student_profile_id) ON DELETE RESTRICT;
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_message_dispatch_student') THEN
  ALTER TABLE app.message_dispatch ADD CONSTRAINT fk_message_dispatch_student
   FOREIGN KEY (tenant_id, recipient_student_profile_id) REFERENCES app.student_profile(tenant_id, student_profile_id) ON DELETE RESTRICT;
 END IF;
END $$;

-- One active seat per student, like the existing one-active-seat rule per sign-in account.
CREATE UNIQUE INDEX IF NOT EXISTS uq_transport_active_student_passenger
  ON app.transport_allocation(tenant_id, institution_id, passenger_student_profile_id)
  WHERE status='ACTIVE' AND passenger_student_profile_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_book_circulation_student
  ON app.book_circulation(tenant_id, institution_id, borrower_student_profile_id)
  WHERE borrower_student_profile_id IS NOT NULL;

-- ---------------------------------------------------------------- views (existing columns kept, new ones appended)
-- No-Dues reads this by student_profile_id now. student_id stays the sign-in account (null for a student without one).
CREATE OR REPLACE VIEW app.v_student_library_dues_flag WITH (security_invoker=true) AS
 SELECT c.tenant_id,c.institution_id,c.borrower_user_id AS student_id,
        bool_or(c.returned_at IS NULL OR c.status IN ('ISSUED','OVERDUE','LOST')
          OR COALESCE(f.outstanding,0)>0) AS has_library_dues,
        COALESCE(sum(COALESCE(f.outstanding,0) +
          CASE WHEN c.returned_at IS NULL
               THEN app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
                    CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)
               ELSE 0 END),0)::numeric(12,2) AS outstanding_fine_balance,
        c.borrower_student_profile_id AS student_profile_id
 FROM app.book_circulation c
 LEFT JOIN (SELECT circulation_id,sum(amount-amount_paid-waived_amount) AS outstanding
            FROM app.library_fine WHERE status='OUTSTANDING' GROUP BY circulation_id) f
   ON f.circulation_id=c.id
 GROUP BY c.tenant_id,c.institution_id,c.borrower_user_id,c.borrower_student_profile_id;
GRANT SELECT ON app.v_student_library_dues_flag TO edu_app,edu_report;

CREATE OR REPLACE VIEW app.v_library_overdue AS
 SELECT c.tenant_id,c.institution_id,c.id AS circulation_id,c.book_id,b.title,c.copy_id,
        c.borrower_user_id,c.borrower_role,c.due_date,
        GREATEST(0,current_date-c.due_date) AS calendar_days_overdue,
        GREATEST(0,app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date,
          CASE WHEN c.borrower_role='STUDENT' THEN 'STUDENT' ELSE 'STAFF' END)-COALESCE(w.waived_amount,0)) AS accrued_fine,
        c.borrower_student_profile_id
 FROM app.book_circulation c
 JOIN app.library_catalog b ON b.id=c.book_id AND b.tenant_id=c.tenant_id
 LEFT JOIN LATERAL (SELECT sum(f.waived_amount) AS waived_amount FROM app.library_fine f
   WHERE f.tenant_id=c.tenant_id AND f.institution_id=c.institution_id AND f.circulation_id=c.id) w ON true
 WHERE c.returned_at IS NULL AND c.due_date<current_date;
GRANT SELECT ON app.v_library_overdue TO edu_app,edu_report;

CREATE OR REPLACE VIEW app.v_transport_route_manifest AS
 SELECT r.tenant_id,r.institution_id,r.id AS route_id,r.route_name,r.vehicle_number,
        r.driver_name,r.driver_phone,r.total_capacity,r.allocated_seats,
        s.id AS stop_id,s.stop_name,s.stop_order,s.pickup_time,s.drop_time,
        a.passenger_user_id,COALESCE(a.pickup_stop_id,a.stop_id) AS pickup_stop_id,a.drop_stop_id,
        a.passenger_student_profile_id
 FROM app.transport_route r
 JOIN app.route_stop s ON s.tenant_id=r.tenant_id AND s.institution_id=r.institution_id
  AND s.route_id=r.id
 LEFT JOIN app.transport_allocation a ON a.tenant_id=r.tenant_id
  AND a.institution_id=r.institution_id AND a.route_id=r.id AND a.status='ACTIVE'
  AND (COALESCE(a.pickup_stop_id,a.stop_id)=s.id OR a.drop_stop_id=s.id);
GRANT SELECT ON app.v_transport_route_manifest TO edu_app,edu_report;

-- Students are found by the student record, so a student without a sign-in account is counted too.
CREATE OR REPLACE VIEW app.v_student_transport_unlinked_dues
WITH (security_invoker=true) AS
 SELECT a.tenant_id,a.institution_id,sp.student_profile_id,
        count(*)::bigint AS unlinked_allocations,
        COALESCE(sum(s.fee_amount),0)::numeric(14,2) AS unlinked_fee_amount
 FROM app.transport_allocation a
 JOIN app.student_profile sp ON sp.tenant_id=a.tenant_id AND sp.student_profile_id=a.passenger_student_profile_id
 JOIN app.route_stop s ON s.tenant_id=a.tenant_id AND s.institution_id=a.institution_id
  AND s.id=a.stop_id
 LEFT JOIN app.transport_fee_link l ON l.tenant_id=a.tenant_id
  AND l.transport_allocation_id=a.id
 WHERE a.status='ACTIVE' AND s.fee_amount>0 AND l.id IS NULL
 GROUP BY a.tenant_id,a.institution_id,sp.student_profile_id;
GRANT SELECT ON app.v_student_transport_unlinked_dues TO edu_app,edu_report;

COMMIT;
