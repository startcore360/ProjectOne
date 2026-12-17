BEGIN;
DROP TABLE IF EXISTS app.hall_ticket_override;
DROP FUNCTION IF EXISTS app.fn_hall_ticket_override_immutable();
DROP TABLE IF EXISTS app.hall_ticket_check_policy;
COMMIT;
