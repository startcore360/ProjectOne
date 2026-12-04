BEGIN;

DROP FUNCTION IF EXISTS platform.fn_rate_limit_cleanup();
DROP FUNCTION IF EXISTS platform.fn_rate_limit_allow(uuid,text,text,integer,integer);
DROP TABLE IF EXISTS platform.request_rate_limit_bucket;

COMMIT;
