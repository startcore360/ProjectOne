-- Rollback of 168. Stops with a foreign key error if homework alerts were already sent; those must be kept.
BEGIN;
DELETE FROM ref.notification_template WHERE trigger_code = 'HOMEWORK_PUBLISHED';
COMMIT;
