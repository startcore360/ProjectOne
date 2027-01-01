import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { useParams, useSearchParams } from "react-router-dom";
import {
  Breadcrumb,
  Button,
  ErrorState,
  PageHeader,
  Panel,
  SkeletonCard,
  SkeletonText,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { PersonRolesCard } from "../../../components/common/PersonRolesCard";
import { SignInAccountCard } from "../../../components/common/SignInAccountCard";
import { getApiErrorMessage, type ApiError } from "../../../services/apiHelper";
import {
  userManagementService,
  type ActingScope,
  type ScopeType,
  type UserSummary,
} from "../api/userManagementService";
import { ScopeFields } from "../components/common/ScopeFields";
import { defaultScopeFrom } from "../defaultScope";
import { StudentOnboardingSection } from "../components/details/StudentOnboardingSection";
import { UserProfilePanel } from "../components/details/UserProfilePanel";
import { UserSecurityPanel } from "../components/details/UserSecurityPanel";

type LoadState = "idle" | "loading" | "loaded" | "denied" | "error";

function isForbidden(error: unknown): boolean {
  return !!(
    error &&
    typeof error === "object" &&
    "isAxiosError" in error &&
    (error as ApiError).response?.status === 403
  );
}

export function UserDetailPage() {
  const { userId } = useParams<{ userId: string }>();
  const [searchParams] = useSearchParams();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  // Nobody resets their own two-step login (the server refuses it too).
  const currentUserId = useAppSelector((state) => state.auth.user?.id);

  const initialScopeType = searchParams.get("scopeType") as ScopeType | null;
  // With nothing in the address, start from the person's own role.
  const ownPermissions = useAppSelector((state) => state.tenantPermissions?.current ?? null);
  const [scope, setScope] = useState<ActingScope>(() =>
    initialScopeType
      ? {
          scopeType: initialScopeType,
          institutionId: searchParams.get("institutionId") ?? "",
          departmentId: searchParams.get("departmentId") ?? "",
        }
      : defaultScopeFrom(ownPermissions),
  );
  const [needsScope, setNeedsScope] = useState(!initialScopeType);
  const [state, setState] = useState<LoadState>(initialScopeType ? "loading" : "idle");
  const [credentialsKey, setCredentialsKey] = useState(0);
  const [user, setUser] = useState<UserSummary | null>(null);
  const [errorMessage, setErrorMessage] = useState("");

  // Lets a slow answer for an earlier user be ignored after the route changes.
  const latestUserIdRef = useRef<string | undefined>(userId);
  useEffect(() => {
    latestUserIdRef.current = userId;
  }, [userId]);

  const load = useCallback(async (scopeToUse: ActingScope, targetUserId = userId) => {
    if (!tenantId || !targetUserId) return;
    setState("loading");
    setErrorMessage("");
    try {
      const { data } = await userManagementService.getUser(tenantId, targetUserId, scopeToUse);
      if (latestUserIdRef.current !== targetUserId) return;
      setUser(data);
      setState("loaded");
    } catch (error) {
      if (latestUserIdRef.current !== targetUserId) return;
      setUser(null);
      setState(isForbidden(error) ? "denied" : "error");
      setErrorMessage(getApiErrorMessage(error));
    }
  }, [tenantId, userId]);

  // Loads when the person arrives with a scope in the address, or after they choose one.
  // The scope itself is deliberately not a trigger: editing the pickers must not reload.
  const scopeRef = useRef(scope);
  useEffect(() => {
    scopeRef.current = scope;
  }, [scope]);
  useEffect(() => {
    if ((initialScopeType || !needsScope) && userId) {
      void load(scopeRef.current, userId);
    }
  }, [userId, initialScopeType, needsScope, load]);

  if (!tenantId || !userId) {
    return (
      <div className="app-page">
        <PageHeader title="User detail" description="View and update a user's account and profile details." />
        <ErrorState
          title="Not available"
          message="This screen is for tenant accounts with a valid user ID."
        />
      </div>
    );
  }

  const submitScope = (event: FormEvent) => {
    event.preventDefault();
    setNeedsScope(false);
    void load(scope);
  };

  return (
    <div className="app-page">
      <Breadcrumb items={[{ label: "Users", to: "/admin/users" }, { label: user?.displayName ?? "User detail" }]} />
      <PageHeader
        title="User detail"
        description="View, edit and manage one user's account. Some changes depend on your role and the institution you manage."
      />

      {needsScope && (
        <Panel
          title="Where is this user?"
          description="Choose the part of the organisation your role covers, then show the user."
        >
          <form className="app-form app-stack--sm" onSubmit={submitScope}>
            <ScopeFields tenantId={tenantId} scope={scope} onChange={setScope} idPrefix="detail" />
            <div>
              <Button type="submit">Show user</Button>
            </div>
          </form>
        </Panel>
      )}

      {!needsScope && state === "loading" && (
        <div role="status" aria-busy="true" aria-label="Loading user">
          <SkeletonCard><SkeletonText height="1.25rem" width="50%" /><SkeletonText lines={5} /></SkeletonCard>
        </div>
      )}
      {!needsScope && state === "denied" && (
        <ErrorState
          title="Permission denied"
          message={errorMessage || "You do not have permission to view this user in this scope."}
        />
      )}
      {!needsScope && state === "error" && (
        <ErrorState
          title="Could not load user"
          message={errorMessage}
          action={
            <Button variant="secondary" onClick={() => void load(scope)}>
              Try again
            </Button>
          }
        />
      )}

      {!needsScope && state === "loaded" && user && (
        <>
          <UserProfilePanel key={user.userAccountId} tenantId={tenantId} userId={userId} scope={scope} user={user} onSaved={setUser} />
          <UserSecurityPanel
            tenantId={tenantId}
            userId={userId}
            user={user}
            currentUserId={currentUserId}
            initialInstitutionId={scope.institutionId ?? ""}
            onDeactivated={() => setUser((prev) => (prev ? { ...prev, status: "DEACTIVATED" } : prev))}
            onPasswordReset={() => setCredentialsKey((n) => n + 1)}
          />

          {user.userType === "STUDENT" && (
            <StudentOnboardingSection tenantId={tenantId} userAccountId={userId} />
          )}
          <PersonRolesCard userAccountId={userId} />
          <SignInAccountCard key={credentialsKey} userAccountId={userId} noAccountText="This user has no sign-in account yet." buttons={false} />
        </>
      )}
    </div>
  );
}

export default UserDetailPage;
