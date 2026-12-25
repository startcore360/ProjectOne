-- Rollback for 153. Removes the seeded notification code only when no notification uses it.
-- The exam-cycle and message repairs are data corrections and are deliberately not reversed:
-- reversing them would put approved timetables and delivered messages back into a broken state.
BEGIN;
DROP FUNCTION IF EXISTS app.fn_public_certificate_verify_by_number(text);
DELETE FROM ref.notification_template t
 WHERE t.trigger_code = 'COMMUNICATION_DISPATCH'
   AND NOT EXISTS (SELECT 1 FROM app.notification n WHERE n.trigger_code = t.trigger_code);
COMMIT;
