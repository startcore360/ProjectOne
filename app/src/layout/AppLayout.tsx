import {
  canOpenPlatformConsole,
  filterPlatformNavigation,
  loadPlatformPermissions,
  usePlatformAccess,
} from "../features/platform/platformAccess";
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { Button, Notice, toast } from "../design-system/components";
import { idleLogout, logout } from "../services/authManager";
import { useAppDispatch, useAppSelector } from "../store/hooks";
import { Icon } from "../components/ui/Icon";
import { NavSearch } from "./NavSearch";
import { TENANT_FEATURES } from "./navFeatures";
import { usePinnedNav } from "./usePinnedNav";
import { getPageTitle } from "../routes/routeTitles";
import { TENANT_ROUTE_ACTIONS } from "../routes/tenantRouteActions";
import Edu360Logo from "../assets/Edu360Logo";
import "./AppLayout.css";
import { ThemeToggle } from "../components/ui";
import { RoleSwitcher } from "../components/layout/RoleSwitcher";
import { NotificationBell } from "../features/notifications/components/NotificationBell";
import { PlatformNotificationBell } from "../features/platform/components/notifications/PlatformNotificationBell";
import { useLiveSocket } from "../features/live/liveSocket";
import { SESSION_IDLE_LIMIT_MS, startInactivityTracker } from "../services/inactivityTracker";
import api from "../services/axios";
import { useProfilePhoto } from "../features/profile/hooks/useProfilePhoto";
import { roleDashboardByCode } from "../features/role-previews/roleDashboardCatalog";
import { useTenantAccess } from "../features/profile/hooks/useTenantAccess";
import { tenantPermissionsService } from "../features/profile/api/tenantPermissionsService";
import { useSupportSession } from "../features/support/useSupportSession";
import { SupportSessionBanner } from "../features/support/SupportSessionBanner";
import { useTenantBranding } from "../features/branding/useTenantBranding";
import { TrialExpiredBanner } from "../features/branding/TrialExpiredBanner";
import { SchoolIdentity } from "./SchoolIdentity";
import {
  groupNavigation,
  personalNavigation,
  platformNavigation,
  studentNavigation,
  STUDENT_LEAVE_PATH,
  MY_LEAVE_PATH,
  MY_REQUESTS_PATH,
  phoneBarItems,
  guardianNavigation,
  supportSessionNavigation,
  tenantNavigation,
  type NavItem,
  type NavLevel,
} from "./navigationConfig";


// Routes.tsx mounts AppLayout under more than one parent route (university, platform, general),
// so moving between those groups rebuilds the whole shell, including the sidebar. Remember where
// the menu list was scrolled so the rebuilt sidebar opens at the same place, not back at the top.
let savedNavScrollTop = 0;

/** Gives every search box its "leaving" light: when focus leaves one, mark it for a moment so CSS can play it. */
function useSearchGlow() {
  useEffect(() => {
    const box = (target: EventTarget | null) => (target instanceof Element ? target.closest<HTMLElement>(".app-search, .app-topsearch__box") : null);
    const timers = new WeakMap<HTMLElement, number>();
    const onOut = (event: FocusEvent) => {
      const el = box(event.target);
      if (!el || el.contains(event.relatedTarget as Node | null)) return;
      el.dataset.glow = "out";
      window.clearTimeout(timers.get(el));
      timers.set(el, window.setTimeout(() => { delete el.dataset.glow; }, 1150));
    };
    const onIn = (event: FocusEvent) => {
      const el = box(event.target);
      if (el) { window.clearTimeout(timers.get(el)); delete el.dataset.glow; }
    };
    // Pressing Return finishes a search the same way clicking away does: the box lets go of focus, so the same
    // closing light plays. Waits one tick so the form or result handler still runs first.
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Enter" || event.isComposing) return;
      const input = event.target;
      if (input instanceof HTMLInputElement && box(input)) window.setTimeout(() => input.blur(), 0);
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("focusout", onOut);
    document.addEventListener("focusin", onIn);
    return () => { document.removeEventListener("keydown", onKey); document.removeEventListener("focusout", onOut); document.removeEventListener("focusin", onIn); };
  }, []);
}

const DEFAULT_CLOSED_GROUPS = ["Setup", "Governance", "Campus", "Reports & help"];
const FOLDED_GROUPS_KEY = "edu360-nav-closed-groups-v2";
const FOLDED_GROUPS_SHORT_KEY = "edu360-nav-closed-groups-short";
/** A menu with this many links or fewer is short enough to show in full. */
const SHORT_MENU_MAX = 20;

function readFoldedGroups(key: string, defaults: string[]): Set<string> {
  try {
    const stored = localStorage.getItem(key);
    return new Set<string>(stored === null ? defaults : (JSON.parse(stored) as string[]));
  } catch {
    return new Set<string>(defaults);
  }
}

/** Pages that sit under another menu item's address but belong to a different menu item. */
const NAV_HOME_OVERRIDES: [RegExp, string][] = [
  [/^\/admin\/institutions\/[^/]+\/leave-policy\/?$/, "/admin/setup/leave-policy"],
];

