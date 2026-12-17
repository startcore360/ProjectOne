import { useState } from "react";
import { Navigate } from "react-router-dom";
import {
  Button,
  EmptyState,
  ErrorState,
  PageHeader,
  SkeletonText,
} from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../components/InstitutionPicker";
import { useActiveInstitutionId } from "../hooks/useActiveInstitutionId";

/**
 * The menu's "Leave policy" link. The policy page belongs to one institution, so this opens it for the
 * admin's own institution straight away, or asks which one when the admin looks after several.
 */
export default function LeavePolicyEntryPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const activeInstitutionId = useActiveInstitutionId();
  const { institutions, loading, error, reload } = useInstitutions(tenantId, {
    enabled: !activeInstitutionId,
  });
  const [picked, setPicked] = useState("");

  const target =
    activeInstitutionId ||
    picked ||
    (institutions.length === 1 ? institutions[0].institutionId : "");
  if (target) return <Navigate to={`/admin/institutions/${target}/leave-policy`} replace />;

  return (
    <div className="app-page">
      <PageHeader
        title="Leave policy"
        description="Choose the institution whose leave rules you want to set."
      />
      {loading ? (
        <div role="status" aria-label="Finding your institution">
          <SkeletonText lines={2} />
        </div>
      ) : error ? (
        <ErrorState
          title="Your institutions could not load"
          message="Check your connection and try again."
          action={
            <Button variant="secondary" onClick={() => void reload()}>
              Retry
            </Button>
          }
        />
      ) : institutions.length === 0 ? (
        <EmptyState
          title="No institution found"
          description="No institution was found for your account. Ask your Admin to check your access."
        />
      ) : (
        <InstitutionPicker
          id="leave-policy-institution"
          institutions={institutions}
          value={picked}
          onChange={setPicked}
        />
      )}
    </div>
  );
}
