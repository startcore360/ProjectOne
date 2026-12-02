# EDU 360 Operations Runbook

**Status: operational procedures written, not verified.** This document is a starting runbook. It does not establish that production hosting, backups, restore, monitoring, alerts, or security controls are configured or working. Replace every bracketed owner/value before go-live.

## 1. Who to contact

Keep this contact list current and available outside the application.

| Responsibility | Primary contact | Backup contact | When to call |
|---|---|---|---|
| Incident commander / on-call | [OPEN: name and rota] | [OPEN] | Any production incident |
| Platform/API | [OPEN] | [OPEN] | API errors, tenant routing, authentication |
| Database and recovery | [OPEN: named backup owner] | [OPEN] | Database, backup, restore, data integrity |
| Identity / Keycloak | [OPEN] | [OPEN] | Login, realm, token, identity-event failures |
| File storage / malware scanner | [OPEN] | [OPEN] | Uploads, downloads, scanner unavailable |
| Privacy / DPO | [OPEN] | [OPEN] | Data-subject request, consent, legal hold, suspected disclosure |
| Security | [OPEN] | [OPEN] | Secret exposure, suspicious access, security incident |
| Product escalation | [OPEN] | [OPEN] | Tenant lifecycle, service-impact decisions |

Do not put passwords, tokens, bank details, student information, or staff personal information in an incident ticket or chat. Use the approved secret manager and restricted incident channel.

## 2. Start service

1. Confirm the release and deployment change have approval.
2. Confirm database, Keycloak, file storage, queue/dispatch provider, and malware scanner are reachable.
3. Confirm required production secrets are present in the deployment secret store. Do not paste secret values into a terminal transcript.
4. Start the API, frontend, worker/scheduler, and reverse proxy using the deployment platform's approved release procedure. The exact orchestrator and service names are **OPEN: hosting decision**.
5. Check the public liveness response. It should disclose only that the process is up.
6. Check the authenticated platform readiness view for database, Keycloak, and storage status. Do not expose dependency details publicly.
7. Check logs and metrics for startup errors, failed migrations, queue backlog, and tenant routing failures.
8. Perform a tenant-scoped smoke check using a designated non-production tenant. Do not use real student/staff records for smoke testing.

If any required dependency is unavailable, stop rollout and contact the relevant owner. Do not mark the release healthy based only on a process-up response.

## 3. Stop service

1. Announce the maintenance/incident window to the incident commander.
2. Stop accepting new writes at the ingress or deployment layer.
3. Allow in-flight HTTP requests and dispatch jobs to finish within the approved drain window.
4. Pause scheduled jobs and workers using the deployment platform.
5. Stop API and frontend instances.
6. Keep database and storage volumes intact. Never delete a tenant database or storage bucket as a stop procedure.
7. Record the reason, time, release, and operator in the incident record.

Exact drain time, orchestration commands, and service identifiers are **OPEN: hosting decision**.

## 4. Deploy a release

1. Confirm the change has a reviewed commit and a rollback target.
2. Confirm migration order and rollback ownership. Take a verified pre-deploy backup before any destructive or data-shape migration.
3. Confirm all required secrets and external service endpoints are provisioned.
4. Deploy to staging first and run the release acceptance, tenant-isolation, authentication, and migration checks there.
5. Use a rolling or blue/green deployment only after the hosting owner documents the selected strategy.
6. Apply database migrations using the approved migration runner. Never run a production migration by hand without an approved change record and a named database owner.
7. Check liveness, protected readiness, error rate, request latency, job outcomes, and dispatch queue depth.
8. Verify one school tenant and one college tenant using non-personal test records.
9. If any critical check fails, follow Roll back. Do not continue the rollout to more instances.

## 5. Roll back a release

1. The incident commander decides whether rollback is safer than forward-fix.
2. Stop rollout and pause scheduled jobs that could write using the new schema.
3. Revert application artifacts to the last approved release.
4. Do not automatically reverse database migrations. First determine whether the new application wrote data that the old version cannot read.
5. If a database rollback is required, use the migration's reviewed rollback file and the database owner's approval. A rollback that refuses because it would lose encrypted or audited data must not be bypassed.
6. Verify login, tenant host binding, tenant isolation, and critical read/write flows.
7. Record the release, migration state, decision, impact, and follow-up owner.

## 6. PostgreSQL backup

**Target objective from the V4.0 specification: RPO 15 minutes and RTO 4 hours. These are targets, not verified capabilities.**

