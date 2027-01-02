import { useEffect } from "react";
import { Navigate, Outlet } from "react-router-dom";
import { getAccessToken } from "../services/tokenStorage";
import { useHasSession } from "./useHasSession";

// The opposite of PrivateRoute: wraps pages meant only for signed-OUT
// visitors, like the login page. If someone is already signed in and tries
// to visit one of these pages, it redirects them to the dashboard instead.
//
// Browsers can also bring the login page back from their "back/forward cache" with the old screen
// as it was, without running any code, so the check above never happens. The "pageshow" listener
// catches that case: if a session exists, leave the login page at once.
export default function PublicRoute() {
  // Same rule as PrivateRoute: a stale "signed in" flag without a token must show the login page,
  // or the two guards send the person back and forth forever.
  const hasSession = useHasSession();

  useEffect(() => {
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted && getAccessToken()) window.location.replace("/");
    };
    window.addEventListener("pageshow", onPageShow);
    return () => window.removeEventListener("pageshow", onPageShow);
  }, []);

  return !hasSession ? <Outlet /> : <Navigate to="/" replace />;
}
