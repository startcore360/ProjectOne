import { useEffect, useRef, useState } from "react";
import { Button, Modal, Notice } from "../../../design-system/components";
import "./RazorpayCheckoutModal.css";

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => { open: () => void };
  }
}

export type CheckoutSession = {
  paymentId: string;
  provider: "RAZORPAY" | "STRIPE";
  providerOrderId: string;
  amount: number;
  currency: "INR";
  keyId?: string;
  checkoutUrl?: string;
  description?: string;
};

type Props = {
  session: CheckoutSession;
  onClose: () => void;
  onSubmitted: () => void;
};

const RAZORPAY_SCRIPT = "https://checkout.razorpay.com/v1/checkout.js";

export default function RazorpayCheckoutModal({ session, onClose, onSubmitted }: Props) {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const checkoutOpenRef = useRef(false);
  useEffect(() => {
    if (session.provider !== "RAZORPAY" || window.Razorpay) return;
    if (document.querySelector('script[data-edu360-gateway="razorpay"]')) return;
    const script = document.createElement("script");
    script.src = RAZORPAY_SCRIPT;
    script.async = true;
    script.dataset.edu360Gateway = "razorpay";
    script.onerror = () => {
      script.remove();
      setError("The payment provider could not be loaded. Check your connection and try again.");
    };
    document.body.appendChild(script);
  }, [session.provider]);

  function closeCheckout() {
    checkoutOpenRef.current = false;
    setLoading(false);
    onClose();
  }

  async function openCheckout() {
    if (checkoutOpenRef.current) return;
    setError("");
    if (session.provider === "STRIPE") {
      if (!session.checkoutUrl) {
        setError("The Stripe checkout link is missing. Close this window and start the payment again.");
        return;
      }
      window.location.assign(session.checkoutUrl);
      return;
    }
    if (!session.keyId) {
      setError("Online payment is not set up for this school yet. Contact the school office.");
      return;
    }
    if (!window.Razorpay) {
      setError("The payment provider is still loading. Wait a moment and try again.");
      return;
    }
    checkoutOpenRef.current = true;
    setLoading(true);
    try {
      const checkout = new window.Razorpay({
        key: session.keyId,
        order_id: session.providerOrderId,
        amount: Math.round(Number(session.amount) * 100),
        currency: session.currency,
        name: "EDU 360",
        description: session.description || "Student fee payment",
        modal: { ondismiss: closeCheckout },
        handler: () => {
          // Browser callback is not proof of payment. Only the verified server webhook reconciles it.
          onSubmitted();
        },
      });
      checkout.open();
    } catch {
      checkoutOpenRef.current = false;
      setError("We could not open the secure payment window. Try again.");
      setLoading(false);
    }
  }

  // The shared Modal handles focus, Tab and Escape (FE-A11Y-002). While the provider's own
  // window is open, Escape or a backdrop click must not close ours underneath it.
  function requestClose() {
    if (checkoutOpenRef.current) return;
    onClose();
  }

  return (
    <Modal
      isOpen
      onClose={requestClose}
      size="sm"
      kicker="Secure payment"
      title={session.provider === "RAZORPAY" ? "Razorpay checkout" : "Stripe checkout"}
      description="Your payment is handled by the payment provider. Nothing is charged until you confirm there."
      footer={
        <>
          <Button variant="secondary" onClick={closeCheckout}>Cancel</Button>
          <Button busy={loading} onClick={() => void openCheckout()}>
            {loading ? "Checkout open…" : session.provider === "RAZORPAY" ? "Pay securely" : "Continue to Stripe"}
          </Button>
        </>
      }
    >
      <div className="razorpay-modal__amount">
        <p>Amount payable</p>
        <p className="razorpay-modal__amount-value">{new Intl.NumberFormat("en-IN", { style: "currency", currency: session.currency }).format(session.amount)}</p>
        <p className="razorpay-modal__reference">Payment reference: {session.paymentId}</p>
      </div>
      {error && <Notice tone="danger">{error}</Notice>}
      <p className="razorpay-modal__note">Your payment is confirmed only after the payment provider sends us a verified confirmation. Do not close or refresh this page until the provider opens.</p>
    </Modal>
  );
}