- Take a full logical backup at least daily, using the supplied `scripts/backup/postgres_backup.sh` only after the database owner configures its environment.
- Configure PostgreSQL continuous WAL archiving / point-in-time recovery (PITR) separately in the selected hosting platform. A daily `pg_dump` alone does not provide a 15-minute RPO.
- Encrypt backups at rest and in transit. Keep a protected off-site or immutable copy. Restrict restore access to the named database owner and approved incident commander.
- Record backup start/end, database identifier, backup file checksum, size, retention expiry, and outcome. Never include credentials or row contents in logs.
- Confirm backups cover tenant data and platform metadata, and that the retention policy is approved per tenant.
- Backup destination, encryption/KMS, retention periods, WAL archive owner, and alert recipient are **OPEN**.

## 7. File-storage backup

1. Identify the production file-storage root or object-storage bucket. Do not guess it from a development path.
2. Use `scripts/backup/file_storage_backup.sh` for a mounted filesystem only. For object storage, the storage owner must provide the approved provider-native versioning/replication procedure.
3. Preserve object keys, metadata, checksums, access controls, and tenant ownership metadata.
4. Encrypt the backup and restrict access. Keep an off-site/immutable copy.
5. Record counts, bytes, checksums, and failures without logging file names that may contain personal information.
6. Confirm the file backup aligns with the database backup point so database references and objects can be restored consistently.

## 7A. Malware scanner configuration and recovery

The API already defines the `FileScanner` port and a ClamAV `clamd INSTREAM` adapter. Configure the approved production scanner through the deployment environment:

- `FILES_SCANNER_CLAMAV_ENABLED=true`
- `FILES_SCANNER_CLAMAV_HOST=[approved private scanner hostname]`
- `FILES_SCANNER_CLAMAV_PORT=3310` (or the port selected by the scanner owner)
- `FILES_SCANNER_CLAMAV_CONNECT_TIMEOUT_MS=2000`
- `FILES_SCANNER_CLAMAV_READ_TIMEOUT_MS=10000`
- `FILES_SCANNER_PENDING_RESCAN_DELAY_MS=30000`
- Keep `files.allow-pending-download=false` in production.

When the scanner is disabled or unavailable, the upload is stored with scan state PENDING. The API and C18 attachment guards must keep it hidden; the scheduled pending-file scan job retries until the scanner returns CLEAN. An infected result moves the file to quarantine. The community composer/gallery uploader tells the user that files are waiting for the virus check, explains that they remain hidden, and tells them to retry/contact the institution Admin.

If pending files accumulate:
1. Check scanner health, daemon logs, signature-update status, private network route, and the configured host/port.
2. Do not enable pending downloads or manually mark files CLEAN.
3. Restore scanner availability and confirm the retry job is processing pending files.
4. Confirm a known-safe synthetic file reaches CLEAN and a scanner test sample is quarantined in the isolated test environment.
5. Contact the Security and File Storage owners if scanning remains unavailable.

**OPEN: scanner decision.** Security/Infrastructure must confirm whether the production service will be self-hosted ClamAV or an approved managed scanner, who patches/signature-updates it, capacity/size limits, network isolation, health monitoring, and the on-call owner. The adapter/configuration is written, not verified.

## 8. Restore procedure and drill

Use `docs/RESTORE_DRILL_CHECKLIST.md` for the evidence and sign-off checklist. The supplied scripts are written, not run. **Never restore over production during a drill.** Use a throwaway database and isolated storage prefix/account.

1. Obtain incident commander and database-owner approval.
2. Select a backup and, if PITR is configured, a recovery timestamp. Record the intended recovery point.
3. Create an isolated throwaway database with a unique name and no production application traffic.
4. Restore using `scripts/backup/restore_postgres_drill.sh`. The script refuses to target the configured production database name.
5. Restore the matching file backup into a separate throwaway storage location.
6. Apply only the documented restore-time key/secret access needed to decrypt backups. Never print secret values.
7. Check database connectivity, schema version, row counts by tenant, referential integrity, audit append-only triggers, and a sample of tenant-scoped reads.
8. Check restored files by checksum and confirm database references resolve.
9. Record elapsed time, achieved recovery point, errors, and whether the RPO 15-minute / RTO 4-hour targets were met.
10. Destroy the throwaway database and storage copy only after the drill record is approved.

Restore drill checklist:
- [ ] Named operator and approver recorded
- [ ] Backup and recovery timestamp recorded
- [ ] Throwaway database and storage target confirmed
- [ ] No production database or bucket selected
- [ ] Database restore completed
- [ ] File restore completed
- [ ] Tenant isolation and row-count checks completed
- [ ] Audit history and legal holds retained
- [ ] Key access and secret rotation dependencies checked
- [ ] Actual RPO/RTO recorded
- [ ] Drill evidence reviewed and retained

