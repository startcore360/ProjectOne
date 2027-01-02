import { Button, ErrorState, PermissionDeniedState } from "../../../design-system/components";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../lib/apiErrors";

/** A failed load: "you can't do this" for a refusal, otherwise the reason and a way to try again. */
export default function LoadProblem({ title, error, onRetry }: { title: string; error: unknown; onRetry: () => void }) {
  const denied = getPermissionDenialDetails(error);
  if (denied) return <PermissionDeniedState details={denied} />;
  return (
    <ErrorState title={title} message={getApiErrorMessage(error)}
      action={<Button variant="secondary" size="sm" onClick={onRetry}>Try again</Button>} />
  );
}
