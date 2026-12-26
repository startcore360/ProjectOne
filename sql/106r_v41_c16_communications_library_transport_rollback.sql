-- Rollback for 106_v41_c16_communications_library_transport.sql.
BEGIN;
DROP VIEW IF EXISTS app.v_transport_route_manifest;
DROP INDEX IF EXISTS app.ix_transport_manifest;
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS ck_allocation_pickup_stop_matches;
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS fk_allocation_drop_stop_scope;
ALTER TABLE app.transport_allocation DROP CONSTRAINT IF EXISTS fk_allocation_pickup_stop_scope;
ALTER TABLE app.transport_allocation DROP COLUMN IF EXISTS drop_stop_id;
ALTER TABLE app.transport_allocation DROP COLUMN IF EXISTS pickup_stop_id;
ALTER TABLE app.route_stop DROP COLUMN IF EXISTS fee_structure_reference;
ALTER TABLE app.transport_route DROP COLUMN IF EXISTS driver_user_id;
ALTER TABLE app.vehicle DROP COLUMN IF EXISTS driver_user_id;

DROP VIEW IF EXISTS app.v_library_overdue;
CREATE OR REPLACE VIEW app.v_student_library_dues_flag WITH (security_invoker=true) AS
 SELECT c.tenant_id,c.institution_id,c.borrower_user_id AS student_id,
        bool_or(c.returned_at IS NULL OR c.status IN ('ISSUED','OVERDUE','LOST')
          OR COALESCE(f.outstanding,0)>0) AS has_library_dues,
        COALESCE(sum(COALESCE(f.outstanding,0) +
          CASE WHEN c.returned_at IS NULL
               THEN app.fn_library_fine_amount(c.tenant_id,c.institution_id,c.due_date)
               ELSE 0 END),0)::numeric(12,2) AS outstanding_fine_balance
 FROM app.book_circulation c
 LEFT JOIN (SELECT circulation_id,sum(amount-amount_paid) AS outstanding
            FROM app.library_fine WHERE status='OUTSTANDING' GROUP BY circulation_id) f
   ON f.circulation_id=c.id
 GROUP BY c.tenant_id,c.institution_id,c.borrower_user_id;
GRANT SELECT ON app.v_student_library_dues_flag TO edu_app,edu_report;
-- After the view above no longer reads the column.
ALTER TABLE app.library_fine DROP CONSTRAINT IF EXISTS ck_library_fine_waived_amount;
ALTER TABLE app.library_fine DROP COLUMN IF EXISTS waived_amount;
DROP INDEX IF EXISTS app.ix_book_circulation_overdue;
ALTER TABLE app.book_circulation DROP CONSTRAINT IF EXISTS ck_book_circulation_renewal_count;
ALTER TABLE app.book_circulation DROP COLUMN IF EXISTS renewal_count;
DROP FUNCTION IF EXISTS app.fn_library_fine_amount(uuid,uuid,date,text);
DROP TABLE IF EXISTS app.library_fine_waiver;
DROP INDEX IF EXISTS app.uq_library_fine_scope_c16;
DROP TABLE IF EXISTS app.library_member_fine_policy;

ALTER TABLE app.message_template DROP CONSTRAINT IF EXISTS ck_message_template_variables;
ALTER TABLE app.message_template DROP COLUMN IF EXISTS supported_variables;
ALTER TABLE app.message_dispatch DROP CONSTRAINT IF EXISTS ck_message_dispatch_provider_state;
ALTER TABLE app.message_dispatch DROP CONSTRAINT IF EXISTS ck_message_dispatch_recipient_group;
ALTER TABLE app.message_dispatch DROP COLUMN IF EXISTS failure_code;
ALTER TABLE app.message_dispatch DROP COLUMN IF EXISTS provider_name;
ALTER TABLE app.message_dispatch DROP COLUMN IF EXISTS provider_state;
ALTER TABLE app.message_dispatch DROP COLUMN IF EXISTS recipient_group;
ALTER TABLE app.message_dispatch DROP COLUMN IF EXISTS dispatched_by_user_id;
DROP TABLE IF EXISTS app.communication_opt_out;

DROP INDEX IF EXISTS app.ix_notice_audience;
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS ck_notice_target_kind;
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS ck_notice_target_reference;
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS notice_target_check;
ALTER TABLE app.notice_target DROP CONSTRAINT IF EXISTS notice_target_target_kind_check;
ALTER TABLE app.notice_target ADD CONSTRAINT notice_target_target_kind_check
 CHECK(target_kind IN ('ROLE','DEPARTMENT','CLASS','INSTITUTION'));
ALTER TABLE app.notice_target ADD CONSTRAINT notice_target_check
 CHECK((target_kind='ROLE' AND role_code IS NOT NULL) OR (target_kind<>'ROLE' AND target_id IS NOT NULL));
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_approval_reason;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_approval_pair;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_audience_kind;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_status;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_status
 CHECK(status IN ('DRAFT','PUBLISHED','ARCHIVED'));
ALTER TABLE app.notice_bulletin DROP COLUMN IF EXISTS approved_reason;
ALTER TABLE app.notice_bulletin DROP COLUMN IF EXISTS approved_at;
ALTER TABLE app.notice_bulletin DROP COLUMN IF EXISTS approved_by_user_id;
ALTER TABLE app.notice_bulletin DROP COLUMN IF EXISTS approval_required;
ALTER TABLE app.notice_bulletin DROP COLUMN IF EXISTS audience_id;
ALTER TABLE app.notice_bulletin DROP COLUMN IF EXISTS audience_kind;
COMMIT;