This procedure is written, not run. The backup owner must schedule and evidence the first drill before production approval.

## 9. Rotate a secret

1. Identify the secret by its configuration key and owning service, not by copying its value into a ticket.
2. The secret owner creates a new version in the approved secrets manager.
3. Where the provider supports overlap, configure the service to accept the new credential before revoking the old one.
4. Deploy/reload the service using the new secret reference.
5. Verify the dependent integration using a non-sensitive health check.
6. Revoke the old credential only after the owner confirms the new credential is active.
7. Record secret identifier, version, rotation time, operator, and outcome. Do not record the secret value.
8. If the new credential fails, restore the previous secret version only with the secret owner's approval.

The production key-management service and key-encryption-key lifecycle are **OPEN: security decision**. Bank-account field-encryption keys must have key IDs, rotation overlap, backup/recovery, and access audit.

## 9A. Staff payout bank account encryption backfill and key rotation

SQL 98 adds ciphertext, key ID and last-four fields. The API writes new bank changes as AES-256-GCM ciphertext; full numbers are decrypted only in the existing audited staff-self and payroll-export read paths. The one-off `StaffBankAccountEncryptionBackfill` runner encrypts legacy plaintext rows and can re-encrypt old key IDs after rotation.

Before the first backfill:
1. Obtain Security, Payroll, Database and change-owner approval.
2. Take and verify a protected database backup; confirm restore keys are available.
3. Put the affected tenant(s) into an approved maintenance window. Stop payroll exports and prevent tenant writes while the backfill is running.
4. Provision `EDU360_BANK_ACCOUNT_ACTIVE_KEY_ID` and `EDU360_BANK_ACCOUNT_KEYS` through the approved secrets manager. Each decoded AES key must be 32 bytes. Keep all old key IDs in the ring during rotation.
5. Run the same release artifact with active profiles `prod,bank-encryption-migration` and `EDU360_BANK_ENCRYPTION_BACKFILL_APPROVED=true`. Do not enable this profile in the normal web deployment.
6. The runner is idempotent: it converts plaintext rows or re-encrypts rows whose key ID differs from the active key. It logs only tenant/row counts, never account numbers.
7. Confirm the runner completed with zero plaintext rows. Review the bank self-service audited read path, masked Admin view, payroll export audit and key-rotation tests before reopening traffic.
8. Keep prior key IDs available until all required backups and restore points encrypted under them have expired or been rewrapped. Retire an old key only after Security and the backup owner approve.

If the runner stops, do not resume payroll exports. It can be rerun after correcting the key or database issue because each completed row is marked encrypted. SQL 98 rollback deliberately refuses while any encrypted row exists; do not bypass that refusal. Restore from a verified backup or use a reviewed decrypt-and-rollback utility.

The production key-management service, key custody, rotation schedule, backup-key recovery and key retirement approval are **OPEN: Security decision**. The environment key ring is a supported integration input, not a substitute for the human KMS decision. This backfill is written, not run.

## 10. Onboard a tenant

1. A Platform Owner or authorized platform role creates the tenant through the existing tenant lifecycle workflow.
2. Confirm the tenant type and institution terminology: school tenants use school terminology; college/university tenants use college/university terminology.
3. Confirm the plan, limits, domain/subdomain, isolation mode, and tenant contact are approved.
4. Provision the tenant through the application workflow. Do not create tenant records directly in SQL.
5. Confirm the tenant is in the correct initial state and that its Keycloak realm/client provisioning completed.
6. Activate only after the required invoice/payment approval is recorded.
7. The first tenant Admin signs in and completes the forced password change.
8. Complete the setup guide, institution structure, staff/student imports, leave policy, salary structure, timetable, fee setup and second approval, first attendance, invoice/payment, and notice workflow.
9. Confirm the tenant's active SYSTEM actor exists before scheduled jobs are enabled.
10. Verify tenant routing and isolation with approved test accounts.

## 11. Suspend or renew a tenant

- Suspension and renewal must use the platform tenant lifecycle and billing workflows. Do not change tenant state directly in SQL.
- Before suspension, explain what will stop, when it takes effect, what data remains retained, and who the tenant should contact.
- Record the reason and approval. Do not delete tenant data as part of suspension.
- For renewal, confirm the invoice/payment outcome and required approval before reactivating service.
- Check plan limits, tenant routing, identity realm state, and scheduled job eligibility after renewal.
- Any exception to the approved lifecycle requires the named Product Owner and governance approver.

