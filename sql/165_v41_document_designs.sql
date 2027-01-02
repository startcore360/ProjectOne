-- 165: ID card and certificate design screen (approved 26 Dec 2026).
--  1. A certificate design can be a placed design (design_json) instead of HTML.
--  2. Every issued card and certificate keeps the design it was issued with. Editing a design later changes only new ones.
--     A trigger takes the copy, so every way of issuing (screen, batch, import) is covered and no screen can skip it.
BEGIN;

ALTER TABLE app.certificate_template ADD COLUMN IF NOT EXISTS design_json jsonb;
ALTER TABLE app.certificate_template DROP CONSTRAINT IF EXISTS ck_certificate_template_design_json;
ALTER TABLE app.certificate_template ADD CONSTRAINT ck_certificate_template_design_json
  CHECK (design_json IS NULL OR jsonb_typeof(design_json) = 'object');

ALTER TABLE app.id_card_issuance ADD COLUMN IF NOT EXISTS design_snapshot_json jsonb;
ALTER TABLE app.certificate_issuance ADD COLUMN IF NOT EXISTS design_snapshot_json jsonb;

DROP TRIGGER IF EXISTS trg_design_snapshot ON app.id_card_issuance;
DROP TRIGGER IF EXISTS trg_design_snapshot ON app.certificate_issuance;

-- Cards and certificates issued before today keep the design as it is now.
UPDATE app.id_card_issuance i
   SET design_snapshot_json = jsonb_build_object('layout', t.layout, 'design', t.fields_config_json)
  FROM app.id_card_template t
 WHERE t.tenant_id = i.tenant_id AND t.id_card_template_id = i.template_id AND i.design_snapshot_json IS NULL;
UPDATE app.certificate_issuance ci
   SET design_snapshot_json = jsonb_build_object('html', t.template_html, 'design', t.design_json)
  FROM app.certificate_request cr
  JOIN app.certificate_template t ON t.tenant_id = cr.tenant_id AND t.certificate_template_id = cr.template_id
 WHERE cr.tenant_id = ci.tenant_id AND cr.certificate_request_id = ci.certificate_request_id
   AND ci.design_snapshot_json IS NULL;

CREATE OR REPLACE FUNCTION app.fn_document_design_snapshot() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
BEGIN
  IF TG_OP = 'UPDATE' THEN
    IF NEW.design_snapshot_json IS DISTINCT FROM OLD.design_snapshot_json THEN
      RAISE EXCEPTION 'DOCUMENT_DESIGN_LOCKED: an issued document keeps the design it was issued with' USING ERRCODE = '42501';
    END IF;
    RETURN NEW;
  END IF;
  -- Always taken from the design itself; a value sent by the caller is not trusted.
  IF TG_TABLE_NAME = 'id_card_issuance' THEN
    SELECT jsonb_build_object('layout', t.layout, 'design', t.fields_config_json) INTO NEW.design_snapshot_json
      FROM app.id_card_template t
     WHERE t.tenant_id = NEW.tenant_id AND t.id_card_template_id = NEW.template_id;
  ELSE
    SELECT jsonb_build_object('html', t.template_html, 'design', t.design_json) INTO NEW.design_snapshot_json
      FROM app.certificate_request cr
      JOIN app.certificate_template t ON t.tenant_id = cr.tenant_id AND t.certificate_template_id = cr.template_id
     WHERE cr.tenant_id = NEW.tenant_id AND cr.certificate_request_id = NEW.certificate_request_id;
  END IF;
  RETURN NEW;
END $$;

CREATE TRIGGER trg_design_snapshot BEFORE INSERT OR UPDATE ON app.id_card_issuance
  FOR EACH ROW EXECUTE FUNCTION app.fn_document_design_snapshot();
CREATE TRIGGER trg_design_snapshot BEFORE INSERT OR UPDATE ON app.certificate_issuance
  FOR EACH ROW EXECUTE FUNCTION app.fn_document_design_snapshot();

COMMENT ON COLUMN app.id_card_issuance.design_snapshot_json IS 'Design copied when the card was issued: {layout, design}. Never changes.';
COMMENT ON COLUMN app.certificate_issuance.design_snapshot_json IS 'Design copied when the certificate was issued: {html, design}. Never changes.';
COMMENT ON COLUMN app.certificate_template.design_json IS 'Placed design from the design screen; NULL for an HTML certificate.';
COMMIT;
