import { Link, useLocation } from "react-router-dom";
import { EmptyState } from "../design-system/components";
import { useAppSelector } from "../store/hooks";
import { canOpenPlatformConsole, platformLandingPath } from "../features/platform/platformAccess";

/**
 * Shown for any address the app does not have a page for. It stands on its own (no sidebar), so it
 * works the same for signed-in and signed-out visitors. The button goes to the right home for the
 * visitor: their dashboard, the platform console, or the sign-in page.
 */
export default function NotFoundPage() {
  const location = useLocation();
  const user = useAppSelector((s) => s.auth.user);
  const signedIn = useAppSelector((s) => s.auth.isAuthenticated);
  const home = !signedIn
    ? { to: "/login", label: "Go to sign in" }
    : canOpenPlatformConsole(user?.platformRole)
      ? { to: platformLandingPath(user?.platformRole), label: "Go to the platform console" }
      : { to: "/dashboard", label: "Go to my dashboard" };

  return (
    <main className="app-page" id="main-content" tabIndex={-1}>
      <EmptyState
        variant="page"
        icon="search"
        title="We could not find that page"
        description={`There is nothing at ${location.pathname}. The link may be old or mistyped, or the page may have moved.`}
        action={<Link className="eds-button eds-button--primary" to={home.to}>{home.label}</Link>}
      />
    </main>
  );
}
