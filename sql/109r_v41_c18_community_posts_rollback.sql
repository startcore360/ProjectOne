-- C18 / 109 rollback. Run only after dependent C18 services have been stopped.
BEGIN;
DROP TABLE IF EXISTS app.community_moderation_queue;
DROP TABLE IF EXISTS app.community_moderation_log;
DROP TABLE IF EXISTS app.community_word_filter;
DROP TABLE IF EXISTS app.community_comment_report;
DROP TABLE IF EXISTS app.community_post_report;
DROP TABLE IF EXISTS app.community_comment;
DROP TABLE IF EXISTS app.community_post_reaction;
DROP TABLE IF EXISTS app.community_post_student_tag;
DROP TABLE IF EXISTS app.community_photo_consent_event;
DROP TABLE IF EXISTS app.community_post_attachment;
DROP TRIGGER IF EXISTS trg_community_resolve_post_queue ON app.community_post;
DROP TRIGGER IF EXISTS trg_community_post_moderation_log ON app.community_post;
DROP TRIGGER IF EXISTS trg_community_public_student_name_guard ON app.community_post;
DROP TRIGGER IF EXISTS trg_community_post_word_filter ON app.community_post;
DROP TRIGGER IF EXISTS trg_community_post_alias_guard ON app.community_post;
DROP FUNCTION IF EXISTS app.fn_community_post_alias_guard();
DROP FUNCTION IF EXISTS app.fn_community_resolve_post_queue();
DROP FUNCTION IF EXISTS app.fn_community_resolve_comment_queue();
DROP FUNCTION IF EXISTS app.fn_community_comment_report_moderation_log();
DROP FUNCTION IF EXISTS app.fn_community_report_moderation_log();
DROP FUNCTION IF EXISTS app.fn_community_post_moderation_log();
DROP FUNCTION IF EXISTS app.fn_community_comment_moderation_log();
DROP FUNCTION IF EXISTS app.fn_community_public_student_name_guard();
DROP FUNCTION IF EXISTS app.fn_community_photo_consent_guard();
DROP FUNCTION IF EXISTS app.fn_community_flag_text();
DROP FUNCTION IF EXISTS app.fn_community_comment_rate_limit();
DROP FUNCTION IF EXISTS app.fn_community_scan_guard();
DROP FUNCTION IF EXISTS app.fn_community_tag_consent_guard();

DROP INDEX IF EXISTS app.ix_community_post_feed;
DROP INDEX IF EXISTS app.ix_community_post_author;
ALTER TABLE app.community_post
 DROP CONSTRAINT IF EXISTS ck_community_post_pin_pair,
 DROP CONSTRAINT IF EXISTS ck_community_post_approver_not_author,
 DROP CONSTRAINT IF EXISTS ck_community_post_approval_pair,
 DROP CONSTRAINT IF EXISTS ck_community_post_audience_target,
 DROP CONSTRAINT IF EXISTS ck_community_post_audience,
 DROP CONSTRAINT IF EXISTS ck_community_post_text,
 DROP CONSTRAINT IF EXISTS fk_community_post_pinner,
 DROP CONSTRAINT IF EXISTS fk_community_post_approver,
 DROP CONSTRAINT IF EXISTS uq_community_post_institution;
ALTER TABLE app.community_post
 DROP COLUMN IF EXISTS pin_reason,
 DROP COLUMN IF EXISTS pinned_at,
 DROP COLUMN IF EXISTS pinned_by_user_id,
 DROP COLUMN IF EXISTS is_pinned,
 DROP COLUMN IF EXISTS approval_reason,
 DROP COLUMN IF EXISTS approved_at,
 DROP COLUMN IF EXISTS approved_by_user_id,
 DROP COLUMN IF EXISTS submitted_at,
 DROP COLUMN IF EXISTS audience_target_id,
 DROP COLUMN IF EXISTS audience_kind,
 DROP COLUMN IF EXISTS post_text,
 DROP COLUMN IF EXISTS community_post_id;
DROP FUNCTION IF EXISTS app.fn_community_has_photo_consent(uuid,uuid,uuid,text);
COMMIT;