## 12. Handle a stuck job

1. Identify the job by its human-readable name and tenant context. Do not expose raw internal IDs in user-facing messages.
2. Check last successful run, duration, retry count, queue depth, and sanitized error category.
3. Check database connectivity, tenant state, required SYSTEM actor, external provider status, and whether a previous attempt already committed its idempotency key.
4. Do not manually replay a job until its idempotency behavior is understood.
5. If a scheduled job skips a tenant because its active SYSTEM user is missing, alert Platform Operations, stop repeated retries for that tenant, and provision/backfill the SYSTEM actor through the approved workflow.
6. For dispatch backlog, check provider availability, throttling, dead-letter/failed records, and recipient opt-outs. Do not resend blindly.
7. Record the action, result, and next update time. Contact the job owner and incident commander if the queue continues to grow.

Jobs requiring metrics and alerting include end-of-day attendance, leave accrual, grievance escalation, badge generation, event reminders, and message dispatch.

## 12A. Missing tenant SYSTEM actor alert

Every new tenant receives its deterministic, active, non-login SYSTEM user during provisioning step P01. The scheduled backfill checks existing ACTIVE/TRIAL tenants every 15 minutes. Attendance, grievance escalation, file-scan retry and other tenant jobs must call the shared provisioner before writing as SYSTEM.

**Alert: a scheduled job skips a tenant because its SYSTEM user is missing or inactive.**

- What happened: the job could not obtain the tenant's reserved SYSTEM actor, so it skipped that tenant rather than writing with a human account or creating an ad-hoc identity.
- Why: tenant provisioning may not have completed, the backfill may have failed, or the reserved identity record may have been changed.
- Next: check the tenant provisioning history and SYSTEM actor backfill summary; confirm the tenant is ACTIVE/TRIAL; rerun the idempotent backfill after the underlying issue is corrected.
- Contact: Platform Operations and the owning job team. Do not manually reactivate or repurpose a human account as SYSTEM.

The backfill logs aggregate checked/failed counts and do not log personal data. Its code is written, not verified.

## 13. Monitoring and alerts

Use structured logs with correlation IDs and stable event names. Do not log passwords, access/refresh tokens, bank account numbers, student/staff names, contact details, grievance narratives, student notes, file contents, or request bodies containing personal data.

Required metrics:
- Request rate and latency by route class (not by personal identifier)
- HTTP 4xx/5xx counts, especially 429 and 503
- Scheduled job runs, duration, skipped tenants, and failures for attendance, accrual, grievance escalation, badge jobs, and event reminders
- Dispatch queue depth, oldest queued age, retries, provider failures, and dead-letter count
- Import rows processed, rejected, and duration without row-level personal data
- Timetable solver run duration, outcome, and section/teacher counts
- File scan pending age, clean/infected outcomes, and scanner unavailable count
- Database connection pool saturation and dependency readiness

Alert runbook:
- **Request errors spike:** check release, API logs by correlation ID, dependency status, and ingress; call Platform/API on-call.
- **Database unavailable or pool saturated:** stop rollout and write-heavy jobs; call Database on-call.
- **Keycloak errors:** check issuer, realm availability, client credentials, and token validation; call Identity on-call.
- **Storage or malware scanner unavailable:** keep files hidden/PENDING and refuse download; call File Storage/Security on-call.
- **Dispatch queue grows:** check provider throttling, queue workers, retries, and recipient opt-outs; call Communications owner.
- **Attendance/accrual/grievance/badge job misses a run:** inspect tenant eligibility and active SYSTEM actor; call the job owner.
- **Backup missing or stale:** treat as a production incident; call the named backup owner and incident commander.
- **Privacy/security concern:** preserve evidence, restrict access, notify the DPO/security owner, and follow the incident response policy. Do not investigate by exporting more personal data.

The API emits privacy-safe route-template request events, scheduled-job summaries for attendance/accrual/grievance/badges, and per-tenant-hash dispatch queue depth. See the appendix "Monitoring and metrics contract" at the end of this runbook for event fields and metric derivation. These are structured logs, not a configured metrics exporter.

Thresholds, log/metrics backend, retention, paging destinations and on-call rotations are **OPEN: monitoring platform and on-call decision**.

## 14. Load-test scenarios (written, not run)

Run only in an isolated performance environment with synthetic records.

