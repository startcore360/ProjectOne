# C12 Monitoring and Metrics Contract

**Status: structured telemetry is written; metrics ingestion/export and alert routing are not verified.** No Micrometer/Actuator dependency was present in the inspected API build, and C12 adds no dependency.

## Privacy-safe structured events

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

## Metrics to derive

- `http_requests_total{method,route,status_class}`
- `http_request_duration_ms{method,route}`
- `http_errors_total{route,status_class}`
- `scheduled_job_runs_total{job,result}`
- `scheduled_job_duration_ms{job}` (directly from each scheduled-job event's `duration_ms` field)
- `dispatch_queue_depth{tenant_ref,status}`
- `dispatch_queue_oldest_age_seconds{tenant_ref}`

Job events cover attendance end-of-day, grievance escalation, leave accrual and engagement/badge materialization. Dispatch queue depth is sampled once per minute per ACTIVE/TRIAL tenant.

## Alert rules to configure

- HTTP 5xx rate above 1% for 5 minutes, or dashboard p95 above 2 seconds / p99 above 5 seconds.
- Any failed attendance, accrual, grievance escalation or badge job run; page the owning job team and Platform Operations.
- Dispatch queue oldest age above 5 minutes or queue depth rising across three consecutive samples; check provider health, dispatch worker logs and tenant outbox state.
- Any tenant job skip caused by missing/inactive SYSTEM actor; follow the SYSTEM actor runbook section.
- File scan PENDING count above the approved processing window or increasing while ClamAV is unavailable; follow the scanner runbook section.
- Database, Keycloak or storage readiness DOWN; page Platform Operations and the owning infrastructure team.

## OPEN

1. Choose and configure the production log/metrics backend, retention, dashboards, SLO windows, paging integrations and on-call rotations.
2. Confirm whether the hosting platform will derive metrics from structured logs or provide an existing metrics API/exporter. No metrics library or exporter was added.
3. Add explicit job duration fields and dispatch queue alert thresholds after the operations owner approves capacity.
4. Verify that the logging pipeline redacts upstream framework/provider exception details before ingestion; C12 application events avoid personal data but cannot certify external log processors.

All telemetry code and alert definitions are written, not verified.
