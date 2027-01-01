import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Form, Button, Notice, PageHeader, Panel, StatusBadge, TextField, humanizeStatus } from "../../../design-system/components";
import { feedback } from "../../../hooks";
import { documentsApi, type CertificateVerification } from "../api/documentsApi";
import "./documents.css";
import { formatDateTime } from "../../../utils/dateUtils";

const NOT_VERIFIED =
  "We could not verify this certificate. Check the certificate number or code exactly as printed, or contact the issuing institution.";

/** A clear verdict that stays on the page; "not found" is said only when the server says so. */
const problemOf = (error: unknown) =>
  (error as { response?: { status?: number } })?.response?.status === 404
    ? "No certificate has this number or code. Check it for typing mistakes and try again."
    : feedback.formError(error, NOT_VERIFIED);

export default function PublicCertificateVerificationPage() {
  const [params] = useSearchParams();
  const [code, setCode] = useState(params.get("code") ?? "");
  const [result, setResult] = useState<CertificateVerification | null>(null);
  const [error, setError] = useState(""), [busy, setBusy] = useState(false);
  const requestRef = useRef(0);
  async function verify(value = code) {
    const trimmed = value.trim();
    if (!trimmed) return;
    const id = ++requestRef.current; setBusy(true); setError(""); setResult(null);
    try { const r = await documentsApi.verifyCertificate(trimmed); if (id === requestRef.current) setResult(r); }
    catch (e) { if (id !== requestRef.current) return; setError(problemOf(e)); }
    finally { if (id === requestRef.current) setBusy(false); }
  }
  useEffect(() => {
    const initial = params.get("code"); if (!initial) return;
    setCode(initial); setBusy(true); setError(""); setResult(null); const id = ++requestRef.current;
    documentsApi.verifyCertificate(initial).then((r) => { if (id === requestRef.current) setResult(r); })
      .catch((e) => { if (id === requestRef.current) setError(problemOf(e)); })
      .finally(() => { if (id === requestRef.current) setBusy(false); });
  }, [params]);
  return <main className="app-page" style={{ maxWidth: "48rem", margin: "0 auto", padding: "var(--space-4)" }}>
    <PageHeader title="Public certificate verification" description="Check whether an EDU 360 certificate is genuine. Scan the QR code on the certificate, or enter its certificate number or verification code below. You do not need to sign in." />
    <Panel title="Verify certificate">
      <Form className="app-panel__body" onSubmit={(e) => { e.preventDefault(); void verify(); }} noValidate>
        <TextField id="public-verify-code" label="Certificate number or verification code" value={code} onChange={(e) => setCode(e.target.value)} placeholder="For example CERT-2026-12-15-3E41223B" hint="Use the certificate number printed on the certificate (CERT-…), or the long code from the verification link." />
        <div className="docs-form-actions">
          <Button type="submit" busy={busy} disabled={!code.trim()}>Verify certificate</Button>
          {!code.trim() && <p className="eds-field__hint">Enter the certificate number or code first.</p>}
        </div>
      </Form>
    </Panel>
    {error && <Notice tone="danger" inline title="Certificate not verified">{error}</Notice>}
    {result && <Panel title="Verification result">
      <div className="app-panel__body">
        <StatusBadge value={result.status === "VALID" ? "ACTIVE" : "REVOKED"} label={result.status === "VALID" ? "Valid" : "Revoked"} />
        <dl className="docs-facts">
          <div><dt>Certificate type</dt><dd>{humanizeStatus(result.certificateType)}</dd></div>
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
