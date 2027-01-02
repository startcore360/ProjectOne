# EDU 360 engineering rules

The rules that were still useful from three files removed on 29 December 2026:
`CI_CD_ENGINEERING_STANDARD.md`, `MESSAGES_TOAST_VS_BANNER.md` and `KEYCLOAK_MIGRATION_PLAN.md`.
The full old files are in git history. Open work is in `PROJECT_TRACKER.md`, decisions are in
`docs/GOVERNANCE_DECISION_LOG.md`.

## 1. Checks and security

`.github/workflows/ci.yml` is the source of truth for what runs.

- Run the full test suite. Do not replace it with tests for changed files only.
- The security checks are npm audit (high), OWASP Dependency-Check (CVSS 7), Gitleaks, dependency
  review on pull requests, and CodeQL.
- Do not suppress a vulnerability without recording the affected dependency, the reason, the owner
  and an expiry or review date.
- These checks do not replace GitHub's own secret scanning and push protection settings.
- A successful CI run is not permission to release to production.

## 2. Database changes

- Validate only against throwaway databases, never production.
- Test a fresh installation and the supported upgrade paths.
- Keep every schema change, and its undo or fix-forward steps, in version control.
- Run production migrations as a separate, controlled release step, never on application startup.
- Never load demo or reference data into production without saying so.
- Take a backup, and prove it can be restored, before a high-risk production schema change.
- `sql/` is the only schema authority. Reconcile it before choosing Flyway or Liquibase.

## 3. Branch protection (GitHub settings)

An administrator must set these in GitHub. The workflow file cannot enforce them.

- Require pull requests. No direct pushes for normal contributors.
- Require at least one approving review. Dismiss old approvals when new commits are pushed.
- Require all conversations to be resolved.
- Require the frontend, backend, security, dependency-review, CodeQL and database checks once each
  one is stable.
- Require branches to be up to date before merge, if the merge strategy supports it.
- Block force pushes and branch deletion.
- Limit bypass rights to named administrators.

## 4. Releases

- Link every build output to its source commit.
- Build once and promote the same output through the environments. Do not rebuild for production.
- Add an SBOM and build provenance before formal production releases.
- Use fixed image digests if containers are published.
- Keep deployment credentials out of source control. Prefer short-lived identities.
- Use protected GitHub Environments with required reviewers for production.

Deployment is not enabled. Once hosting is chosen, build it in this order: staging from a successful
CI output, smoke and health checks, production with explicit approval, one deployment at a time, a
rollback or fix-forward guide, then monitoring, alerts, log retention and restore exercises.

## 5. Sign-in (Keycloak)

- This application never stores or checks a password. Keycloak does. The sign-in screen posts to the
  backend, which asks Keycloak.
- Match a user to Keycloak only by Keycloak's own user ID (the `sub` claim), never by email or
  username. An email can change.
- Never run a second, local password sign-in next to Keycloak.
- The accepted design is one realm per tenant plus the identity link (OD-10 and OD-80 in the
  decision log).

## 6. Which message goes where

One home per message. Never both a toast and a banner for the same thing.

| Kind | Shows as | How |
|---|---|---|
| You did something and it worked | Green toast, top, 4 s | `<Notice tone="success">` or `toast.success(...)` |
| You did something and it failed | Red toast, top, 8 s, close button | `<Notice tone="danger">` or `toast.error(...)` |
| One field is wrong | Red text under the field | field `error` prop; never a toast |
| The page could not load | Static red box with Try again | `<Notice tone="danger" inline>` or `ErrorState` |
| State you must act on | Static yellow banner, stays | `<Notice tone="warning">` |
| Help text | Static blue or grey note | `<Notice tone="info">` |

Rules in code (`app/src/design-system/components/Notice.tsx`, `toastRegistry.ts`):

- Success and danger notices go to the one shared toast stack in `ToastHost`.
- The same text is shown once. At most 3 toasts are on screen.
- Warning and info stay in the page. Add `inline` to keep a danger or success notice in the page.
