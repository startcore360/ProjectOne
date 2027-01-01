-- 177: real community and payroll rows pass through the two shared trigger functions. Leaves no rows.
BEGIN;
SELECT set_config('app.tenant_id','17700000-0000-4000-8000-000000000001',true),
       set_config('app.institution_scope','LIST',true),
       set_config('app.institution_ids','17700000-0000-4000-8000-000000000002',true);
DO $fixture$
DECLARE t uuid := '17700000-0000-4000-8000-000000000001'; s uuid := '17700000-0000-4000-8000-000000000002';
  u uuid := '17700000-0000-4000-8000-000000000003'; a uuid := '17700000-0000-4000-8000-000000000004';
BEGIN
  IF NOT (SELECT prosecdef AND 'search_path=app, pg_temp' = ANY (proconfig) FROM pg_proc WHERE oid = 'app.fn_community_flag_text()'::regprocedure)
     OR (SELECT prosecdef FROM pg_proc WHERE oid = 'app.fn_payroll_line_lock_guard()'::regprocedure) THEN
    RAISE EXCEPTION '177t-01: the rights of the two functions must stay as 109 and 89 set them';
  END IF;
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
  VALUES (t, u, 'STAFF', 'Author', 'author177@example.test', 'ACTIVE', u, u), (t, a, 'STAFF', 'Approver', 'approver177@example.test', 'ACTIVE', u, u);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, status, created_by, updated_by)
  VALUES (t, s, 'SCHOOL', 'SCH177', 'School', 'DRAFT', u, u);
  INSERT INTO app.staff_profile (tenant_id, staff_profile_id, user_account_id, staff_code, full_name, created_by, updated_by)
  VALUES (t, '17700000-0000-4000-8000-000000000005', u, 'T177-1', 'Staff one', u, u),
         (t, '17700000-0000-4000-8000-000000000006', NULL, 'T177-2', 'Staff two', u, u);
END;
$fixture$;

-- From here on as the application role, with row security on.
SET LOCAL ROLE edu_app;
DO $community$
DECLARE t uuid := '17700000-0000-4000-8000-000000000001'; s uuid := '17700000-0000-4000-8000-000000000002';
  u uuid := '17700000-0000-4000-8000-000000000003'; a uuid := '17700000-0000-4000-8000-000000000004';
  p uuid := gen_random_uuid(); c uuid := gen_random_uuid(); n integer;
