import { schoolInitials } from "./schoolInitials";

export interface SchoolIdentityProps {
  /** The tenant's display name (platform.tenant.tenant_name); null when unknown. */
  name: string | null;
  /** Object URL of the tenant's uploaded logo, if any. */
  logoUrl: string | null;
  /** True while the branding response is still on its way. */
  loading: boolean;
  /** The signed-in user's role in this school, e.g. "School admin" or "Student space". */
  roleLabel: string;
  /** card: sidebar / mobile drawer. compact: one-line mobile top bar. */
  variant?: "card" | "compact";
}

// The school's identity in the app shell: logo (or initials) + school name + the user's role in it.
// Every tenant user - admin, staff, student - sees whose school they are signed in to.
// Renders nothing once loading has finished without a name, so the caller keeps its old label.
export function SchoolIdentity({ name, logoUrl, loading, roleLabel, variant = "card" }: SchoolIdentityProps) {
  if (loading && !name) {
    return (
      <div className={`app-school-chip app-school-chip--${variant} app-school-chip--loading`} aria-busy="true" aria-label="Loading school">
        <span className="app-school-chip__logo app-school-chip__logo--skeleton" aria-hidden="true" />
        <span className="app-school-chip__text" aria-hidden="true">
          <span className="app-school-chip__skeleton-line" />
          {variant === "card" && <span className="app-school-chip__skeleton-line app-school-chip__skeleton-line--short" />}
        </span>
      </div>
    );
  }
  if (!name) return null;

  return (
    <div className={`app-school-chip app-school-chip--${variant}`} title={`${name} · ${roleLabel}`}>
      <span className={`app-school-chip__logo${logoUrl ? "" : " app-school-chip__logo--initials"}`} aria-hidden="true">
        {logoUrl ? <img src={logoUrl} alt="" decoding="async" /> : schoolInitials(name)}
      </span>
      <span className="app-school-chip__text">
        {variant === "card" && <small className="app-school-chip__kicker">Signed in to</small>}
        <strong className="app-school-chip__name">{name}</strong>
        <small className="app-school-chip__role">{roleLabel}</small>
      </span>
    </div>
  );
}
