import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Form, Button, Notice, PageHeader, Panel, StatusBadge, TextField } from "../../../design-system/components";
import { feedback } from "../../../hooks";
import { documentsApi, type CertificateVerification } from "../api/documentsApi";
import "./documents.css";
import { formatDateTime } from "../../../utils/dateUtils";

const NOT_VERIFIED = "We could not verify this certificate. Check the code, or contact the issuing institution.";

export default function PublicCertificateVerificationPage() {
  const [params] = useSearchParams();
  const [code, setCode] = useState(params.get("code") ?? "");
  const [result, setResult] = useState<CertificateVerification | null>(null);
  const [error, setError] = useState(""), [busy, setBusy] = useState(false);
  const requestRef = useRef(0);
  async function verify(value = code) {
    if (!value.trim()) return;
    const id = ++requestRef.current; setBusy(true); setError(""); setResult(null);
    try { const r = await documentsApi.verifyCertificate(value.trim()); if (id === requestRef.current) setResult(r); }
    catch (e) { if (id !== requestRef.current) return; setError(feedback.formError(e, NOT_VERIFIED)); }
    finally { if (id === requestRef.current) setBusy(false); }
  }
  useEffect(() => {
    const initial = params.get("code"); if (!initial) return;
    setCode(initial); setBusy(true); setError(""); setResult(null); const id = ++requestRef.current;
    documentsApi.verifyCertificate(initial).then((r) => { if (id === requestRef.current) setResult(r); })
      .catch((e) => { if (id === requestRef.current) setError(feedback.formError(e, NOT_VERIFIED)); })
      .finally(() => { if (id === requestRef.current) setBusy(false); });
  }, [params]);
  return <main className="app-page" style={{ maxWidth: "48rem", margin: "0 auto", padding: "var(--space-4)" }}>
    <PageHeader title="Public certificate verification" description="Check whether an EDU 360 certificate is genuine. Enter the verification code shown on the certificate. You do not need to sign in." />
    <Panel title="Verify certificate">
      <Form className="app-panel__body" onSubmit={(e) => { e.preventDefault(); void verify(); }} noValidate>
        <TextField id="public-verify-code" label="Verification code" value={code} onChange={(e) => setCode(e.target.value)} placeholder="Paste the certificate verification code" />
        <div className="docs-form-actions">
          <Button type="submit" busy={busy} disabled={!code.trim()}>Verify certificate</Button>
          {!code.trim() && <p className="eds-field__hint">Enter the code first.</p>}
        </div>
      </Form>
    </Panel>
    {error && <Notice tone="danger">{error}</Notice>}
    {result && <Panel title="Verification result">
      <div className="app-panel__body">
        <StatusBadge value={result.status === "VALID" ? "ACTIVE" : "REVOKED"} label={result.status === "VALID" ? "Valid" : "Revoked"} />
        <dl className="docs-facts">
          <div><dt>Certificate type</dt><dd>{result.certificateType}</dd></div>
          <div><dt>Student</dt><dd>{result.studentName}</dd></div>
          <div><dt>Academic group</dt><dd>{result.programName}</dd></div>
          <div><dt>Institution</dt><dd>{result.institutionName}</dd></div>
          <div><dt>Issued at</dt><dd>{formatDateTime(result.issuedAt)}</dd></div>
        </dl>
        <p className="eds-field__hint">This result shows only public certificate details. It does not reveal student records or the request behind the certificate.</p>
      </div>
    </Panel>}
  </main>;
}
