# C12 Load Test Scenarios

**Scripts are written, not run.** Run only in an approved staging/performance environment with synthetic data. Never run these scenarios against production.

The scripts use the external k6 CLI; k6 is not added as an application dependency. Supply bearer tokens through the test runner's secret store, never in a committed file or shell history.

## 1. Student import: 5,000 rows

Script: `scripts/load/student_import_5000.js`

Preconditions:
- Use a synthetic tenant and institution with the School student-family import enabled.
- The import scanner must return CLEAN; if it is PENDING/INFECTED, the API correctly refuses to store or process the CSV.
- The synthetic class/section and academic year must exist. The script generates 5,000 synthetic student/guardian rows using `example.test` addresses.
- Supply `IMPORT_BASE_URL`, `INSTITUTION_ID`, `IMPORT_KIND` (defaults to `STUDENT_FAMILIES_SCHOOL`) and `EDU360_BEARER_TOKEN`.

Pass thresholds:
- Validation and execution complete with 5,000 valid rows and zero row errors.
- End-to-end request duration p95 below 120 seconds.
- HTTP failure rate below 1%; no 5xx responses.
- Import status is COMPLETED; a merely accepted job is not a pass.

## 2. Timetable solver: 40 sections x 40 teachers

Script: `scripts/load/timetable_solver_40x40.js`

Preconditions:
- Prepare a synthetic institution with 40 sections and 40 teachers, complete subject allocations, teacher availability, room constraints, academic session and timetable requirements.
- Ensure the fixture represents 40 sections x 40 teachers; the script triggers a full-scope run and does not create or alter fixture data.
- Supply `TIMETABLE_GENERATE_URL`, `TIMETABLE_PAYLOAD_JSON`, `INSTITUTION_ID` and `EDU360_BEARER_TOKEN`. The JSON payload must use `scopeType=ALL`.

Pass thresholds:
- Draft generation returns a run identifier, placed-period count and explicit unplaced-period count.
- Solver execution p95 below 120 seconds and HTTP failure rate below 1%.
- No 5xx/timeouts; all unplaced periods must have an explicit reason in the returned report. A draft with unplaced periods is not silently treated as a complete timetable.

## 3. Dashboard reads: 500 concurrent users

Script: `scripts/load/dashboard_reads_500_vus.js`

Preconditions:
- Use a synthetic tenant with realistic dashboard aggregates and read-only test accounts/credentials.
- Supply `DASHBOARD_URL` and `EDU360_BEARER_TOKEN`.

Pass thresholds:
- 500 constant virtual users for 2 minutes.
- Dashboard p95 below 2 seconds and p99 below 5 seconds.
- HTTP failure rate below 1%; no 5xx responses or tenant-isolation failures.

## Evidence to record

- Build/release identifier, environment, fixture counts and run timestamps.
- k6 summary, p50/p95/p99, request rate, HTTP error rate and server-side CPU/memory/DB pool/queue observations.
- Import job completion counts and timetable placed/unplaced summary.
- Any bottleneck, owner, remediation and retest date.

## OPEN

- Performance environment size, database/storage topology, network limits, representative synthetic fixtures and on-call load-test owner require approval.
- Dashboard URL and any role-specific endpoint query parameters are environment-specific inputs.
- These thresholds are proposed C12 acceptance thresholds; Product Owner/Operations must approve them before sign-off.
