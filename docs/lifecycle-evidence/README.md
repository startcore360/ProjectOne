# C11 lifecycle evidence

The School and College API lifecycle tests write one Markdown results file per run here. The file name contains a UTC run ID; every recorded row contains the step number, name, institution type, PASS/FAIL/BLOCKED, HTTP status where a request was sent, safe response fields, and the failure explanation with next action and owner contact.

## Run against the local stack

1. Start the local development stack using the repository's documented dev-up.ps1 workflow.
2. Set EDU360_C11_PLATFORM_OWNER_USERNAME and EDU360_C11_PLATFORM_OWNER_PASSWORD to a local platform Product Owner account. The account must be allowed to create tenants, manage invoices, approve invoices and activate tenants.
3. Optionally set EDU360_C11_API_BASE_URL (default http://127.0.0.1:8080), EDU360_C11_KEYCLOAK_BASE_URL (default http://127.0.0.1:8081) and EDU360_C11_PLATFORM_REALM (default edu360-platform).
4. From the api/ directory, run one class at a time:
   - ./mvnw -Dtest=SchoolLifecycleIT test
   - ./mvnw -Dtest=CollegeLifecycleIT test

These commands are instructions for the product owner/reviewer. The C11 implementation agent did not run them.

## Tenant safety and cleanup

Each run generates a new tenant name, unique subdomain/host and first-admin email. It does not query for, select, suspend, renew or otherwise mutate an existing tenant. The tenant is intentionally retained so a reviewer can inspect the evidence and continue the manual checklist. After retaining the evidence, remove the throwaway tenant, its Keycloak realm and related test artifacts using the approved platform-owner cleanup process.

The tests do not write to the database directly, create fixture rows, or use existing tenants/users as substitutes. The only authentication path is a real Keycloak password-grant request. Bearer tokens and temporary/replacement passwords are never written to evidence.

## Result interpretation

- **PASS** means the specific HTTP action and response assertion completed.
- **FAIL** means an endpoint responded unsuccessfully or the request/response contract failed.
- **BLOCKED** means a prerequisite did not pass, the route returned 404, or a dependent chunk's real fixture sequence is not yet wired. BLOCKED is not a passing test.
- A BLOCKED result must name the responsible chunk and explain what must be implemented or supplied next. The test runner continues recording later independent steps.

The current runner contains HTTP handlers for all 24 numbered steps in both School and College journeys. Step 2 records the pre-first-Admin activation result as a separate product finding; the approved sequence then changes the first Admin password, creates the first staff member and sets the Principal leave approver before retrying platform activation. Step 5 creates the academic session through POST /api/tenants/{tenantId}/academic-sessions before creating School Class/Section or College Program/Semester structure. Steps 6–24 exercise the real tenant and platform endpoints, including staff/student/guardian identities, separate fee and payroll approvers, salary isolation, suspension, quota, export, portals, promotion, certificate and library fine flows. Some steps may report BLOCKED when the branch has no required HTTP capability or local environment prerequisite: Step 13 Razorpay webhook configuration; Step 16 scheduled renewal period cannot be advanced/read through an HTTP renewal endpoint; Step 17 requires a plan with maxStudents <= 5; Step 20 requires a first result-publication workflow; Step 21 requires initial guardian-link activation; Step 24 requires a deterministic overdue clock. See docs/OPEN_ITEMS_AND_DECISIONS.md (section 8, item 3, and section 9) for exact OPEN details.
