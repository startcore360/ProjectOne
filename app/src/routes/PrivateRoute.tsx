import { useEffect } from "react";
import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAppSelector } from "../store/hooks";
import { useSupportSession } from "../features/support/useSupportSession";
import { getAccessToken } from "../services/tokenStorage";

// Wraps pages that require a signed-in user. If nobody's signed in, it sends them to /login
// instead of showing the page. It also enforces the forced first-time password change here,
// client-side: if the signed-in user still owes a password change, every private page except
// /change-password itself redirects there - the backend's MustChangePasswordFilter enforces
// the same rule server-side, so this is a UX convenience, not the real security boundary.
export default function PrivateRoute() {
  const isAuthenticated = useAppSelector((state) => state.auth.isAuthenticated);
  const mustChangePassword = useAppSelector((state) => state.auth.user?.mustChangePassword);
  const location = useLocation();
  const { isSupportSession } = useSupportSession();
  const hasAccessToken = !!getAccessToken();

  // Browsers may restore a protected document from the back/forward cache without remounting
  // React. Redux can therefore still say "authenticated" even though logout/session expiry
  // already removed the credentials. Re-check the credential on every BFCache restoration.
  useEffect(() => {
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted && !isSupportSession && !getAccessToken()) {
        window.location.replace("/login");
      }
    };
    window.addEventListener("pageshow", onPageShow);
    return () => window.removeEventListener("pageshow", onPageShow);
  }, [isSupportSession]);

  if ((!isAuthenticated || !hasAccessToken) && !isSupportSession) {
    return <Navigate to="/login" replace />;
  }
  if (!isSupportSession && mustChangePassword && location.pathname !== "/change-password") {
    return <Navigate to="/change-password" replace />;
  }
  return <Outlet />;
}
