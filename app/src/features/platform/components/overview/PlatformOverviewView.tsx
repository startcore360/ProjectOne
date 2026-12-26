import { usePlatformAccess } from "../../platformAccess";
import { ProductOwnerDashboard } from "./ProductOwnerDashboard";
import { PlatformAdminDashboard } from "./PlatformAdminDashboard";
import { BillingManagerDashboard } from "./BillingManagerDashboard";
import { SupportManagerDashboard } from "./SupportManagerDashboard";
import { ReleaseManagerDashboard } from "./ReleaseManagerDashboard";
import { DataProtectionOfficerDashboard } from "./DataProtectionOfficerDashboard";

// One dashboard per platform role. The route only lets platform roles in.
export function PlatformOverviewView() {
  const { role } = usePlatformAccess();
  if (role === "PRODUCT_OWNER") return <ProductOwnerDashboard />;
  if (role === "PLATFORM_ADMIN") return <PlatformAdminDashboard />;
  if (role === "BILLING_MANAGER") return <BillingManagerDashboard />;
  if (role === "SUPPORT_MANAGER") return <SupportManagerDashboard />;
  if (role === "RELEASE_MANAGER") return <ReleaseManagerDashboard />;
  if (role === "DATA_PROTECTION_OFFICER") return <DataProtectionOfficerDashboard />;
  return null;
}

export const PlatformOverviewPage = PlatformOverviewView;
