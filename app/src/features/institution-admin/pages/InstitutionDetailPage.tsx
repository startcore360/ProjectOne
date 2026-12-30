import { useCallback } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { getInstitutionDetail } from "../api/academicHierarchyApi";
import { institutionService, type InstitutionItem } from "../api/institutionService";
import { ResultPublisherPanel } from "../components/institutions/ResultPublisherPanel";
import { DetailFrame } from "./DetailPageFrame";

export default function InstitutionDetailPage() {
  const { institutionId } = useParams<{ institutionId: string }>();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);

  const { can, permissions } = useTenantAccess();
  // Only a university-wide admin may choose who publishes; a College Admin holds the same action for one college only.
  const mayChoose = can("INSTITUTION_CREATE_DRAFT") && permissions?.scopeType === "TENANT";

  const load = useCallback(async () => {
    if (!tenantId) throw new Error("Tenant context is unavailable");
    if (!institutionId) throw new Error("Missing institution identifier");
    const record = await getInstitutionDetail(tenantId, institutionId);
    if (record.institutionType !== "COLLEGE" || !mayChoose) return record;
    // Only a university has the choice; a standalone college always publishes its own results.
    const { tenantType } = await institutionService.getHierarchy(tenantId);
    return { ...record, publisherCanBeChosen: tenantType === "UNIVERSITY_GROUP" };
  }, [tenantId, institutionId, mayChoose]);

  return (
    <DetailFrame
      title="Institution details"
      description="See the main details of this institution, such as its name, type and status."
      backTo="/admin/institutions"
      backLabel="Institutions"
      load={load}
      fields={[
        "institutionId",
        "institutionCode",
        "institutionName",
        "institutionType",
        "status",
        "externalUniversityMode",
        "underUniversity",
        "addressLine",
        "city",
        "stateName",
        "postalCode",
        "principalInviteEmail",
        "settingsJson",
      ]}
      extra={(record, reload) => {
        if (record.institutionType !== "COLLEGE" || !tenantId) return null;
        return (
          <ResultPublisherPanel
            tenantId={tenantId}
            institution={record as unknown as InstitutionItem}
            canChoose={record.publisherCanBeChosen === true}
            onReload={reload}
          />
        );
      }}
    />
  );
}