| Scenario | Workload | Proposed pass threshold |
|---|---|---|
| Student import | 5,000 synthetic student rows, including validation failures and duplicate detection | Complete within 5 minutes; no cross-tenant writes; all rows accounted for; no unbounded memory growth; p95 API acknowledgement under 2 seconds |
| Timetable generation | 40 sections × 40 teachers, with availability and subject constraints | Generate a valid draft or explicit constraint report within 10 minutes; no invalid teacher/section assignments; no solver crash |
| Dashboard reads | 500 concurrent authenticated dashboard reads distributed across at least 10 synthetic tenants | p95 under 2 seconds, p99 under 5 seconds, server error rate below 1%, zero tenant leakage |

These thresholds are proposed acceptance criteria, not measured results. Performance owner must confirm environment sizing, data shape, concurrency ramp, warm-up, and whether solver runtime is a product SLA.

## 15. Incident record

For every incident, record:
- What happened in plain English
- Which tenant(s) and services were affected (use tenant display names only in access-controlled incident records)
- Why it happened, or what is still being investigated
- What action was taken and whether it worked
- What the tenant/user should do next
- Who owns the next update and when it will be sent
- Who to contact for help

Do not put raw error codes, internal identifiers, credentials, or personal data in customer-facing messages. Every user-facing message must explain what happened, why, what to do next, and who to contact.

---

## Appendix: monitoring and metrics contract

_Moved here from `docs/C12_MONITORING_METRICS.md` on 2026-12-02._


**Status: structured telemetry is written; metrics ingestion/export and alert routing are not verified.** No Micrometer/Actuator dependency was present in the inspected API build, and C12 adds no dependency.

### Privacy-safe structured events

The API now emits the following log events. Log aggregation should parse the `event=` fields; never capture request bodies, response bodies, authorization headers, bearer tokens, email addresses, phone numbers, bank values, student/staff names, raw IP addresses, or raw tenant IDs.

| Event | Fields | Purpose |
|---|---|---|
| `http_request` / `http_error` | method, matched route template, status, duration_ms | Request rate, errors, latency |
| `scheduled_job_run` / attendance | job, tenants, created, finalized, unchanged, failed, duration_ms | End-of-day attendance job |
| `scheduled_job_run` / grievance_escalation | job, tenants, institutions, escalated, failed, duration_ms | Grievance escalation job |
| `scheduled_job_run` / staff_leave_accrual | job, tenants, policies, failed, duration_ms | Leave accrual job |
| `scheduled_job_run` / engagement_daily_badges | job, institutions, disabled, failed, skipped_system, duration_ms | Daily engagement and badge generation |
| `dispatch_queue_depth` | tenant_ref (one-way hash), queued, processing, oldest_queued_age_seconds | Dispatch queue depth and age |

The HTTP telemetry filter logs only the Spring route template. If no route template is resolved, it logs `unmatched`; it does not fall back to the raw URI or query string. The dispatch queue metric uses a one-way tenant reference, not the tenant ID.

### Metrics to derive

- `http_requests_total{method,route,status_class}`
- `http_request_duration_ms{method,route}`
- `http_errors_total{route,status_class}`
- `scheduled_job_runs_total{job,result}`
- `scheduled_job_duration_ms{job}` (directly from each scheduled-job event's `duration_ms` field)
- `dispatch_queue_depth{tenant_ref,status}`
- `dispatch_queue_oldest_age_seconds{tenant_ref}`

Job events cover attendance end-of-day, grievance escalation, leave accrual and engagement/badge materialization. Dispatch queue depth is sampled once per minute per ACTIVE/TRIAL tenant.

### Alert rules to configure

- HTTP 5xx rate above 1% for 5 minutes, or dashboard p95 above 2 seconds / p99 above 5 seconds.
- Any failed attendance, accrual, grievance escalation or badge job run; page the owning job team and Platform Operations.
- Dispatch queue oldest age above 5 minutes or queue depth rising across three consecutive samples; check provider health, dispatch worker logs and tenant outbox state.
- Any tenant job skip caused by missing/inactive SYSTEM actor; follow the SYSTEM actor runbook section.
- File scan PENDING count above the approved processing window or increasing while ClamAV is unavailable; follow the scanner runbook section.
- Database, Keycloak or storage readiness DOWN; page Platform Operations and the owning infrastructure team.

### OPEN

1. Choose and configure the production log/metrics backend, retention, dashboards, SLO windows, paging integrations and on-call rotations.
2. Confirm whether the hosting platform will derive metrics from structured logs or provide an existing metrics API/exporter. No metrics library or exporter was added.
3. Add explicit job duration fields and dispatch queue alert thresholds after the operations owner approves capacity.
4. Verify that the logging pipeline redacts upstream framework/provider exception details before ingestion; C12 application events avoid personal data but cannot certify external log processors.

All telemetry code and alert definitions are written, not verified.
