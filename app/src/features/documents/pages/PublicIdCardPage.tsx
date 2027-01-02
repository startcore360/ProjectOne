import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Button, ErrorState, Notice, SkeletonCard, SkeletonText } from "../../../design-system/components";
import { formatDay } from "../../../utils/dateUtils";
import { documentsApi } from "../api/documentsApi";
import "./documents.css";

type Card = Awaited<ReturnType<typeof documentsApi.verifyIdCard>>;
type State = { step: "checking" } | { step: "found"; card: Card } | { step: "unknown" } | { step: "failed"; busy: boolean };

const REASONS: Record<string, string> = {
  EXPIRED: "This card is past its last date.",
  REVOKED: "The school or college has cancelled this card.",
  REPLACED: "A newer card has been given in place of this one.",
};

function Mark({ good }: { good: boolean }) {
  return <svg viewBox="0 0 48 48" fill="none" stroke="currentColor" strokeWidth="4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <circle cx="24" cy="24" r="20" /><path d={good ? "M15 25l6 6 12-13" : "M17 17l14 14M31 17L17 31"} />
  </svg>;
}

/** Opened by scanning the QR code on an ID card. No sign-in: a guard or parent sees one clear answer. */
export default function PublicIdCardPage() {
  const [params] = useSearchParams();
  const code = (params.get("code") ?? "").trim();
  const [state, setState] = useState<State>({ step: "checking" });
  const [turn, setTurn] = useState(0);

  useEffect(() => {
    if (!code) return;
    let on = true;
    documentsApi.verifyIdCard(code)
      .then((card) => { if (on) setState({ step: "found", card }); })
      .catch((cause) => {
        if (!on) return;
        const status = (cause as { response?: { status?: number } })?.response?.status;
        // Only a clear "not found" may call a card unknown. A bad connection says nothing about the card.
        setState(status === 404 ? { step: "unknown" } : { step: "failed", busy: status === 429 });
      });
    return () => { on = false; };
  }, [code, turn]);
  const again = useCallback(() => { setState({ step: "checking" }); setTurn((old) => old + 1); }, []);

  const card = state.step === "found" ? state.card : null;
  return <main className="card-check">
    <p className="card-check__brand">EDU 360 · ID card check</p>
    {!code ? <Notice tone="warning">Scan the QR code on the ID card with your phone camera. The answer opens here by itself.</Notice>
      : <div role="status" aria-live="polite" style={{ display: "contents" }}>
        {state.step === "checking" && <SkeletonCard aria-label="Checking the card"><SkeletonText lines={5} /></SkeletonCard>}
        {state.step === "failed" && <ErrorState title="The card could not be checked"
          message={state.busy ? "Too many cards were checked from here. Wait a minute and try again." : "This does not mean the card is false. Check your internet connection and try again."}
          action={<Button onClick={again}>Try again</Button>} />}
        {state.step === "unknown" && <div className="card-check__answer card-check__answer--bad"><Mark good={false} /><h1>Card not found</h1>
          <p>No card was issued with this code. Do not accept it. Ask the school or college.</p></div>}
        {card && <>
          <div className={`card-check__answer card-check__answer--${card.valid ? "good" : "bad"}`}><Mark good={card.valid} />
            <h1>{card.valid ? "This card is valid" : "This card is not valid"}</h1>
            <p>{card.valid ? "Now check that the name and photo on the card match the person." : REASONS[card.verificationStatus] ?? "The school or college has stopped this card."}</p></div>
          <dl className="docs-facts">
            <div><dt>Name</dt><dd>{card.cardholderName}</dd></div>
            <div><dt>School or college</dt><dd>{card.institutionName}</dd></div>
            <div><dt>Card number</dt><dd>{card.cardNumber}</dd></div>
            <div><dt>Issued</dt><dd>{formatDay(card.issueDate)}</dd></div>
            <div><dt>Valid until</dt><dd>{card.expiryDate ? formatDay(card.expiryDate) : "No last date"}</dd></div>
          </dl>
        </>}
      </div>}
  </main>;
}