export default function AppLayout() {
  const user = useAppSelector((s) => s.auth.user);
  const { isSupportSession, session } = useSupportSession();
  // E1-S4: tenant users see their tenant's logo and colours; the platform console never does.
  const { logoUrl: tenantLogoUrl, tenantName, tenantType, loading: tenantBrandingLoading } =
    useTenantBranding(user?.platformRole ? null : user?.tenantId);
  useLiveSocket(user?.tenantId ?? null, Boolean(user?.platformRole));
  const navigate = useNavigate();
  const location = useLocation();
  const [moreOpen, setMoreOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(() => {
    try {
      const stored = localStorage.getItem("edu360-sidebar-collapsed");
      if (stored !== null) return stored === "true";
      return typeof window !== "undefined" && window.innerWidth <= 1024;
    } catch {
      return false;
    }
  });
  const [logoSpin, setLogoSpin] = useState<"cw" | "ccw" | null>(null);
  const toggleSidebar = () => {
    setSidebarCollapsed((v) => {
      const next = !v;
      try { localStorage.setItem("edu360-sidebar-collapsed", String(next)); } catch { /* noop */ }
      setLogoSpin(next ? "cw" : "ccw");
      return next;
    });
  };
  // Clear spin class after animation completes so re-renders don't replay it
  useEffect(() => {
    if (!logoSpin) return undefined;
    const t = setTimeout(() => setLogoSpin(null), 420);
    return () => clearTimeout(t);
  }, [logoSpin]);
  // Scroll the page to the top whenever the route path changes.
  useEffect(() => { window.scrollTo({ top: 0, behavior: "instant" }); }, [location.pathname]);

  // Auto-collapse expanded sidebar drawer on tablet navigation
  useEffect(() => {
    if (typeof window !== "undefined" && window.innerWidth <= 1024) {
      setSidebarCollapsed(true);
    }
  }, [location.pathname]);

  // Adjust default rail on resize when no manual preference is stored
  useEffect(() => {
    if (typeof window === "undefined") return;
    const handleResize = () => {
      try {
        if (localStorage.getItem("edu360-sidebar-collapsed") === null) {
          if (window.innerWidth <= 1024) {
            setSidebarCollapsed(true);
          }
        }
      } catch {
        /* noop */
      }
    };
    window.addEventListener("resize", handleResize);
    return () => window.removeEventListener("resize", handleResize);
  }, []);

  // Sidebar groups can be folded so a long menu stays short (D10: 4-7 links per group). Groups that
  // are rarely used start folded; whatever the person chooses is remembered. The group holding the
  // page they are on is always open, so the current page is never hidden.
  // Only the tenant's rarely used groups start folded. The platform console menu is short, so none of it is hidden (the
  // Security policy item used to sit inside a folded group and looked missing). The key is versioned so a saved choice
  // made under the old defaults does not keep hiding items.
  // A short menu (Librarian, Transport, teachers) starts fully open: there, "Campus" holds the person's main page and
  // folding it made Library and Transport look missing. Its choices are saved separately from the long menu's.
  const [foldedGroups, setFoldedGroups] = useState(() => ({
    long: readFoldedGroups(FOLDED_GROUPS_KEY, DEFAULT_CLOSED_GROUPS),
    short: readFoldedGroups(FOLDED_GROUPS_SHORT_KEY, []),
  }));

  // User card ⋮ menu
  const [userMenuOpen, setUserMenuOpen] = useState(false);
  const userMenuRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!userMenuOpen) return undefined;
    const handler = (e: MouseEvent) => {
      if (userMenuRef.current && !userMenuRef.current.contains(e.target as Node)) setUserMenuOpen(false);
    };
    document.addEventListener("mousedown", handler);
    return () => document.removeEventListener("mousedown", handler);
  }, [userMenuOpen]);
  // Close the mobile Menu drawer on every navigation (location.key changes even when the path
  // is the same, e.g. a role switch that lands on /dashboard while already there). Adjusting
  // state during render on a changed key is React's documented alternative to an effect.
  const [drawerLocationKey, setDrawerLocationKey] = useState(location.key);
  if (drawerLocationKey !== location.key) {
    setDrawerLocationKey(location.key);
    if (moreOpen) setMoreOpen(false);
  }

  // Auto-hide mobile navigation on scroll down, auto-reveal on scroll up (smooth threshold-based)
  const [mobileNavHidden, setMobileNavHidden] = useState(false);
  const lastScrollYRef = useRef(0);
  const accumulatedDeltaRef = useRef(0);

  useEffect(() => {
    let ticking = false;
    const HIDE_THRESHOLD = 45; // Must scroll down 45px continuously to hide
    const REVEAL_THRESHOLD = 20; // Must scroll up 20px continuously to reveal

    const handleScroll = () => {
      if (ticking) return;
      ticking = true;
      requestAnimationFrame(() => {
        const currentScrollY = Math.max(0, window.scrollY || document.documentElement.scrollTop || 0);
        const diff = currentScrollY - lastScrollYRef.current;

        // Reset accumulated delta if scroll direction reverses
        if ((diff > 0 && accumulatedDeltaRef.current < 0) || (diff < 0 && accumulatedDeltaRef.current > 0)) {
          accumulatedDeltaRef.current = 0;
        }
        accumulatedDeltaRef.current += diff;

        // Near top of page: always reveal
        if (currentScrollY <= 48) {
          setMobileNavHidden(false);
          accumulatedDeltaRef.current = 0;
        }
        // Near bottom of page: always reveal so bottom actions / footer are accessible
        else if (window.innerHeight + currentScrollY >= document.documentElement.scrollHeight - 40) {
          setMobileNavHidden(false);
          accumulatedDeltaRef.current = 0;
        }
        // Downward continuous scroll exceeds threshold: smoothly hide
        else if (accumulatedDeltaRef.current > HIDE_THRESHOLD) {
          setMobileNavHidden(true);
        }
        // Upward continuous scroll exceeds threshold: smoothly reveal
        else if (accumulatedDeltaRef.current < -REVEAL_THRESHOLD) {
          setMobileNavHidden(false);
        }

        lastScrollYRef.current = currentScrollY;
        ticking = false;
      });
    };

    window.addEventListener("scroll", handleScroll, { passive: true });
    return () => window.removeEventListener("scroll", handleScroll);
  }, []);

  // Show mobile nav on route changes
  useEffect(() => {
    setMobileNavHidden(false);
    lastScrollYRef.current = 0;
    accumulatedDeltaRef.current = 0;
  }, [location.pathname]);
  const name = user?.displayName?.trim() || "Account";
  const dispatch = useAppDispatch();
  const { serverActions, permissionsLoaded: platformPermissionsLoaded, permissionsFailed: platformPermissionsFailed, customRoleName } = usePlatformAccess();
  const [retryingPermissions, setRetryingPermissions] = useState(false);
  const { canAny: canTenantAny, loading: tenantPermissionsLoading, error: tenantPermissionsError, permissions: tenantPermissions } = useTenantAccess();

  // Role / Level detection
  const previewRoleCode = location.pathname.startsWith("/role-preview/")
    ? location.pathname.split("/role-preview/")[1]
    : null;
  const effectiveRoleCode = previewRoleCode || user?.roleCode;
  const roleProfile = effectiveRoleCode ? roleDashboardByCode(effectiveRoleCode) : undefined;
  const roleLevel = roleProfile?.level;

  // Labels (footer role, sidebar scope, top-bar context) always describe the signed-in user.
  // A role preview changes the navigation only, never these labels.
  const ownRoleCode = user?.roleCode;
  const ownRoleProfile = ownRoleCode ? roleDashboardByCode(ownRoleCode) : undefined;
  const ownRoleLevel = ownRoleProfile?.level;
  // UX-21: the scope label ("University"/"College"/"School" in the top breadcrumb) must follow the
  // TENANT's kind, not the role level. A tenant-wide role (Management) has level "Tenant", which used
  // to fall through to "University" even inside a school, so a school's Management saw
  // "… / University / Overview". When the tenant type is known it is the ground truth; the role-based
  // guess is only a fallback for when branding has not loaded yet.
  const labelIsUniversity = tenantType
    ? tenantType === "UNIVERSITY_GROUP"
    : (ownRoleLevel === "University" || ownRoleLevel === "Tenant" ||
       ownRoleCode === "UNIVERSITY_ADMIN" || ownRoleCode === "VICE_CHANCELLOR");
  const labelIsCollege = tenantType
    ? tenantType === "STANDALONE_COLLEGE"
    : (ownRoleLevel === "College" || ownRoleCode === "COLLEGE_ADMIN" || ownRoleCode === "PRINCIPAL_COLLEGE");
  const labelIsSchool = tenantType
    ? tenantType === "STANDALONE_SCHOOL"
    : (ownRoleLevel === "School" || ownRoleCode === "SCHOOL_ADMIN" || ownRoleCode === "SCHOOL_PRINCIPAL");

  const role = isSupportSession
    ? (session?.ticketNumber ? `Support (${session.ticketNumber})` : "Support Operator")
    : (customRoleName ??
       user?.roleName ??
       (ownRoleProfile ? ownRoleProfile.name : null) ??
       (user?.roleCode ? user.roleCode.replaceAll("_", " ").toLowerCase().replace(/\b\w/g, (letter) => letter.toUpperCase()) : null) ??
       ((user?.platformRole ?? user?.userType)?.replaceAll("_", " ").toLowerCase().replace(/\b\w/g, (letter) => letter.toUpperCase()) || "Member"));

  const isPlatformConsole = canOpenPlatformConsole(user?.platformRole);
  const isStudent = user?.userType === "STUDENT";
  const isUniversityLevel =
    roleLevel === "University" ||
    roleLevel === "Tenant" ||
    effectiveRoleCode === "UNIVERSITY_ADMIN" ||
    effectiveRoleCode === "VICE_CHANCELLOR";
  const isCollegeLevel =
    roleLevel === "College" ||
    effectiveRoleCode === "COLLEGE_ADMIN" ||
    effectiveRoleCode === "PRINCIPAL_COLLEGE";
  const isSchoolLevel =
    roleLevel === "School" ||
    effectiveRoleCode === "SCHOOL_ADMIN" ||
    effectiveRoleCode === "SCHOOL_PRINCIPAL";

  const initials = name.split(/\s+/).filter(Boolean).slice(0, 2).map((x) => x[0]?.toUpperCase()).join("") || "A";
  const photoObjectUrl = useProfilePhoto(user?.photoUrl, user?.photoRevision, user?.id);
  const avatar = photoObjectUrl
    ? <img className="app-user__avatar app-user__avatar--photo" src={photoObjectUrl} alt="" loading="lazy" decoding="async" />
    : <span className="app-user__avatar">{initials}</span>;
  // I-06: the idle limit is the platform security policy value; 30 minutes until it is read.
  const [idleLimitMs, setIdleLimitMs] = useState(SESSION_IDLE_LIMIT_MS);
  useEffect(() => {
    // A support-session token only carries authority for /tenants/{id}/... paths; this
    // endpoint is unrelated to the support session's own fixed, ticket-bound expiry.
    if (isSupportSession) return;
    api.get<{ idleTimeoutMinutes?: number }>("/auth/session-settings")
      .then(({ data }) => { if (data.idleTimeoutMinutes && data.idleTimeoutMinutes > 0) setIdleLimitMs(data.idleTimeoutMinutes * 60_000); })
      .catch(() => { /* keep the default limit */ });
  }, [isSupportSession]);
  useEffect(() => startInactivityTracker(() => { void idleLogout(); }, idleLimitMs), [idleLimitMs]);
  const signOut = async () => {
    savedNavScrollTop = 0;
    try { await logout(); } catch { /* Always clear the local signed-in view. */ }
    finally { navigate("/login", { replace: true }); }
  };
  const userId = user?.id;
  useEffect(() => {
    if (isPlatformConsole && userId) void loadPlatformPermissions(dispatch, userId);
  }, [isPlatformConsole, userId, dispatch]);

  // Bootstrap also runs after refresh/hydrate; login and role-switch flows dispatch the same
  // permission load. Tenant/user mismatches are never allowed to reuse a previous scope.
  useEffect(() => {
    if (!user?.tenantId || user.platformRole || tenantPermissionsLoading || tenantPermissionsError) return;
    if (tenantPermissions?.tenantId !== user.tenantId || tenantPermissions?.userAccountId !== user.id) {
      void tenantPermissionsService.reload();
    }
  }, [user?.tenantId, user?.id, user?.platformRole, tenantPermissionsLoading, tenantPermissionsError, tenantPermissions?.tenantId, tenantPermissions?.userAccountId]);

  const scopeLabel = isSupportSession
    ? "SUPPORT SESSION"
    : isPlatformConsole
    ? "PLATFORM"
    : isStudent
      ? "STUDENT SPACE"
      : labelIsUniversity
        ? "UNIVERSITY"
        : labelIsCollege
          ? "COLLEGE"
          : labelIsSchool
            ? "SCHOOL"
            : location.pathname.startsWith("/admin")
              ? "UNIVERSITY"
              : "WORKSPACE";

  // Only admins are labelled "admin"; a teacher or principal sees just the institution kind.
  const isOwnAdmin = ownRoleCode === "UNIVERSITY_ADMIN" || ownRoleCode === "COLLEGE_ADMIN" || ownRoleCode === "SCHOOL_ADMIN" || !ownRoleCode;
  const contextLabel = isSupportSession
    ? (session?.ticketNumber ? `Ticket ${session.ticketNumber}` : "Support diagnostic")
    : isPlatformConsole
    ? "Platform console"
    : isStudent
      ? "Student space"
      : labelIsUniversity
        ? (isOwnAdmin ? "University admin" : "University")
        : labelIsCollege
          ? (isOwnAdmin ? "College admin" : "College")
          : labelIsSchool
            ? (isOwnAdmin ? "School admin" : "School")
            : location.pathname.startsWith("/admin")
              ? "University admin"
              : "Workspace";

  // Bug 1 (QA): every tenant user sees whose school they are in. Not in the platform console or a
  // support session - those are EDU 360's own staff, not the school's.
  const showSchoolIdentity = !isPlatformConsole && !isSupportSession && !user?.platformRole && Boolean(user?.tenantId)
    && (tenantBrandingLoading || Boolean(tenantName));
  const schoolRoleLabel = isStudent ? "Student space" : role;
  const schoolIdentity = showSchoolIdentity
    ? <SchoolIdentity name={tenantName} logoUrl={tenantLogoUrl} loading={tenantBrandingLoading} roleLabel={schoolRoleLabel} />
    : null;

  // One menu definition for every role (navigationConfig.ts). Tenant items show only when the active role
  // holds one of the item's action codes, the same codes that gate the page itself.
  const navLevel: NavLevel = isUniversityLevel
    ? "university"
    : isCollegeLevel
      ? "college"
      : isSchoolLevel
        ? "school"
        : location.pathname.startsWith("/admin")
          ? "university"
          : "workspace";
  const canSee = (item: NavItem) =>
    (!item.anyOf || (!tenantPermissionsLoading && canTenantAny(item.anyOf))) &&
    (!item.roles || item.roles.includes(tenantPermissions?.activeRoleCode ?? ""));

  const baseNavigation: NavItem[] = isSupportSession
    ? supportSessionNavigation
    : isPlatformConsole
      ? filterPlatformNavigation(platformNavigation, platformPermissionsLoaded ? serverActions : [])
      : user?.userType === "GUARDIAN"
        ? guardianNavigation.filter(canSee)
        : isStudent
        ? studentNavigation.filter((item) => (item.to !== STUDENT_LEAVE_PATH && item.to !== "/student/medical-exemptions") || canSee(item))
        : tenantNavigation(navLevel).filter(canSee).map((item) =>
          // Someone who can only raise or handle complaints finds them under that name.
          item.to === "/governance" && !canTenantAny([...TENANT_ROUTE_ACTIONS.disciplinaryIncidents]) ? { ...item, label: "Grievances" } : item);

  const baseFeatureNavigation = baseNavigation;
  const hasPersonalNav = !isPlatformConsole && !isSupportSession;
  // Payslips exist only for staff; a parent or student has none (QA-079).
  const personalItems = personalNavigation.filter(
    (item) => {
      if (item.to === MY_REQUESTS_PATH) return user?.userType === "STAFF" && !baseNavigation.some((entry) => entry.to === "/approvals");
      if (item.to === MY_LEAVE_PATH || item.to === "/self-service/payslips") return user?.userType === "STAFF";
      return true;
    },
  );
  const navigation: NavItem[] = hasPersonalNav ? [...baseFeatureNavigation, ...personalItems] : baseFeatureNavigation;

  // Sidebar overflow hint: overlay scrollbars (macOS, touch laptops) hide until hovered, so a
  // long menu gives no sign that more items sit below. Track whether the list can scroll
  // further in either direction and let CSS fade that edge, plus show a "More" button below.
  const navRef = useRef<HTMLElement>(null);
  const drawerRef = useRef<HTMLElement>(null);
  const moreTriggerRef = useRef<HTMLButtonElement>(null);
  const [navOverflow, setNavOverflow] = useState({ above: false, below: false });
  const updateNavOverflow = useCallback(() => {
    const el = navRef.current;
    if (!el) return;
    const above = el.scrollTop > 1;
    const below = el.scrollTop + el.clientHeight < el.scrollHeight - 1;
    setNavOverflow((prev) => (prev.above === above && prev.below === below ? prev : { above, below }));
  }, []);
  useEffect(() => {
    updateNavOverflow();
    const el = navRef.current;
    if (!el) return;
    window.addEventListener("resize", updateNavOverflow);
    // Remember the menu's scroll position (see savedNavScrollTop above).
    const rememberScroll = () => { savedNavScrollTop = el.scrollTop; };
    el.addEventListener("scroll", rememberScroll, { passive: true });
    const observer = typeof ResizeObserver !== "undefined" ? new ResizeObserver(updateNavOverflow) : null;
    observer?.observe(el);
    return () => {
      window.removeEventListener("resize", updateNavOverflow);
      el.removeEventListener("scroll", rememberScroll);
      observer?.disconnect();
    };
  }, [updateNavOverflow, navigation.length]);
  // Put the menu back where it was after the shell is rebuilt. This also re-runs when the list
  // grows (menu items appear once permissions load), because a short list clamps the scroll to 0.
  useLayoutEffect(() => {
    const el = navRef.current;
    if (el && savedNavScrollTop > 0 && el.scrollTop === 0) {
      el.scrollTop = savedNavScrollTop;
      updateNavOverflow();
    }
  }, [navigation.length, updateNavOverflow]);

  // Focus-trap for the mobile "more" drawer: matches the Modal pattern exactly.
  // Declared as a constant so the dep array stays stable.
  const DRAWER_FOCUSABLE = 'a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])';

  const closeMoreDrawer = useCallback(() => {
    setMoreOpen(false);
    moreTriggerRef.current?.focus();
  }, []);

  useEffect(() => {
    if (!moreOpen) return undefined;
    drawerRef.current?.focus();
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        closeMoreDrawer();
        return;
      }
      if (e.key !== "Tab" || !drawerRef.current) return;
      const focusable = Array.from(drawerRef.current.querySelectorAll<HTMLElement>(DRAWER_FOCUSABLE));
      if (focusable.length === 0) { e.preventDefault(); drawerRef.current.focus(); return; }
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const idx = focusable.indexOf(document.activeElement as HTMLElement);
      if (e.shiftKey && idx <= 0) { e.preventDefault(); last.focus(); }
      else if (!e.shiftKey && (idx === -1 || idx === focusable.length - 1)) { e.preventDefault(); first.focus(); }
    };
    document.addEventListener("keydown", handleKey);
    return () => document.removeEventListener("keydown", handleKey);
  }, [moreOpen, DRAWER_FOCUSABLE, closeMoreDrawer]);


  useSearchGlow();
  const { toggle: togglePin, isPinned, pinned } = usePinnedNav(user?.id);
  // Wherever you arrive from (search, a link, the back button), keep the most specific
  // active destination visible inside the sidebar's own scroll area.
  useEffect(() => {
    const frame = requestAnimationFrame(() => {
      const nav = navRef.current;
      if (!nav) return;
      const activeLinks = Array.from(nav.querySelectorAll<HTMLAnchorElement>(".app-nav__link.is-active[href]"));
      const link = activeLinks.reduce<HTMLAnchorElement | undefined>(
        (mostSpecific, candidate) => !mostSpecific || candidate.pathname.length > mostSpecific.pathname.length ? candidate : mostSpecific,
        undefined,
      );
      if (!link) return;

      const navBounds = nav.getBoundingClientRect();
      const linkBounds = link.getBoundingClientRect();
      // The edges of a scrolling list fade out, so the current page must sit clear of both fades.
      const inset = nav.scrollHeight > nav.clientHeight + 1 ? 34 : 3;
      const topInset = inset;
      const bottomInset = inset;
      const visibleTop = navBounds.top + nav.clientTop + topInset;
      const visibleBottom = navBounds.top + nav.clientTop + nav.clientHeight - bottomInset;
      const adjustment = linkBounds.top < visibleTop
        ? linkBounds.top - visibleTop
        : linkBounds.bottom > visibleBottom
          ? linkBounds.bottom - visibleBottom
          : 0;

      if (adjustment !== 0) {
        nav.scrollTo({ top: nav.scrollTop + adjustment, behavior: "instant" });
        updateNavOverflow();
      }
    });
    return () => cancelAnimationFrame(frame);
  }, [location.key, navigation.length, updateNavOverflow]);
  const menuLength = navigation.length <= SHORT_MENU_MAX ? "short" : "long";
  const closedGroups = foldedGroups[menuLength];
  const toggleGroup = (group: string) => {
    const next = new Set(closedGroups);
    if (next.has(group)) next.delete(group); else next.add(group);
    try { localStorage.setItem(menuLength === "short" ? FOLDED_GROUPS_SHORT_KEY : FOLDED_GROUPS_KEY, JSON.stringify([...next])); } catch { /* noop */ }
    setFoldedGroups((prev) => ({ ...prev, [menuLength]: next }));
  };
  const pinnedItems = pinned.map((to) => navigation.find((item) => item.to === to)).filter((item): item is NavItem => Boolean(item));
  const importantNav = phoneBarItems(navigation);
  const moreNav = navigation.filter((item) => !importantNav.includes(item));

  // Exactly one menu item is "current": the one whose address is the longest match for this page, or the one a
  // page names as its home (a page that lives under another menu item's address, like a school's leave policy,
  // which is reached at /admin/institutions/:id/leave-policy but belongs to "Leave policy", not "Institution").
  const homeOverride = NAV_HOME_OVERRIDES.find(([pattern]) => pattern.test(location.pathname))?.[1];
  // A menu item may point at a section of a page (the parent menu's "/guardian/portal?view=fees"): it is
  // current only when both the address and that ?view= match.
  const matchesPath = (to: string) => {
    if (to.includes("?")) return to === location.pathname + location.search;
    return to === location.pathname || (to !== "/" && to !== "/dashboard" && to !== "/platform" && location.pathname.startsWith(to + "/"));
  };
  const currentNavTo = homeOverride && navigation.some((item) => item.to === homeOverride)
    ? homeOverride
    : navigation.filter((item) => matchesPath(item.to)).reduce<string | undefined>(
        (best, item) => (best === undefined || item.to.length > best.length ? item.to : best), undefined);
  const isPathActive = (to: string) => to === currentNavTo;
  // Name of the current page for the top bar: its menu name, or the page's own title when it is not in this menu.
  const currentPageLabel = navigation.find((item) => item.to === currentNavTo)?.label ?? getPageTitle(location.pathname);

  const isImportantRouteActive = importantNav.some((item) => item.to === currentNavTo);
  const isMoreActive = !isImportantRouteActive && moreNav.some((item) => item.to === currentNavTo);

  const pinItem = (to: string) => {
    const dropped = togglePin(to);
    if (!dropped) return;
    const label = navigation.find((item) => item.to === dropped)?.label;
    toast.info(`You can pin 8 pages. ${label ? `${label} was` : "The oldest one was"} unpinned to make room.`);
  };
  const navLink = (item: (typeof navigation)[number], size = 20, pinnable = false) =>
    pinnable && !("disabled" in item && item.disabled) && item.to !== "/dashboard" && item.to !== "/platform"
      ? <div className="app-nav__row" key={item.to}>{navLink(item, size)}<button type="button" className={"app-nav__pin" + (isPinned(item.to) ? " is-pinned" : "")} aria-pressed={isPinned(item.to)} aria-label={isPinned(item.to) ? `Unpin ${item.label}` : `Pin ${item.label} to the top`} title={isPinned(item.to) ? "Unpin" : "Pin to the top"} onClick={() => pinItem(item.to)}><Icon name="star" size={14}/></button></div>
    : "disabled" in item && item.disabled
      ? <button key={item.label} type="button" disabled className="app-nav__link is-disabled" aria-label={`${item.label} — coming soon`}><Icon name={item.icon} size={size}/><span>{item.label} <small>Coming soon</small></span></button>
      : <NavLink key={item.to} to={item.to} end={item.to === "/" || item.to === "/dashboard" || item.to === "/platform"} title={item.label} onClick={() => setMoreOpen(false)} className={() => "app-nav__link" + (isPathActive(item.to) ? " is-active" : "")}><Icon name={item.icon} size={size}/><span>{item.label}</span></NavLink>;

  return <div className={`app-shell ${isPlatformConsole ? "app-shell--platform" : "app-shell--tenant"}`}>
    <a className="app-skip-link" href="#main-content" onClick={(event) => { event.preventDefault(); document.getElementById("main-content")?.focus(); }}>Skip to content</a>
    {/* Matches D10's .side-card: a grouped nav list with the signed-in identity and sign-out
        at the bottom of the sidebar itself, not in a separate top bar. Full list, never
        truncated - D10's sidebar never shows a "More" affordance, only its mobile bottom bar does. */}
    <aside className={`app-sidebar${sidebarCollapsed ? " app-sidebar--collapsed" : ""}`}>
      <button
        type="button"
        className="app-sidebar__handle"
        onClick={toggleSidebar}
        title={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
        aria-label={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
      >
        <Icon name={sidebarCollapsed ? "chevron-right" : "chevron-left"} size={12} />
      </button>
      <div className="app-brand-row">
        <span className="app-brand__logo-btn" aria-hidden="true">
          <Edu360Logo variant="mark" className={`app-brand__mark${logoSpin === "cw" ? " app-brand__mark--spin-cw" : logoSpin === "ccw" ? " app-brand__mark--spin-ccw" : ""}`} />
        </span>
        <NavLink className="app-brand__name" to={isPlatformConsole ? "/platform" : "/dashboard"}>EDU <strong>360</strong></NavLink>
      </div>
      {schoolIdentity ?? <p className="app-sidebar__label">{scopeLabel}</p>}
      <div className="app-nav-wrap">
        <nav
          ref={navRef}
          onScroll={updateNavOverflow}
          className={"app-nav" + (navOverflow.above ? " app-nav--more-above" : "") + (navOverflow.below ? " app-nav--more-below" : "")}
          aria-label="Main navigation"
        >
          {pinnedItems.length > 0 && (
            <div className="app-nav__group app-nav__group--pinned">
              <p className="app-nav__group-label">Pinned</p>
              <div className="app-nav__group-items">{pinnedItems.map((item) => navLink(item, 20, true))}</div>
            </div>
          )}
          {groupNavigation(navigation).map((run, runIndex) => {
            if (!run.group) return run.items.map((item) => navLink(item, 20, true));
            const holdsCurrentPage = run.items.some((item) => isPathActive(item.to));
            const open = sidebarCollapsed || holdsCurrentPage || !closedGroups.has(run.group);
            const panelId = `nav-group-${runIndex}`;
            return (
              <div className="app-nav__group" key={run.group}>
                {sidebarCollapsed ? (
                  <hr className="app-nav__divider" aria-hidden="true" />
                ) : (
                  <button
                    type="button"
                    className={"app-nav__group-toggle" + (holdsCurrentPage ? " has-current" : "")}
                    aria-expanded={open}
                    aria-controls={panelId}
                    onClick={() => toggleGroup(run.group)}
                  >
                    <span>{run.group}</span>
                    <Icon name="chevron-down" size={14} />
                  </button>
                )}
                {open && <div className="app-nav__group-items" id={panelId}>{run.items.map((item) => navLink(item, 20, true))}</div>}
              </div>
            );
          })}
          {!navigation.some((i) => i.to === "/role-previews") && user?.platformRole === "PRODUCT_OWNER" && (
            <NavLink to="/role-previews" end title="Role dashboard previews" className={({ isActive }) => "app-nav__link" + (isActive ? " is-active" : "")}>
              <Icon name="eye" size={20}/><span>Role previews</span>
            </NavLink>
          )}
        </nav>
        {/* Mouse affordance only: keyboard and screen-reader users already reach every link by
            tabbing, which scrolls the list itself, so these buttons stay out of the tab order. */}
      </div>
      <div className="app-sidebar__bottom">
        {sidebarCollapsed ? (
          /* Collapsed rail: avatar → profile, sign-out icon below. No dropdown needed —
             the sidebar overflow:hidden clips any popup escaping the 72px rail.          */
          <div className="app-user-card app-user-card--rail">
            <NavLink to="/profile" className="app-user" title="View profile">{avatar}</NavLink>
            <button type="button" className="app-signout-icon" onClick={() => void signOut()} title="Sign out" aria-label="Sign out">
              <Icon name="return" size={16}/>
            </button>
          </div>
        ) : (
          <div className="app-user-card" ref={userMenuRef}>
            <NavLink to="/profile" className="app-user" title="View profile" onClick={() => setUserMenuOpen(false)}>
              {avatar}
              <span className="app-user__details" title={`${name} · ${role}`}><strong title={name}>{name}</strong><small title={role}>{role}</small></span>
            </NavLink>
            <button type="button" className="app-user-card__more" onClick={() => setUserMenuOpen((v) => !v)} aria-label="Account options" aria-expanded={userMenuOpen}>
              <Icon name="more" size={16}/>
            </button>
            {userMenuOpen && (
              <div className="app-user-card__dropdown" role="menu">
                <NavLink to="/profile" className="app-user-card__item" role="menuitem" onClick={() => setUserMenuOpen(false)}>
                  <Icon name="user" size={14}/><span>View profile</span>
                </NavLink>
                <button type="button" className="app-user-card__item app-user-card__item--danger" role="menuitem" onClick={() => { setUserMenuOpen(false); void signOut(); }}>
                  <Icon name="return" size={14}/><span>Sign out</span>
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </aside>

    {/* D10's .bottom-nav: curated important items + a "More" button. Only rendered/visible on
        mobile (CSS hides it above the 640px breakpoint; .app-sidebar is hidden below it). */}
    <nav
      className={`app-mobile-nav${mobileNavHidden && !moreOpen ? " app-mobile-nav--hidden" : ""}`}
      aria-label="Mobile navigation"
    >
      {importantNav.map((item) => navLink(item, 22))}
      <button
        ref={moreTriggerRef}
        type="button"
        className={`app-nav__link${isMoreActive ? " is-active" : ""}`}
        aria-haspopup="dialog"
        aria-expanded={moreOpen}
        onClick={() => setMoreOpen(true)}
      >
        <Icon name="more" size={22}/>
        <span>More</span>
      </button>
    </nav>
    {moreOpen && <div className="app-modal-backdrop" role="presentation" onMouseDown={(e) => { if (e.target === e.currentTarget) closeMoreDrawer(); }}>
      <section ref={drawerRef} tabIndex={-1} className="app-more-drawer" role="dialog" aria-modal="true" aria-label="Menu">
        <header><h2>Menu</h2><button type="button" className="app-icon-button" onClick={closeMoreDrawer} aria-label="Close menu"><Icon name="x" size={16}/></button></header>
        {/* Mobile has no sidebar, so the signed-in identity + profile link live here too. */}
        <NavLink to="/profile" className="app-user app-user--drawer" onClick={() => setMoreOpen(false)}>
          {avatar}
          <span className="app-user__details" title={`${name} · ${role}`}><strong>{name}</strong><small>{role}</small></span>
          <span className="app-user__cta">View profile</span>
        </NavLink>
        {/* On mobile the top-bar role switcher is hidden (no room beside the breadcrumb), so it
            lives here instead - the one place every mobile user already goes for account actions. */}
        <div className="app-more-drawer__role"><RoleSwitcher layout="stacked" /></div>
        {schoolIdentity ?? <p className="app-sidebar__label">{scopeLabel}</p>}
        <div className="app-nav">
          {pinnedItems.length > 0 && (
            <div className="app-nav__group app-nav__group--pinned">
              <p className="app-nav__group-label">Pinned</p>
              <div className="app-nav__group-items">{pinnedItems.map((item) => navLink(item, 20, true))}</div>
            </div>
          )}
          {groupNavigation(moreNav).map((run, runIndex) => {
            if (!run.group) {
              return (
                <div className="app-nav__group" key="top">
                  <div className="app-nav__group-items">{run.items.map((item) => navLink(item, 20, true))}</div>
                </div>
              );
            }
            // Same folding groups as the desktop sidebar, sharing its remembered open/closed state.
            const holdsCurrentPage = run.items.some((item) => isPathActive(item.to));
            const open = holdsCurrentPage || !closedGroups.has(run.group);
            const panelId = `more-nav-group-${runIndex}`;
            return (
              <div className="app-nav__group" key={run.group}>
                <button
                  type="button"
                  className={"app-nav__group-toggle" + (holdsCurrentPage ? " has-current" : "")}
                  aria-expanded={open}
                  aria-controls={panelId}
                  onClick={() => toggleGroup(run.group)}
                >
                  <span>{run.group}</span>
                  <Icon name="chevron-down" size={14} />
                </button>
                {open && <div className="app-nav__group-items" id={panelId}>{run.items.map((item) => navLink(item, 20, true))}</div>}
              </div>
            );
          })}
        </div>
        <hr/>
        <Button variant="secondary" className="app-more-drawer__signout" onClick={signOut}>Sign out</Button>
      </section>
    </div>}

    <div className={`app-main${sidebarCollapsed ? " app-main--collapsed" : ""}`}>
      {/* Breadcrumb context only - pages must not also render their own breadcrumb here. */}
      <div className={`app-topbar${showSchoolIdentity ? " app-topbar--has-school" : ""}`}>
        {/* Phone only (CSS): the school replaces the breadcrumb, which does not fit there. */}
        {showSchoolIdentity && (
          <div className="app-topbar__school">
            <SchoolIdentity name={tenantName} logoUrl={tenantLogoUrl} loading={tenantBrandingLoading} roleLabel={schoolRoleLabel} variant="compact" />
          </div>
        )}
        <div className="app-topbar__context"><span title={tenantName ?? undefined}>{(showSchoolIdentity && tenantName) || "EDU 360"}</span><span aria-hidden="true">/</span><strong title={contextLabel}>{contextLabel}</strong>{currentPageLabel && <><span aria-hidden="true">/</span><strong title={currentPageLabel}>{currentPageLabel}</strong></>}</div>
        <NavSearch pages={navigation} features={isPlatformConsole || isSupportSession ? [] : TENANT_FEATURES.filter((feature) => !feature.anyOf || canTenantAny([...feature.anyOf]))} />
        <div className="app-topbar__tools">
          {isPlatformConsole ? <PlatformNotificationBell /> : <NotificationBell />}
          <div className="app-topbar__role"><RoleSwitcher /></div>
          <ThemeToggle variant="inline" />
          {/* Mobile only (CSS): who is signed in, always visible, one tap to the profile. */}
          <NavLink to="/profile" className="app-topbar__avatar" aria-label={`${name} - view profile`} title="View profile">{avatar}</NavLink>
        </div>
      </div>
      <main className="app-content" id="main-content" tabIndex={-1}>
        {isSupportSession && <SupportSessionBanner />}
        {!user?.platformRole && <TrialExpiredBanner />}
        {isPlatformConsole && platformPermissionsFailed && (
          <Notice tone="danger" className="app-permissions-error">
            <strong>Your access could not be loaded.</strong>{" "}
            Pages are hidden until it loads. This is a connection or server problem, not a change to your role.{" "}
            <Button
              variant="secondary"
              size="sm"
              busy={retryingPermissions}
              disabled={retryingPermissions || !userId}
              onClick={async () => {
                if (!userId) return;
                setRetryingPermissions(true);
                try { await loadPlatformPermissions(dispatch, userId); } finally { setRetryingPermissions(false); }
              }}
            >
              Retry
            </Button>
          </Notice>
        )}
        <Outlet />
      </main>    </div>
  </div>;
}