BEGIN
  INSERT INTO app.community_word_filter (tenant_id, institution_id, word_filter_id, match_text, is_active, created_by, updated_by)
  VALUES (t, s, gen_random_uuid(), 'badword177', true, u, u), (t, s, gen_random_uuid(), 'oldword177', false, u, u);

  -- Clean text, and a word that is switched off: saved, not flagged.
  INSERT INTO app.community_post (tenant_id, post_id, community_post_id, institution_id, author_user_id, post_kind, body, post_text, audience_kind, publish_path, status, created_by, updated_by)
  VALUES (t, p, p, s, u, 'ANNOUNCEMENT', 'Sports day is on Friday', 'Sports day is on Friday', 'STAFF', 'DIRECT', 'PUBLISHED', u, u);
  UPDATE app.community_post SET post_text = 'Sports day moved, oldword177' WHERE tenant_id = t AND community_post_id = p;
  INSERT INTO app.community_comment (tenant_id, community_comment_id, community_post_id, institution_id, author_user_id, comment_text, created_by, updated_by)
  VALUES (t, c, p, s, u, 'Thank you', u, u);
  UPDATE app.community_comment SET comment_text = 'Thank you all' WHERE tenant_id = t AND community_comment_id = c;
  IF (SELECT post_text FROM app.community_post WHERE tenant_id = t AND community_post_id = p) <> 'Sports day moved, oldword177'
     OR (SELECT comment_text FROM app.community_comment WHERE tenant_id = t AND community_comment_id = c) <> 'Thank you all' THEN
    RAISE EXCEPTION '177t-02: a post and a comment must save and accept an edit';
  END IF;
  SELECT (SELECT count(*) FROM app.community_moderation_queue WHERE tenant_id = t) + (SELECT count(*) FROM app.community_moderation_log WHERE tenant_id = t) INTO n;
  IF n <> 0 THEN RAISE EXCEPTION '177t-03: clean text or a switched-off word must not be flagged'; END IF;

  -- An edit that brings in a filtered word, in any letter case: one queue row and one log row each, by the editor.
  UPDATE app.community_post SET post_text = 'This is BadWord177 text', updated_by = a WHERE tenant_id = t AND community_post_id = p;
  UPDATE app.community_comment SET comment_text = 'Also BADWORD177', updated_by = a WHERE tenant_id = t AND community_comment_id = c;
  SELECT count(*) INTO n FROM app.community_moderation_queue WHERE tenant_id = t AND institution_id = s AND status = 'OPEN'
     AND flag_reason = 'Configured language filter match' AND (object_type, object_id) IN (('POST', p), ('COMMENT', c));
  IF n <> 2 THEN RAISE EXCEPTION '177t-04: a filtered word must add one queue row for the post and one for the comment, found %', n; END IF;
  SELECT count(*) INTO n FROM app.community_moderation_log WHERE tenant_id = t AND institution_id = s AND outcome = 'FLAGGED'
     AND actor_user_id = a AND (object_type, object_id) IN (('POST', p), ('COMMENT', c));
  IF n <> 2 THEN RAISE EXCEPTION '177t-05: a filtered word must add one log row for the post and one for the comment, found %', n; END IF;

  -- A change that leaves the text alone does not flag it again.
  UPDATE app.community_post SET is_pinned = true, pinned_by_user_id = a, pinned_at = now(), pin_reason = 'Pin' WHERE tenant_id = t AND community_post_id = p;
  UPDATE app.community_comment SET comment_text = comment_text WHERE tenant_id = t AND community_comment_id = c;
  IF (SELECT count(*) FROM app.community_moderation_queue WHERE tenant_id = t) <> 2 THEN
    RAISE EXCEPTION '177t-06: unchanged text must not be flagged again';
  END IF;

  -- A new post and a new comment with the word are flagged at once.
  p := gen_random_uuid(); c := gen_random_uuid();
  INSERT INTO app.community_post (tenant_id, post_id, community_post_id, institution_id, author_user_id, post_kind, body, post_text, audience_kind, publish_path, status, created_by, updated_by)
  VALUES (t, p, p, s, u, 'ANNOUNCEMENT', 'badword177', 'badword177', 'STAFF', 'DIRECT', 'PUBLISHED', u, u);
  INSERT INTO app.community_comment (tenant_id, community_comment_id, community_post_id, institution_id, author_user_id, comment_text, created_by, updated_by)
  VALUES (t, c, p, s, u, 'badword177', u, u);
  IF (SELECT count(*) FROM app.community_moderation_queue WHERE tenant_id = t AND object_id IN (p, c)) <> 2
     OR (SELECT count(*) FROM app.community_moderation_log WHERE tenant_id = t AND object_id IN (p, c) AND outcome = 'FLAGGED') <> 2 THEN
    RAISE EXCEPTION '177t-07: a new post and a new comment with a filtered word must be flagged';
  END IF;
END;
$community$;

DO $payroll$
DECLARE t uuid := '17700000-0000-4000-8000-000000000001'; s uuid := '17700000-0000-4000-8000-000000000002';
  u uuid := '17700000-0000-4000-8000-000000000003'; a uuid := '17700000-0000-4000-8000-000000000004';
  st1 uuid := '17700000-0000-4000-8000-000000000005'; st2 uuid := '17700000-0000-4000-8000-000000000006';
  r uuid := gen_random_uuid(); l1 uuid := gen_random_uuid(); l2 uuid := gen_random_uuid();
  j1 uuid := gen_random_uuid(); j2 uuid := gen_random_uuid(); v_status text; v_sql text;
