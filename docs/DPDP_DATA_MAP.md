# EDU 360 Student and Staff Personal Data Map (C12)

**Status: source-derived inventory, not a legal compliance certification.** Exact retention periods, lawful-basis decisions, notice text, and data-subject response SLAs require DPO/Legal approval. No personal data is copied into this document.

## 1. Data inventory

| Data subject / class | Personal data fields or records | Primary storage locations | Purpose and access boundary | Retention basis |
|---|---|---|---|---|
| Student identity and profile | Student code, admission ID, full/preferred name, date of birth, gender, email, mobile, address, status, photo reference, institution/program/section links | `app.student_profile`, `app.student_enrollment`, related student/identity tables | Admissions, enrolment, academic administration, student services; tenant/institution scope and role checks | Tenant retention classes `PERSON` and `ACADEMIC_RECORD`; exact months are tenant-configured and DPO-approved |
| Guardian / parent | Guardian identity, mobile/contact details, student relationship, active/primary link | `app.guardian_profile`, `app.student_guardian_link`, guardian preferences | Verify linked guardian, communication, consent and student support; linked-student and tenant checks | `PERSON` / `COMMUNICATION`; exact period OPEN |
| Staff identity and employment | Name, email/mobile, staff code, employment status, assignment, qualifications, attendance, leave and related HR records | `app.user_account`, `app.staff_profile`, `app.staff_assignment`, attendance/leave tables | Employment administration, attendance, payroll and access provisioning | `PERSON`, `GOVERNANCE`, and applicable financial/approval classes; exact period OPEN |
| Payroll and payout | Salary structures, payroll lines, payslips, statutory values, payout bank account number, access/view audit | Payroll tables including `app.payroll_payslip`, `app.payroll_salary_view_audit`, `app.staff_payout_bank_revision`, `app.staff_payout_bank_access_audit` | Payroll processing and staff self-service; access is permission-checked and sensitive views are audited | `FINANCIAL`, `APPROVAL`, and `AUDIT`; exact period OPEN. C12 adds AES-256-GCM ciphertext/key-id storage, encrypted new writes, audited decrypt paths, and a resumable backfill/rotation runner; the backfill is written, not run, so legacy plaintext may remain until the approved cutover |
| Student notes | Discipline and health note category/body, author, active role, correction link, deletion date | `app.student_note` | Restricted student support and safeguarding; note records are immutable, corrections append a linked note | `STUDENT_NOTE` tenant policy and `delete_after`; deletion only by retention role after date and blocked by an active student legal hold |
| Student legal holds | Subject identifier/kind, reason, placement/release timestamps | `app.legal_hold` | Preserve records while a legal/safeguarding matter requires retention; application role is read-only and cannot place/release holds | Retain until authorized release; DPO/Legal owns policy and workflow. Placement/release workflow is OPEN |
| Grievances | Case category/details, anonymity flag, accused/assigned user references, evidence file references, hearings, action notes, resolution notes | `app.grievance_case` and related grievance evidence/hearing/action tables; file objects/storage | Complaint intake, investigation, hearing, resolution and escalation; sensitive views and changes audited | `GOVERNANCE`, `APPROVAL`, `PERSON`, and file retention policy; exact periods OPEN |
| Community photos and event gallery | Image files, captions, audience, student tags, guardian consent status and consent evidence | `app.file_object`, `app.community_post_attachment`, `app.community_post_student_tag`, `app.community_event_gallery_item`, `app.community_event_gallery_student_tag`, `app.community_photo_consent_event` | Approved community/event sharing; file must be CLEAN; student tags require current scope-specific consent | `COMMUNICATION` / `PERSON`; consent events are append-only; DPO must approve image retention and withdrawal/deletion behavior |
| Notices and messages | Message body, recipient/account references, delivery state and provider metadata | Notice/communication tables, outbox and dispatch records | Institution communication and delivery; opt-outs and tenant scope apply | `COMMUNICATION`; provider retention and message body expiry OPEN |
| Audit and security evidence | Actor, action/event, entity reference, tenant/institution scope, outcome, correlation and masked metadata | `app.audit_outbox`, `platform.audit_outbox`, `public.audit_logs`, specialized payroll/bank audit tables | Accountability, incident investigation, support and regulatory evidence; restricted read access and append-only guards | `AUDIT` retention policy; exact duration and archive policy OPEN |
| Backups | Database and file-storage snapshots, WAL/PITR material, checksums and backup metadata | Approved backup destination (not yet selected) | Disaster recovery; restricted operator access, encryption and off-site/immutable copy required | `BACKUP` policy; retention/destination/encryption owner OPEN |

