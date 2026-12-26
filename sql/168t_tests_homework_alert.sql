-- 168: the homework alert code exists once.
DO $t$
BEGIN
  IF (SELECT count(*) FROM ref.notification_template WHERE trigger_code = 'HOMEWORK_PUBLISHED' AND is_optional) <> 1 THEN
    RAISE EXCEPTION '168t-01: HOMEWORK_PUBLISHED must be registered';
  END IF;
END;
$t$;