BEGIN
  INSERT INTO app.payroll_run (tenant_id, payroll_run_id, institution_id, payroll_month, status, created_by) VALUES (t, r, s, '2026-04-01', 'DRAFT', u);
  INSERT INTO app.payroll_line (tenant_id, payroll_line_id, payroll_run_id, institution_id, staff_profile_id, working_days, basic_amount, earnings, deductions, loss_of_pay_amount, gross_amount, net_amount, calculation_note)
  VALUES (t, l1, r, s, st1, 20, 1000, 0, 0, 0, 1000, 1000, '177'), (t, l2, r, s, st2, 20, 1000, 0, 0, 0, 1000, 1000, '177');

  -- Draft: add, change and delete all work.
  INSERT INTO app.payroll_adjustment (tenant_id, payroll_adjustment_id, payroll_line_id, institution_id, adjustment_kind, amount, reason, created_by)
  VALUES (t, j1, l1, s, 'BONUS', 100, 'Festival bonus', u), (t, j2, l1, s, 'OTHER', 50, 'Entered by mistake', u);
  UPDATE app.payroll_adjustment SET amount = 120 WHERE tenant_id = t AND payroll_adjustment_id = j1;
  DELETE FROM app.payroll_adjustment WHERE tenant_id = t AND payroll_adjustment_id = j2;
  UPDATE app.payroll_line SET net_amount = 1120 WHERE tenant_id = t AND payroll_line_id = l1;
  IF (SELECT sum(amount) FROM app.payroll_adjustment WHERE tenant_id = t) IS DISTINCT FROM 120
     OR (SELECT net_amount FROM app.payroll_line WHERE tenant_id = t AND payroll_line_id = l1) <> 1120 THEN
    RAISE EXCEPTION '177t-08: a draft payroll must accept adjustments and line changes';
  END IF;

  -- Identity columns stay fixed, even in draft.
  FOREACH v_sql IN ARRAY ARRAY[
    format('UPDATE app.payroll_adjustment SET payroll_line_id = %L WHERE payroll_adjustment_id = %L', l2, j1),
    format('UPDATE app.payroll_adjustment SET institution_id = %L WHERE payroll_adjustment_id = %L', gen_random_uuid(), j1),
    format('UPDATE app.payroll_adjustment SET tenant_id = %L WHERE payroll_adjustment_id = %L', gen_random_uuid(), j1)] LOOP
    BEGIN
      EXECUTE v_sql;
      RAISE EXCEPTION '177t-09: an adjustment was moved: %', v_sql;
    EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE 'PAYROLL_ADJUSTMENT_IDENTITY_IMMUTABLE:%' THEN RAISE; END IF;
    END;
  END LOOP;
  FOREACH v_sql IN ARRAY ARRAY[
    format('UPDATE app.payroll_line SET payroll_run_id = %L WHERE payroll_line_id = %L', gen_random_uuid(), l1),
    format('UPDATE app.payroll_line SET staff_profile_id = %L WHERE payroll_line_id = %L', gen_random_uuid(), l1),
    format('UPDATE app.payroll_line SET institution_id = %L WHERE payroll_line_id = %L', gen_random_uuid(), l1),
    format('UPDATE app.payroll_line SET tenant_id = %L WHERE payroll_line_id = %L', gen_random_uuid(), l1)] LOOP
    BEGIN
      EXECUTE v_sql;
      RAISE EXCEPTION '177t-10: a payroll line was moved: %', v_sql;
    EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE 'PAYROLL_LINE_IDENTITY_IMMUTABLE:%' THEN RAISE; END IF;
    END;
  END LOOP;

  -- Submitted, approved and locked: every change is refused with the locked-month message.
  FOREACH v_status IN ARRAY ARRAY['SUBMITTED', 'APPROVED', 'LOCKED'] LOOP
    UPDATE app.payroll_run SET status = v_status, approved_by = CASE WHEN v_status = 'SUBMITTED' THEN NULL ELSE a END WHERE tenant_id = t AND payroll_run_id = r;
    FOREACH v_sql IN ARRAY ARRAY[
      format('INSERT INTO app.payroll_adjustment (tenant_id, payroll_adjustment_id, payroll_line_id, institution_id, adjustment_kind, amount, reason, created_by) VALUES (%L, %L, %L, %L, ''BONUS'', 10, ''Late'', %L)', t, j2, l1, s, u),
      format('UPDATE app.payroll_adjustment SET amount = 999 WHERE payroll_adjustment_id = %L', j1),
      format('DELETE FROM app.payroll_adjustment WHERE payroll_adjustment_id = %L', j1),
      format('UPDATE app.payroll_line SET net_amount = 1 WHERE payroll_line_id = %L', l1),
      format('DELETE FROM app.payroll_line WHERE payroll_line_id = %L', l2)] LOOP
      BEGIN
        EXECUTE v_sql;
        RAISE EXCEPTION '177t-11: a % payroll was changed: %', v_status, v_sql;
      EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE 'PAYROLL_MONTH_LOCKED:%' THEN RAISE; END IF;
      END;
    END LOOP;
  END LOOP;
END;
$payroll$;
RESET ROLE;
ROLLBACK;