## 2. Purpose, access, and minimization controls found

- Tenant data uses tenant-scoped composite keys and database row-level security; institution-scoped access is layered on top where applicable.
- Student notes are immutable; corrections create linked records. The database blocks retention deletion while an active student legal hold exists.
- The legal-hold table is readable by the application but placement/release writes are revoked from the application role. This preserves the separate DPO/Legal authority boundary.
- C18 stores children's photo consent as append-only events with `GRANTED` / `WITHDRAWN` state and scope `COMMUNITY`, `EVENT_GALLERY`, or `ALL_PHOTOS`. The current consent lookup is used by server-side attachment/tag guards.
- C18 community post/gallery attachments are guarded so files must have `scan_status='CLEAN'` and active file status before becoming visible. C12 routes student-family, staff CSV and attendance CSV imports through the existing scanner before storing or processing the source; PENDING/INFECTED imports are rejected with a clear message and are not stored. Other direct file-object writers still need a complete source inventory.
- Sensitive payroll views and payout bank disclosure are audited. Bank account numbers are not included in audit metadata.
- Tenant data export and deletion are request/approval workflows; tenant administrators request, Product Owner confirmation is separate, and DPO approval remains separate for deletion.
- Tenant creation's P09 provisioning step creates per-tenant retention settings for `STRUCTURE`, `PERSON`, `ACADEMIC_RECORD`, `FINANCIAL`, `COMMUNICATION`, `STUDENT_NOTE`, `GOVERNANCE`, `APPROVAL`, `BY_OWNER`, `TENANT_LIFETIME`, `AUDIT`, and `BACKUP`. Backup retention days are rounded up to months for the `BACKUP` / `AUDIT` classes.

## 3. Data-subject request flow

The existing flow is retained; C12 does not replace it.

1. Tenant Admin submits a tenant export or deletion request through the tenant data-protection workflow.
2. The tenant-side service scopes request/history reads to the authenticated tenant and audits history views.
3. Platform data-protection workflow records the request in `platform.audit_outbox`.
4. Product Owner confirmation and the export workflow remain separate from the requesting tenant.
5. Deletion readiness waits for the export/retention gates; DPO decision is separate. Approved deletion locks the tenant before the later purge stage.
6. Student note retention deletion is separately blocked by active student legal holds.

The exact statutory response SLA, request identity-verification standard, communication templates, and DPO escalation schedule are **OPEN: DPO/Legal decision**.

## 4. Children's photo consent

- Consent events are stored in `app.community_photo_consent_event`; they are append-only and a later `WITHDRAWN` event supersedes an earlier `GRANTED` event for the relevant scope.
- The database exposes a current-consent check and guards community/gallery student tags.
- The C12 follow-up adds post-composer and event-gallery student-tag pickers. Candidate APIs return only the student reference needed for the write, first name, class/program label and scope-specific guardian-consent result; they do not return full names or contact data.
- Candidate lookup is restricted to active enrollment in the selected post/event audience and the caller's current role scope. Parent-role lookup is further restricted to that parent's linked children. The API revalidates audience membership and current consent when a tag is written; unconsented candidates are shown with a disabled tag control. The picker, API and tests are written, not verified.
- DPO/Legal must approve guardian consent text, evidence requirements, age/guardian rules, retention, withdrawal effect on already-published content, and handling of images in backups.

## 5. OPEN — required human decisions and source gaps

1. DPO/Legal: approve a retention schedule by data class and tenant type, including student notes, grievance evidence, payroll/bank records, consent evidence, audit events, and backup copies.
2. DPO/Legal: approve the lawful-basis/notice matrix, children's photo consent text and evidence, withdrawal behavior, subject-request verification, and response SLA.
3. DPO/Legal: approve legal-hold placement/release authority, case evidence, and purge behavior after release.
4. Platform/Security: approve key custody/KMS and run the C12 bank account encryption backfill/cutover before treating legacy payout data as encrypted. The encryption code is written, not verified.
5. Product/Privacy reviewer: verify the implemented C18 tag picker, consent preview, first-name/class-only display, audience filtering and parent-linked-child restriction against tenant fixtures; confirm consent withdrawal behavior for already-published content.
6. Security/Platform: finish the source inventory of all direct file-object writers and confirm each uses the scanner. The ClamAV host, certificate/network path, availability and operational owner remain OPEN. Inspect file storage, dispatch provider payload retention, backups, support exports, and analytics for any additional copies not represented in the application schema.
7. No claim of DPDP compliance is made by this data map. It is a code/schema inventory for DPO review.
