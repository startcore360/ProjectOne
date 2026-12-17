import { Navigate, Outlet } from "react-router-dom";
import { useAppSelector } from "../store/hooks";

/** Role Preview is a Platform Owner-only product-design surface, not a tenant or support tool. */
export default function PlatformOwnerRoute() {
  const platformRole = useAppSelector((state) => state.auth.user?.platformRole);
  return platformRole === "PRODUCT_OWNER" ? <Outlet /> : <Navigate to="/dashboard" replace />;
}
