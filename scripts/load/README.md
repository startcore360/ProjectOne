# C12 Load Scenarios

These scripts are **written, not run**. They use the k6 runner supplied by the performance team; k6 is not added as an application dependency. Run only in an isolated performance environment or approved staging environment with synthetic data.

## Common safety rules

- Set `C12_TARGET_ENV=load` or `staging`; the scripts refuse other values.
- Never point these scripts at production.
- Use a synthetic tenant with no real student/staff records.
- Use short-lived test credentials stored in the runner's secret environment. Never commit or print tokens.
- Confirm the tenant owner has approved the test window and that database/storage backups are current.
- Capture k6 summary output and server-side request/job metrics without personal data.

## 1. 5,000-row student import

Script: `c12_student_import.js`

Required environment:
- `BASE_URL`, `C12_TARGET_ENV`, `TENANT_ID`, `INSTITUTION_ID`, `AUTH_TOKEN`
- `INSTITUTION_TYPE=SCHOOL` or `COLLEGE`
- School fixture: `CLASS_NAME`, `SECTION_NAME`, `ACADEMIC_YEAR`
- College fixture: `PROGRAM_NAME`, `PROGRAM_YEAR`, `SEMESTER`, `SECTION_NAME`, `ACADEMIC_YEAR`

The script creates 5,000 synthetic student-family CSV rows, requests validation, and starts the import in `CLEAN_ONLY` mode. The selected institution must already have the matching class/program, section, and academic-year fixtures. The file scanner must return CLEAN; a PENDING or INFECTED result correctly stops the import before storage/processing. The script checks the final job status, 5,000 valid rows and zero row errors.

Pass thresholds:
- End-to-end validation and import execution p95 under 300 seconds (5 minutes).
- Exactly 5,000 valid rows and zero row errors; no silent row loss.
- HTTP failure rate below 1%, no 5xx responses, and no cross-tenant writes or tenant marker leakage.
- No unbounded memory growth.

## 2. Timetable solver: 40 sections × 40 teachers

Script: `c12_timetable_generation.js`

Required environment:
- `BASE_URL`, `C12_TARGET_ENV`, `TENANT_ID`, `INSTITUTION_ID`, `ACADEMIC_SESSION_ID`, `AUTH_TOKEN`
- Optional: `VALID_FROM`, `VALID_TO`, `SOLVER_SEED`

Prepare 40 eligible sections and 40 active teachers in the selected synthetic institution/session, with representative subject allocations, availability, room constraints and requirements. The script requests one full timetable generation run.

Pass thresholds:
- Solver returns a run identifier, placed-period count, unplaced-period count and explicit constraint report within 600 seconds (10 minutes).
- HTTP failure rate below 1%; no 5xx/timeouts.
- No invalid teacher/section assignments, duplicate slot conflicts, solver crash, or writes outside the selected tenant/institution.

## 3. Dashboard reads: 500 concurrent

Script: `c12_dashboard_reads.js`

Required environment:
- `BASE_URL`, `C12_TARGET_ENV`, `TENANT_ID`
- `AUTH_TOKENS_JSON`: JSON array of at least 500 short-lived bearer tokens for distinct synthetic users in the same test tenant. Do not put the token array in source control.

The script runs 500 concurrent dashboard reads for 2 minutes.

Pass thresholds:
- p95 response time under 2 seconds.
- p99 response time under 5 seconds.
- HTTP error rate below 1%.
- Zero tenant data leakage.

## Evidence to retain

Record the test environment, synthetic fixture version, release, start/end time, k6 summary, server-side latency/error metrics, import row counts, timetable solver outcome, and any failed threshold. Do not retain request bodies, names, contact details, bank values, or bearer tokens.
