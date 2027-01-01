import { useCallback } from "react";
import { Link } from "react-router-dom";
import { SkeletonText } from "../../../design-system/components";
import { useLoad } from "../../leave/hooks/useLoad";
import { lateFeeService } from "../api/lateFeeService";
import { ruleSentence } from "../lib/lateFeeText";

/** The late fee rule in use, for the fee policy tab. Rules are changed on the Late fees page. */
export function CurrentLateFeeRule({ tenantId, institutionId }: { tenantId: string; institutionId: string }) {
  const load = useCallback(() => lateFeeService.rules(tenantId, institutionId), [tenantId, institutionId]);
  const { data, denied, error } = useLoad(load);
  if (denied) return null;
  const rule = data?.items.find((item) => item.phase === "CURRENT");
  return (
    <>
      <h3 className="app-fee-heading">Late fee</h3>
      {error ? <p>{error}</p> : !data ? <SkeletonText /> : <p>{rule ? ruleSentence(rule) : "No late fee rule is in use."}</p>}
      <p><Link to="/finance/late-fees?tab=rules">Open late fee rules</Link></p>
    </>
  );
}
