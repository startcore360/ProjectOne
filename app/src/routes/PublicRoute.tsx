import { useEffect } from "react";
import { Navigate, Outlet } from "react-router-dom";
import { useAppSelector } from "../store/hooks";
import { getAccessToken } from "../services/tokenStorage";

// The opposite of PrivateRoute: wraps pages meant only for signed-OUT
// visitors, like the login page. If someone is already signed in and tries
// to visit one of these pages, it redirects them to the dashboard instead.
//
// Browsers can also bring the login page back from their "back/forward cache" with the old screen
// as it was, without running any code, so the check above never happens. The "pageshow" listener
// catches that case: if a session exists, leave the login page at once.
export default function PublicRoute() {
  const isAuthenticated = useAppSelector((state) => state.auth.isAuthenticated);

  useEffect(() => {
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted && getAccessToken()) window.location.replace("/");
    };
    window.addEventListener("pageshow", onPageShow);
    return () => window.removeEventListener("pageshow", onPageShow);
  }, []);

  return !isAuthenticated ? <Outlet /> : <Navigate to="/" replace />;
}
