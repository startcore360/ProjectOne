-- C18 / 109 rollback. Run only after dependent C18 services have been stopped.
BEGIN;
DROP TABLE IF EXISTS app.community_moderation_queue;
DROP TABLE IF EXISTS app.community_moderation_log;
DROP TABLE IF EXISTS app.community_word_filter;
DROP TABLE IF EXISTS app.community_post_report;
DROP TABLE IF EXISTS app.community_comment;
DROP TABLE IF EXISTS app.community_post_reaction;
DROP TABLE IF EXISTS app.community_post_student_tag;
DROP TABLE IF EXISTS app.community_photo_consent_event;
DROP TABLE IF EXISTS app.community_post_attachment;
DROP TABLE IF EXISTS app.community_post;
DROP FUNCTION IF EXISTS app.fn_community_flag_text();
DROP FUNCTION IF EXISTS app.fn_community_comment_rate_limit();
DROP FUNCTION IF EXISTS app.fn_community_scan_guard();
DROP FUNCTION IF EXISTS app.fn_community_tag_consent_guard();
DROP FUNCTION IF EXISTS app.fn_community_has_photo_consent(uuid,uuid,text);
COMMIT;
