BEGIN;

-- QA 2026-12-01: platform invoices can be cancelled (Draft, Approved or Sent; never Paid).
ALTER TABLE platform.invoice DROP CONSTRAINT IF EXISTS ck_invoice_status;
ALTER TABLE platform.invoice ADD CONSTRAINT ck_invoice_status
  CHECK (status IN ('DRAFT', 'APPROVED', 'SENT', 'PAID', 'CANCELLED'));

-- QA 2026-12-01: replies on platform support tickets.
CREATE TABLE IF NOT EXISTS platform.support_ticket_comment (
  support_ticket_comment_id uuid NOT NULL,
  support_ticket_id uuid NOT NULL,
  author_platform_user_id uuid NOT NULL,
  author_name varchar(150) NOT NULL,
  body text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_support_ticket_comment PRIMARY KEY (support_ticket_comment_id),
  CONSTRAINT fk_support_ticket_comment_ticket FOREIGN KEY (support_ticket_id)
    REFERENCES platform.support_ticket (support_ticket_id) ON DELETE CASCADE,
  CONSTRAINT ck_support_ticket_comment_body CHECK (char_length(btrim(body)) BETWEEN 1 AND 5000)
);
CREATE INDEX IF NOT EXISTS ix_support_ticket_comment_ticket
  ON platform.support_ticket_comment (support_ticket_id, created_at);
GRANT SELECT ON platform.support_ticket_comment TO edu_app;
GRANT SELECT, INSERT ON platform.support_ticket_comment TO edu_platform;

COMMIT;
