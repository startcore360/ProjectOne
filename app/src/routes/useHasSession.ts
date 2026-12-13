import { useAppSelector } from "../store/hooks";
import { getAccessToken } from "../services/tokenStorage";

/**
 * WHAT: whether this tab really has a signed-in session: Redux says signed in AND the access token
 * is still stored.
 * WHY: after a logout in another tab, a session expiry or a back/forward-cache restore, Redux can still
 * say "signed in" while the token is already gone. Every route guard must use this same rule. When
 * PrivateRoute checked the token but PublicRoute and the "/" entry did not, the app bounced
 * "/" -> "/dashboard" -> "/login" -> "/" forever and froze the tab.
 */
export function useHasSession(): boolean {
  const isAuthenticated = useAppSelector((state) => state.auth.isAuthenticated);
  return isAuthenticated && !!getAccessToken();
}
