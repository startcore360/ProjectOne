import { useState, type FormEvent } from "react";
import {
  Button,
  Form,
  Modal,
  Notice,
  SkeletonText,
  TextField,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { onlinePeriodsApi } from "../api/onlinePeriodsApi";

const codeOf = (cause: unknown) =>
  (cause as { response?: { data?: { code?: string } } }).response?.data?.code;

/**
 * Join today's online class. A teacher (or today's substitute) gets the link straight away; a student types the code of
 * the class first. The link is a normal link to press, because browsers block pages that open by themselves.
 */
export function JoinClassButton({
  tenantId,
  slotId,
  title,
}: {
  tenantId: string;
  slotId: string;
  title: string;
}) {
  const [open, setOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [url, setUrl] = useState("");
  const [needsCode, setNeedsCode] = useState(false);
  const [code, setCode] = useState("");
  const [error, setError] = useState("");

  async function ask(request: () => Promise<string>) {
    setLoading(true);
    setError("");
    try {
      setUrl(await request());
    } catch (cause) {
      if (codeOf(cause) === "MEETING_CODE_NEEDED") setNeedsCode(true);
      else setError(getApiErrorMessage(cause));
    }
    setLoading(false);
  }

  return (
    <>
      <Button
        type="button"
        size="sm"
        aria-label={`Join: ${title}`}
        onClick={() => {
          setOpen(true);
          setUrl("");
          setCode("");
          setNeedsCode(false);
          void ask(() => onlinePeriodsApi.join(tenantId, slotId));
        }}
      >
        Join
      </Button>
      <Modal
        isOpen={open}
        onClose={() => setOpen(false)}
        title="Join the online class"
        description={title}
        size="sm"
        footer={
          <Button type="button" variant="secondary" onClick={() => setOpen(false)}>
            Close
          </Button>
        }
      >
        {loading && !needsCode && (
          <div role="status">
            <span className="sr-only">Getting the meeting link</span>
            <SkeletonText lines={2} />
          </div>
        )}
        {error && (
          <Notice tone="warning" inline>
            {error}
          </Notice>
        )}
        {needsCode && !url && (
          <Form
            className="app-form"
            onSubmit={(event: FormEvent) => {
              event.preventDefault();
              void ask(() => onlinePeriodsApi.joinWithCode(tenantId, code.trim()));
            }}
          >
            <TextField
              id={`join-code-${slotId}`}
              label="Class code"
              hint="Your teacher gives you this code."
              required
              autoComplete="off"
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <div className="app-inline-actions">
              <Button type="submit" busy={loading} disabled={loading || !code.trim()}>
                Continue
              </Button>
            </div>
          </Form>
        )}
        {url && (
          <p>
            <a href={url} target="_blank" rel="noopener noreferrer">
              Open the meeting
            </a>
          </p>
        )}
      </Modal>
    </>
  );
}
