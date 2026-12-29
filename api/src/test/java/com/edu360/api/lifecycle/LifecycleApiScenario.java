package com.edu360.api.lifecycle;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** HTTP-only C11 runner. It never calls application services or writes to the database. */
final class LifecycleApiScenario {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String API = env("EDU360_C11_API_BASE_URL", "http://127.0.0.1:8080");
    private static final String KEYCLOAK = env("EDU360_C11_KEYCLOAK_BASE_URL", "http://127.0.0.1:8081");
    private static final String PLATFORM_REALM = env("EDU360_C11_PLATFORM_REALM", "edu360-platform");
    private static final DateTimeFormatter RUN_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'").withZone(ZoneOffset.UTC);

    private final String type;
    private final String runId = RUN_TIME.format(Instant.now()) + "-" + UUID.randomUUID().toString().substring(0, 8);
    private final List<StepResult> results = new ArrayList<>();
    private final Map<Integer, StepResult> byNumber = new LinkedHashMap<>();
    private String evidencePath, platformToken, tenantId, tenantName, subdomain, realm, firstAdminEmail, firstAdminTemporaryPassword;
    private String tenantAdminToken, invoiceId, firstApproverStaffId, firstApproverUserId, teacherStaffId, teacherAssignmentId, teacherEmail, teacherToken;
    private String studentToken, parentToken, studentId, studentUserId, otherStudentId;
    private String salaryComponentId, salaryTemplateId, salaryApprovalRequestId, secondApproverToken, secondApproverUserId;
    private String subjectId, courseOfferingId, subjectAllocationId, roomId, timetableSlotId, attendanceSessionId, enrollmentId;
    private String promotionTargetSessionId, promotionTargetProgramYearId, promotionTargetSemesterId, promotionTargetClassId, promotionTargetSectionId;
    private String feeHeadId, feePolicyId, feeStructureId, feeApprovalRequestId, studentFeeAccountId, studentInvoiceId;
    private String exportRequestId, payrollRunId, promotionRunId, communityPostId, guardianProfileId, guardianLinkId, libraryFineId, renewalInvoiceId, secondApproverStaffId;
    private String principalToken, principalStaffId, parentEmail, parentMobile, forgedStudentId, libraryBookId, libraryCopyId, libraryCirculationId;
    private Integer tenantRowVersion, tenantStudentLimit;
    private boolean tenantReactivated;
    private String platformOwnerUsername;
    private String institutionId, academicSessionId, classId, sectionId, departmentId, programId, programYearId, semesterId;

    private LifecycleApiScenario(String type) { this.type = type; }
    static void runSchool() throws Exception { new LifecycleApiScenario("SCHOOL").run(); }
    static void runCollege() throws Exception { new LifecycleApiScenario("COLLEGE").run(); }

    private void run() throws Exception {
        initialiseEvidence();
        step(1, "Platform owner creates a unique tenant with first user role ADMIN", List.of(), this::createTenant);
        step(2, "Pay platform invoice and record pre-first-Admin activation product finding", List.of(1), this::payInvoiceAndProbePreAdminActivation);
        step(3, "First Admin signs in and changes temporary password before using tenant", List.of(1, 2), this::changeFirstAdminPassword);
        step(4, "First Admin creates the first staff member and sets Principal's-leave approver", List.of(3), this::createFirstStaffAndSetPrincipalApprover);
        step(5, "Activate tenant, create academic session and institution structure", List.of(1, 2, 3, 4), this::activateTenantAndCreateStructure);
        step(6, "Create teacher and complete staff import plus sign-in sheet", List.of(5), this::createTeacherAndStaffImport);
        step(7, "Import and create first student; verify student login and sign-in sheet", List.of(5), this::createStudentAndImportFamilies);
        step(8, "Configure the staff leave policy", List.of(4, 5), this::configureLeavePolicy);
        step(9, "Create salary structure and deny platform staff access to tenant salary data", List.of(5), this::createSalaryStructureAndCheckIsolation);
        step(10, "Create timetable draft and publish it", List.of(5), this::createAndPublishTimetable);
        step(11, "Create fee setup and approve it as a different person", List.of(5), this::createAndApproveFeeStructure);
        step(12, "Take the first attendance register", List.of(5, 10), this::recordFirstAttendance);
        step(13, "Assign first student invoice and record payment checkout", List.of(11, 12), this::createFirstStudentInvoiceAndPayment);
        step(14, "Create, approve and publish the first notice", List.of(5), this::publishFirstNotice);
        step(15, "Suspend tenant and prove tenant users receive a plain refusal", List.of(5), this::suspendTenantAndAssertRefusal);
        step(16, "Renew tenant subscription", List.of(15), this::renewTenant);
        step(17, "Reach the plan student limit and refuse the next student", List.of(5, 15), this::assertStudentPlanLimit);
        step(18, "Request export, require separate DPO approval and verify tenant-only export", List.of(15), this::requestAndApproveTenantExport);
        step(19, "Run payroll with a second approver and generate the staff payslip", List.of(5, 15), this::runPayrollWithSecondApprover);
        step(20, "Preview and apply year-end promotion; refuse undo after attendance", List.of(5, 12), this::runPromotionPreviewApplyAndUndo);
        step(21, "Verify student and parent portal isolation and forged student ID refusal", List.of(5), this::verifyStudentAndParentPortals);
        step(22, "Submit community post and approve it as a different person", List.of(5), this::submitAndApproveCommunityPost);
        step(23, "Refuse transfer certificate while student dues remain", List.of(5, 12), this::refuseTransferCertificateWithDues);
        step(24, "Accrue library fine and verify one-time fee-account posting", List.of(5), this::verifyLibraryFinePosting);
        writeFooter();
        assertTrue(results.stream().allMatch(r -> r.status.equals("PASS")),
                "C11 has FAIL/BLOCKED steps; review " + evidencePath + " and PROJECT_TRACKER.md");
    }

    private void initialiseEvidence() throws IOException {
        Path dir = projectRoot().resolve("docs/lifecycle-evidence");
        Files.createDirectories(dir);
        evidencePath = "docs/lifecycle-evidence/" + runId + ".md";
        String header = "# C11 lifecycle evidence — " + runId + "\n\n"
                + "- Institution type: **" + type + "**\n"
                + "- API: " + API + "; Keycloak: " + KEYCLOAK + "\n"
                + "- Each run creates a unique throwaway tenant and never selects an existing tenant.\n"
                + "- Tenant created: pending\n\n"
                + "| Step | Name | Institution type | Result | HTTP | Key response fields | Failure: what / why / next / contact |\n"
                + "|---:|---|---|---|---:|---|---|\n";
        Files.writeString(dir.resolve(runId + ".md"), header, StandardCharsets.UTF_8);
    }

    private void step(int n, String name, List<Integer> dependencies, CheckedAction action) throws IOException {
        for (Integer dependency : dependencies) {
            StepResult prior = byNumber.get(dependency);
            if (prior == null || !prior.status.equals("PASS")) {
                record(n, name, "BLOCKED", null, "Prerequisite step " + dependency + " did not PASS.",
                        "Dependent step was not attempted.", "Resolve step " + dependency + " and rerun.",
                        "C11 owner and C1 owner");
                return;
            }
        }
        try {
            Outcome outcome = action.run();
            record(n, name, outcome.status, outcome.http, outcome.fields, outcome.what, outcome.next, outcome.contact);
        } catch (Exception ex) {
            record(n, name, "FAIL", null, "", ex.getClass().getSimpleName() + ": " + safeEvidence(ex.getMessage()),
                    "Check local API/Keycloak availability and the relevant request contract, then rerun.",
                    "C11 owner");
        }
    }

    private void blocked(int n, String name, String chunk, String reason) throws IOException {
        record(n, name, "BLOCKED", null, "",
                reason + " Dependency progress is CODE COMPLETE - NOT TESTED, not a successful local-stack run.",
                "Wire the real endpoint sequence and resource IDs; do not seed the database or reuse another tenant.",
                "C11 owner and " + chunk + " owner");
    }

    private Outcome createTenant() throws Exception {
        String username = System.getenv("EDU360_C11_PLATFORM_OWNER_USERNAME");
        String password = System.getenv("EDU360_C11_PLATFORM_OWNER_PASSWORD");
        if (blank(username) || blank(password)) return Outcome.blocked(
                "Platform Owner credentials are not configured; no request was sent.",
                "Set EDU360_C11_PLATFORM_OWNER_USERNAME and EDU360_C11_PLATFORM_OWNER_PASSWORD for the local Product Owner account.",
                "Platform environment owner");
        platformOwnerUsername = username;
        platformToken = token(PLATFORM_REALM, username, password);
        HttpResponse<String> plans = request("GET", "/api/platform/plans", platformToken, null, Map.of());
        if (plans.statusCode() != 200) return httpOutcome(plans, "C1", "Could not read platform plan catalogue.");
        JsonNode planList = JSON.readTree(plans.body());
        if (!planList.isArray() || planList.isEmpty() || !planList.get(0).hasNonNull("planId"))
            return Outcome.fail(plans.statusCode(), "Plan catalogue response did not contain planId.",
                    "Check local platform plan data; do not create a tenant without a plan.", "C1 owner");

        String planWord = type.equals("SCHOOL") ? "school" : "college";
        List<JsonNode> matchingPlans = new ArrayList<>();
        for (JsonNode candidate : planList)
            if (candidate.hasNonNull("planName") && candidate.get("planName").asText().toLowerCase().contains(planWord))
                matchingPlans.add(candidate);
        JsonNode selectedPlan = matchingPlans.isEmpty() ? planList.get(0) : matchingPlans.get(0);
        JsonNode smallCapPlan = null;
        int bestSmallCap = 0;
        for (JsonNode candidate : matchingPlans) {
            int cap = candidate.path("maxStudents").asInt(0);
            if (cap >= 2 && cap <= 5 && cap > bestSmallCap) {
                smallCapPlan = candidate;
                bestSmallCap = cap;
            }
        }
        if (smallCapPlan != null) {
            selectedPlan = smallCapPlan;
        } else if (!matchingPlans.isEmpty()) {
            selectedPlan = matchingPlans.stream()
                    .min(java.util.Comparator.comparingInt(p -> p.path("maxStudents").asInt(Integer.MAX_VALUE)))
                    .orElse(planList.get(0));
        }
        tenantStudentLimit = selectedPlan.path("maxStudents").isNumber() ? selectedPlan.path("maxStudents").asInt() : null;

        String compact = runId.toLowerCase().replaceAll("[^a-z0-9]", "");
        subdomain = ("c11-" + (type.equals("SCHOOL") ? "school-" : "college-") + compact).substring(0, 45);
        tenantName = "C11 " + type + " " + runId;
        firstAdminEmail = "c11-" + compact + "@example.test";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantName", tenantName);
        payload.put("tenantType", type.equals("SCHOOL") ? "STANDALONE_SCHOOL" : "STANDALONE_COLLEGE");
        payload.put("planId", selectedPlan.get("planId").asText());
        payload.put("subdomain", subdomain);
        payload.put("isolationMode", "SHARED");
        payload.put("retentionMonths", 12);
        payload.put("backupRetentionDays", 30);
        payload.put("firstAdminName", "C11 Lifecycle Admin");
        payload.put("firstAdminEmail", firstAdminEmail);
        payload.put("firstAdminMobile", "+919876543210");
        payload.put("firstAdminNationalIdLast4", "3600");
        payload.put("firstUserRole", "ADMIN");
        HttpResponse<String> created = request("POST", "/api/platform/tenants", platformToken,
                JSON.writeValueAsString(payload), Map.of("Idempotency-Key", "c11-create-" + runId));
        if (created.statusCode() != 201) return httpOutcome(created, "C1", "Tenant creation did not return HTTP 201.");
        JsonNode body = JSON.readTree(created.body());
        tenantId = text(body, "tenantId");
        tenantRowVersion = body.hasNonNull("rowVersion") ? body.get("rowVersion").asInt() : 1;
        realm = text(body, "keycloakRealm");
        firstAdminTemporaryPassword = text(body, "firstAdminTemporaryPassword");
        if (blank(tenantId) || blank(realm) || blank(firstAdminTemporaryPassword))
            return Outcome.fail(created.statusCode(), "Tenant response omitted tenantId, keycloakRealm or one-time first-admin password.",
                    "Check the no-store tenant creation response; never log or persist the password.", "C1 owner");
        return Outcome.pass(created.statusCode(), "tenantId=" + tenantId + "; tenantName=" + tenantName
                + "; subdomain=" + subdomain + "; tenantType=" + text(body, "tenantType")
                + "; firstUserRole=ADMIN; realm=" + realm + "; temporary password redacted");
    }

    private Outcome payInvoiceAndProbePreAdminActivation() throws Exception {
        HttpResponse<String> invoice = request("POST", "/api/platform/invoices", platformToken,
                JSON.writeValueAsString(Map.of("tenantId", tenantId, "periodStart", LocalDate.now().toString(),
                        "periodEnd", LocalDate.now().plusDays(30).toString(), "subtotalAmount", "1.00", "currencyCode", "INR")),
                Map.of("Idempotency-Key", "c11-invoice-" + runId));
        if (invoice.statusCode() != 201) return httpOutcome(invoice, "C1", "Platform invoice creation failed.");
        invoiceId = text(JSON.readTree(invoice.body()), "invoiceId");
        if (blank(invoiceId)) return Outcome.fail(invoice.statusCode(), "Invoice response omitted invoiceId.",
                "Check platform invoice response contract.", "C1 owner");
        HttpResponse<String> approval = request("POST", "/api/platform/invoices/" + invoiceId + "/approval",
                platformToken, null, Map.of("Idempotency-Key", "c11-invoice-approval-" + runId));
        if (approval.statusCode() < 200 || approval.statusCode() >= 300)
            return httpOutcome(approval, "C1", "Platform invoice approval failed.");
        HttpResponse<String> payment = request("POST", "/api/platform/invoices/" + invoiceId + "/record-payment",
                platformToken, JSON.writeValueAsString(Map.of("paymentMode", "UPI", "paymentReference", "C11-" + runId)),
                Map.of("Idempotency-Key", "c11-invoice-payment-" + runId));
        if (payment.statusCode() < 200 || payment.statusCode() >= 300)
            return httpOutcome(payment, "C1", "Platform invoice payment failed.");
        HttpResponse<String> readiness = request("GET", "/api/platform/tenants/" + tenantId + "/activation-readiness",
                platformToken, null, Map.of());
        if (readiness.statusCode() != 200) return httpOutcome(readiness, "C1", "Activation readiness check failed.");
        JsonNode blockers = JSON.readTree(readiness.body()).get("blockers");
        JsonNode principalBlocker = null;
        boolean principalMissing = false, ownerAndActionPresent = false;
        if (blockers != null && blockers.isArray()) for (JsonNode blocker : blockers) {
            if ("PRINCIPAL_LEAVE_APPROVER_MISSING".equals(text(blocker, "code"))) {
                principalBlocker = blocker;
                principalMissing = true;
                ownerAndActionPresent = !blank(text(blocker, "requiredRole")) && !blank(text(blocker, "resolutionPath"))
                        && !blank(text(blocker, "resolutionLabel")) && !blank(text(blocker, "description"));
            }
        }
        HttpResponse<String> probe = request("POST", "/api/platform/tenants/" + tenantId + "/activation",
                platformToken, JSON.writeValueAsString(Map.of("invoiceId", invoiceId,
                        "note", "C11 product finding: before first Admin sign-in")),
                Map.of("Idempotency-Key", "c11-pre-admin-activation-" + runId,
                        "If-Match", tenantRowVersion == null ? "\"1\"" : "\"" + tenantRowVersion + "\""));
        boolean refused = probe.statusCode() >= 400 && probe.statusCode() < 500;
        boolean plainMessage = probe.body().contains("Tenant activation refused")
                && probe.body().toLowerCase().contains("principal")
                && probe.body().toLowerCase().contains("approver")
                && probe.body().toLowerCase().contains("configure an active leave approver");
        String finding = refused && plainMessage && principalMissing && ownerAndActionPresent ? "PASS" : "FAIL";
        String findingReason = finding.equals("PASS")
                ? "Platform tenant activation was refused before first-Admin sign-in because the Principal leave approver was missing; the refusal message and readiness action/contact were present."
                : "The pre-first-Admin activation attempt did not satisfy all expected refusal, Principal-approver blocker, plain-message and readiness action/contact assertions.";
        String findingNext = finding.equals("PASS")
                ? "Continue the approved setup order: first Admin changes the temporary password, creates the first staff member and configures the Principal's-leave approver, then the platform owner retries activation."
                : "Review the activation response and readiness blockers; restore the pre-sign-in Principal-approver gate and actionable user-facing guidance without weakening the statutory guard.";
        String findingContact = principalBlocker == null ? "C1 platform lifecycle owner and C3 leave-approver owner"
                : text(principalBlocker, "requiredRole") + " via " + text(principalBlocker, "resolutionPath");
        String fields = "invoiceId=" + invoiceId + "; preAdminActivationHttp=" + probe.statusCode()
                + "; productFinding=" + finding + "; productFindingReason=" + findingReason
                + "; productFindingNext=" + findingNext + "; productFindingContact=" + findingContact
                + "; plainMessage=" + plainMessage
                + "; principalApproverBlocker=" + principalMissing + "; readinessRequiredRoleAndResolution=" + ownerAndActionPresent
                + "; contactRole=" + (principalBlocker == null ? "not-returned" : text(principalBlocker, "requiredRole"))
                + "; nextAction=" + (principalBlocker == null ? "not-returned" : text(principalBlocker, "resolutionLabel"))
                + "; resolutionPath=" + (principalBlocker == null ? "not-returned" : text(principalBlocker, "resolutionPath"))
                + "; platformGuard=TenantManagementService.java:1172-1188,1263-1264"
                + "; separateInstitutionApprovalGuard=ApprovalInboxService.java:498-502"
                + "; findingMessage=" + safeEvidence(probe.body());
        return Outcome.pass(payment.statusCode(), fields);
    }

    private Outcome createFirstStaffAndSetPrincipalApprover() throws Exception {
        HttpResponse<String> institutions = request("GET", "/api/tenants/" + tenantId + "/institutions",
                tenantAdminToken, null, Map.of());
        if (institutions.statusCode() != 200) return httpOutcome(institutions, "C2", "Could not read the tenant institution.");
        JsonNode items = JSON.readTree(institutions.body()).get("items");
        if (items == null || !items.isArray() || items.isEmpty())
            return Outcome.blocked(institutions.statusCode(), "The new tenant has no default institution.",
                    "Resolve C1/C2 default-institution provisioning before creating the approver.", "C1/C2 owners");
        institutionId = text(items.get(0), "institutionId");
        if (blank(institutionId)) return Outcome.fail(institutions.statusCode(), "Institution response omitted institutionId.",
                "Check the InstitutionResponse contract.", "C2 owner");
        String compact = runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        Map<String,Object> staff = new LinkedHashMap<>();
        staff.put("staffCode", "C11A" + compact.substring(0, 8));
        staff.put("fullName", "C11 Principal Leave Approver");
        staff.put("officialEmail", "c11-approver-" + compact + "@example.test");
        staff.put("employmentStatus", "ACTIVE");
        staff.put("staffCategory", "NON_TEACHING");
        staff.put("joinedOn", LocalDate.now().toString());
        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/staff",
                tenantAdminToken, JSON.writeValueAsString(staff), Map.of());
        if (created.statusCode() != 201) return httpOutcome(created, "C3", "First staff member creation failed.");
        JsonNode body = JSON.readTree(created.body());
        firstApproverStaffId = text(body.path("staff"), "id");
        firstApproverUserId = text(body.path("login"), "userAccountId");
        if (blank(firstApproverStaffId) || blank(firstApproverUserId))
            return Outcome.fail(created.statusCode(), "Staff onboarding omitted staff.id or login.userAccountId.",
                    "Check StaffOnboardingResponse; do not create users through direct database access.", "C3 owner");
        HttpResponse<String> set = request("PUT", "/api/tenants/" + tenantId + "/institutions/" + institutionId
                + "/principal-leave-approver", tenantAdminToken,
                JSON.writeValueAsString(Map.of("approverKind", "MANAGEMENT", "approverUserId", firstApproverUserId)), Map.of());
        if (set.statusCode() != 200) return httpOutcome(set, "C3", "Principal's-leave approver could not be set.");
        return Outcome.pass(set.statusCode(), "staffProfileId=" + firstApproverStaffId
                + "; approverUserId=" + firstApproverUserId + "; approverKind=MANAGEMENT; temporary credentials redacted");
    }

    private Outcome activateTenantAndCreateStructure() throws Exception {
        HttpResponse<String> activated = request("POST", "/api/platform/tenants/" + tenantId + "/activation",
                platformToken, JSON.writeValueAsString(Map.of("invoiceId", invoiceId,
                        "note", "C11 activation after first Admin configured Principal's-leave approver")),
                Map.of("Idempotency-Key", "c11-activate-" + runId,
                        "If-Match", tenantRowVersion == null ? "\"1\"" : "\"" + tenantRowVersion + "\""));
        if (activated.statusCode() < 200 || activated.statusCode() >= 300)
            return httpOutcome(activated, "C1", "Tenant activation after leave-approver setup failed.");
        JsonNode activatedBody = JSON.readTree(activated.body());
        if (activatedBody.hasNonNull("rowVersion")) tenantRowVersion = activatedBody.get("rowVersion").asInt();
        Outcome structure = createStructure();
        if (!"PASS".equals(structure.status)) return structure;
        return Outcome.pass(activated.statusCode(), "tenantState=" + text(JSON.readTree(activated.body()), "state")
                + "; " + structure.fields);
    }

    private Outcome changeFirstAdminPassword() throws Exception {
        if (blank(firstAdminTemporaryPassword) || blank(realm))
            return Outcome.blocked("First-admin credentials are unavailable because tenant creation did not complete.",
                    "Complete step 1 before retrying.", "C1 owner");
        String temporaryToken = token(realm, firstAdminEmail, firstAdminTemporaryPassword);
        HttpResponse<String> guarded = request("GET", "/api/tenants/" + tenantId + "/dashboard/summary",
                temporaryToken, null, Map.of());
        if (guarded.statusCode() != 403 || !guarded.body().contains("PASSWORD_CHANGE_REQUIRED"))
            return Outcome.fail(guarded.statusCode(), "The first Admin's temporary token was not blocked from the dashboard before password change.",
                    "Verify MustChangePasswordFilter blocks protected tenant routes until the password is changed.",
                    "C1 identity/security owner");
        String replacement = "C11-" + UUID.randomUUID().toString().replace("-", "") + "aA9!";
        HttpResponse<String> changed = request("POST", "/api/auth/change-password", temporaryToken,
                JSON.writeValueAsString(Map.of("currentPassword", firstAdminTemporaryPassword, "newPassword", replacement)), Map.of());
        if (changed.statusCode() < 200 || changed.statusCode() >= 300)
            return httpOutcome(changed, "C1", "First Admin password change failed.");
        tenantAdminToken = token(realm, firstAdminEmail, replacement);
        Outcome guide = readSetupGuide();
        if (!"PASS".equals(guide.status)) return guide;
        return Outcome.pass(changed.statusCode(), "temporaryTokenDashboard=403/PASSWORD_CHANGE_REQUIRED; passwordChanged=true; freshLogin=PASS; setupGuide=PASS; " + guide.fields + "; credentials redacted");
    }

    private Outcome readSetupGuide() throws Exception {
        HttpResponse<String> response = request("GET", "/api/platform/tenants/" + tenantId + "/provisioning",
                platformToken, null, Map.of());
        if (response.statusCode() != 200) return httpOutcome(response, "C1", "Setup guide request failed.");
        String detail = "tenantId=" + tenantId + "; provisioningResponse=received";
        if (!blank(tenantAdminToken)) {
            HttpResponse<String> dashboard = request("GET", "/api/tenants/" + tenantId + "/dashboard/summary",
                    tenantAdminToken, null, Map.of());
            if (dashboard.statusCode() == 200) {
                JsonNode setup = JSON.readTree(dashboard.body()).get("setup");
                if (setup != null && setup.isArray() && !setup.isEmpty()) {
                    List<String> labels = new ArrayList<>();
                    for (JsonNode item : setup) if (item.hasNonNull("label")) labels.add(item.get("label").asText());
                    boolean schoolLabels = labels.contains("Class and Section") && labels.contains("Subjects");
                    boolean collegeLabels = labels.contains("Program") && labels.contains("Semester") && labels.contains("Courses");
                    boolean wrongSchoolLabels = labels.contains("Program") || labels.contains("Semester") || labels.contains("Courses");
                    boolean wrongCollegeLabels = labels.contains("Class and Section") || labels.contains("Subjects");
                    if (type.equals("SCHOOL") && (!schoolLabels || wrongSchoolLabels))
                        return Outcome.fail(dashboard.statusCode(), "School dashboard setup labels did not use Class and Section and Subjects exclusively: " + labels,
                                "Correct the school dashboard terminology in the owning chunk; C11 must not change production labels.",
                                "C11 owner and C2/dashboard owner");
                    if (type.equals("COLLEGE") && (!collegeLabels || wrongCollegeLabels))
                        return Outcome.fail(dashboard.statusCode(), "College dashboard setup labels did not use Program, Semester and Courses exclusively: " + labels,
                                "Correct the college dashboard terminology in the owning chunk; C11 must not change production labels.",
                                "C11 owner and C2/dashboard owner");
                    detail += "; dashboardLabels=" + labels;
                } else {
                    return Outcome.blocked(dashboard.statusCode(), "The tenant dashboard summary returned no setup-guide labels, so the institution-specific Class/Section or Program/Semester wording could not be asserted.",
                            "Expose the setup checklist labels in the tenant dashboard response, then rerun step 3.", "C2 dashboard/setup-guide owner");
                }
            } else {
                return httpOutcome(dashboard, "C2", "Tenant dashboard summary could not be read for institution terminology assertion.");
            }
        } else {
            return new Outcome("BLOCKED", response.statusCode(), "", "The setup guide was retrieved, but the dashboard terminology check could not run because step 3 did not establish the first Admin session.", "Complete step 3, then rerun to verify Class and Section / Program and Semester labels.", "C11 owner and C2/dashboard owner");
        }
        return Outcome.pass(response.statusCode(), detail);
    }

    private Outcome createSalaryStructureAndCheckIsolation() throws Exception {
        String base = "/api/tenants/" + tenantId + "/institutions/" + institutionId + "/payroll";
        HttpResponse<String> components = request("GET", base + "/salary-components", tenantAdminToken, null, Map.of());
        if (components.statusCode() != 200) return httpOutcome(components, "C3", "Salary component catalogue read failed.");
        JsonNode componentList = JSON.readTree(components.body());
        if (componentList.isArray() && !componentList.isEmpty()) {
            salaryComponentId = text(componentList.get(0), "componentId");
        } else {
            HttpResponse<String> createdComponent = request("POST", base + "/salary-components", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("componentCode", "C11-EARN", "componentName", "C11 Allowance",
                            "componentKind", "EARNING", "calculationBasis", "FIXED", "amount", 1000,
                            "statutory", false)), Map.of());
            if (createdComponent.statusCode() != 201) return httpOutcome(createdComponent, "C3", "Salary component creation failed.");
            salaryComponentId = text(JSON.readTree(createdComponent.body()), "componentId");
        }
        if (blank(salaryComponentId)) return Outcome.fail(200, "Salary component ID is missing.",
                "Check SalaryComponentView response.", "C3 owner");
        HttpResponse<String> template = request("POST", base + "/salary-templates", tenantAdminToken,
                JSON.writeValueAsString(Map.of("staffCategory", "TEACHING", "templateName", "C11 Teacher Salary",
                        "basicAmount", 30000, "components", List.of(Map.of("componentId", salaryComponentId,
                                "amount", 1000)))), Map.of());
        if (template.statusCode() != 201) return httpOutcome(template, "C3", "Salary template creation failed.");
        salaryTemplateId = text(JSON.readTree(template.body()), "templateId");
        if (blank(salaryTemplateId)) return Outcome.fail(template.statusCode(), "Salary template response omitted templateId.",
                "Check SalaryTemplateView.", "C3 owner");
        if (blank(teacherStaffId)) return Outcome.blocked(template.statusCode(), "Salary template exists, but no tenant-local staff profile is available for assignment.",
                "Complete step 6 staff creation and assignment before rerunning salary setup.", "C3 owner");
        Map<String,Object> assignment = new LinkedHashMap<>();
        assignment.put("institutionId", institutionId);
        assignment.put("staffProfileId", teacherStaffId);
        assignment.put("effectiveFrom", LocalDate.now().toString());
        assignment.put("basicAmount", 30000);
        assignment.put("salaryTemplateId", salaryTemplateId);
        assignment.put("components", List.of(Map.of("componentId", salaryComponentId, "amount", 1000)));
        assignment.put("reason", "C11 lifecycle salary setup");
        HttpResponse<String> salaryAssignment = request("POST", "/api/tenants/" + tenantId + "/institutions/"
                + institutionId + "/payroll/salary-assignments", tenantAdminToken,
                JSON.writeValueAsString(assignment), Map.of());
        if (salaryAssignment.statusCode() != 201) return httpOutcome(salaryAssignment, "C3", "Teacher salary assignment submission failed.");
        salaryApprovalRequestId = text(JSON.readTree(salaryAssignment.body()), "approvalRequestId");
        HttpResponse<String> platformRead = request("GET", base + "/salary-templates", platformToken, null, Map.of());
        if (platformRead.statusCode() == 200)
            return Outcome.fail(platformRead.statusCode(), "Platform principal read tenant salary templates.",
                    "Treat this as a tenant salary-isolation defect. Do not patch production authorization in C11.",
                    "C3 payroll owner and platform security owner");
        if (platformRead.statusCode() != 401 && platformRead.statusCode() != 403)
            return httpOutcome(platformRead, "C3", "Platform salary-read denial returned an unexpected status.");
        return Outcome.pass(platformRead.statusCode(), "salaryTemplateId=" + salaryTemplateId
                + "; salaryAssignmentApprovalRequestId=" + salaryApprovalRequestId
                + "; platformSalaryReadDenied=true; http=" + platformRead.statusCode());
    }

    private Outcome createAndPublishTimetable() throws Exception {
        String structureBase = "/api/tenants/" + tenantId + "/institutions/" + institutionId;
        if (blank(subjectId) || blank(courseOfferingId)) {
            Outcome offering = ensureSubjectAndCourseOffering();
            if (!"PASS".equals(offering.status)) return offering;
        }
        if (blank(courseOfferingId) || blank(teacherAssignmentId))
            return Outcome.blocked("Course offering exists, but the teacher's institution assignment ID is unavailable.",
                    "Complete step 6 staff assignment response before creating a subject allocation.", "C3/C6 owners");
        Map<String,Object> allocation = new LinkedHashMap<>();
        allocation.put("institutionId", institutionId);
        allocation.put("courseOfferingId", courseOfferingId);
        allocation.put("sectionId", sectionId);
        allocation.put("staffAssignmentId", teacherAssignmentId);
        HttpResponse<String> allocated = request("POST", "/api/tenants/" + tenantId + "/subject-allocations",
                tenantAdminToken, JSON.writeValueAsString(allocation), Map.of());
        if (allocated.statusCode() != 201) return httpOutcome(allocated, "C6", "Subject allocation failed.");
        subjectAllocationId = text(JSON.readTree(allocated.body()), "subjectAllocationId");
        HttpResponse<String> room = request("POST", "/api/tenants/" + tenantId + "/timetable/rooms",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "roomNumber", "C11-ROOM", "building", "C11", "capacity", 30, "roomType", "LECTURE_HALL")), Map.of());
        if (room.statusCode() != 201) return httpOutcome(room, "C6", "Timetable room creation failed.");
        roomId = text(JSON.readTree(room.body()), "room_id");
        Map<String,Object> slot = new LinkedHashMap<>();
        slot.put("institutionId", institutionId);
        slot.put("sectionId", sectionId);
        slot.put("subjectAllocationId", subjectAllocationId);
        slot.put("periodNo", 1);
        slot.put("dayOfWeek", LocalDate.now().getDayOfWeek().getValue());
        slot.put("startTime", "09:00");
        slot.put("endTime", "09:45");
        slot.put("roomId", roomId);
        slot.put("isOnline", false);
        slot.put("validFrom", LocalDate.now().toString());
        HttpResponse<String> createdSlot = request("POST", "/api/tenants/" + tenantId + "/timetable/slots",
                tenantAdminToken, JSON.writeValueAsString(slot), Map.of());
        if (createdSlot.statusCode() != 201) return httpOutcome(createdSlot, "C6", "Timetable draft slot creation failed.");
        timetableSlotId = text(JSON.readTree(createdSlot.body()), "timetable_slot_id");
        HttpResponse<String> published = request("POST", "/api/tenants/" + tenantId + "/timetable/slots/"
                + timetableSlotId + "/publish?institutionId=" + institutionId, tenantAdminToken, null, Map.of());
        if (published.statusCode() != 200) return httpOutcome(published, "C6", "Timetable slot publish failed.");
        return Outcome.pass(published.statusCode(), "subjectId=" + subjectId + "; courseOfferingId=" + courseOfferingId
                + "; subjectAllocationId=" + subjectAllocationId + "; roomId=" + roomId + "; timetableSlotId=" + timetableSlotId);
    }



    private Outcome createStructure() throws Exception {
        HttpResponse<String> institutions = request("GET", "/api/tenants/" + tenantId + "/institutions",
                tenantAdminToken, null, Map.of());
        if (institutions.statusCode() != 200) return httpOutcome(institutions, "C2", "Could not list the auto-provisioned institution.");
        JsonNode items = JSON.readTree(institutions.body()).get("items");
        if (items == null || !items.isArray() || items.isEmpty())
            return Outcome.blocked(institutions.statusCode(), "No institution was returned for the new standalone tenant.",
                    "Confirm the default-institution provisioning step in C1/C2 before continuing.", "C11 owner and C2 owner");
        JsonNode institution = items.get(0);
        institutionId = text(institution, "institutionId");
        String returnedType = text(institution, "institutionType");
        if (blank(institutionId)) return Outcome.fail(institutions.statusCode(), "Institution response omitted institutionId.",
                "Check the InstitutionResponse contract.", "C2 owner");
        if (!type.equalsIgnoreCase(returnedType))
            return Outcome.fail(institutions.statusCode(), "Expected " + type + " institution but received " + returnedType + ".",
                    "Check tenant-type provisioning and default-institution mapping.", "C1/C2 owners");

        String base = "/api/tenants/" + tenantId + "/institutions/" + institutionId;
        HttpResponse<String> session = request("POST", "/api/tenants/" + tenantId + "/academic-sessions",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "sessionLabel", "C11 " + runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 8), "startDate", LocalDate.now().toString(),
                        "endDate", LocalDate.now().plusDays(365).toString(),
                        "academicYear", LocalDate.now().getYear(), "status", "ACTIVE")), Map.of());
        if (session.statusCode() != 201) return httpOutcome(session, "C2", "Academic session creation failed.");
        academicSessionId = text(JSON.readTree(session.body()), "academicSessionId");
        if (blank(academicSessionId)) return Outcome.fail(session.statusCode(), "Academic session response omitted academicSessionId.",
                "Check AcademicSessionResponse and MasterCalendarController.createAcademicSession.", "C2 owner");
        if (type.equals("SCHOOL")) {
            HttpResponse<String> createdClass = request("POST", base + "/classes", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("className", "C11 Class", "displayOrder", 1)), Map.of());
            if (createdClass.statusCode() != 201) return httpOutcome(createdClass, "C2", "School Class creation failed.");
            classId = text(JSON.readTree(createdClass.body()), "classId");
            if (blank(classId)) return Outcome.fail(createdClass.statusCode(), "Class response omitted classId.",
                    "Check the SchoolClassResponse contract.", "C2 owner");
            Outcome studentLogin = enableSchoolStudentLogin();
            if (!"PASS".equals(studentLogin.status)) return studentLogin;
            HttpResponse<String> createdSection = request("POST", base + "/sections", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("academicSessionId", academicSessionId, "classId", classId,
                            "sectionName", "A", "capacity", 30)), Map.of());
            if (createdSection.statusCode() != 201) return httpOutcome(createdSection, "C2", "School Section creation failed.");
            sectionId = text(JSON.readTree(createdSection.body()), "sectionId");
            if (blank(sectionId)) return Outcome.fail(createdSection.statusCode(), "Section response omitted sectionId.",
                    "Check the SectionResponse contract.", "C2 owner");
            Outcome offering = ensureSubjectAndCourseOffering();
            if (!"PASS".equals(offering.status)) return offering;
            return Outcome.pass(createdSection.statusCode(), "institutionId=" + institutionId + "; academicSessionId="
                    + academicSessionId + "; classId=" + classId + "; sectionId=" + sectionId + "; " + studentLogin.fields + "; " + offering.fields);
        }

        HttpResponse<String> createdDepartment = request("POST", base + "/departments", tenantAdminToken,
                JSON.writeValueAsString(Map.of("departmentCode", "C11", "departmentName", "C11 Department")), Map.of());
        if (createdDepartment.statusCode() != 201) return httpOutcome(createdDepartment, "C2", "College department creation failed.");
        departmentId = text(JSON.readTree(createdDepartment.body()), "departmentId");
        if (blank(departmentId)) return Outcome.fail(createdDepartment.statusCode(), "Department response omitted departmentId.",
                "Check the DepartmentResponse contract.", "C2 owner");
        String compact = runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 6).toUpperCase();
        HttpResponse<String> createdProgram = request("POST", base + "/programs", tenantAdminToken,
                JSON.writeValueAsString(Map.of("departmentId", departmentId, "programCode", "C11" + compact,
                        "programName", "C11 Lifecycle Program", "durationYears", 1, "semestersPerYear", 2,
                        "degreeLevel", "UG", "totalCredits", "30.00")), Map.of());
        if (createdProgram.statusCode() != 201) return httpOutcome(createdProgram, "C2", "College Program creation failed.");
        programId = text(JSON.readTree(createdProgram.body()), "programId");
        if (blank(programId)) return Outcome.fail(createdProgram.statusCode(), "Program response omitted programId.",
                "Check the ProgramResponse contract.", "C2 owner");
        HttpResponse<String> createdYear = request("POST", base + "/programs/" + programId + "/years",
                tenantAdminToken, JSON.writeValueAsString(Map.of("yearNumber", 1, "label", "Year 1")), Map.of());
        if (createdYear.statusCode() != 201) return httpOutcome(createdYear, "C2", "College program-year creation failed.");
        programYearId = text(JSON.readTree(createdYear.body()), "programYearId");
        if (blank(programYearId)) return Outcome.fail(createdYear.statusCode(), "Program-year response omitted programYearId.",
                "Check the ProgramYearResponse contract.", "C2 owner");
        HttpResponse<String> firstSemester = request("POST", base + "/program-years/" + programYearId + "/semesters",
                tenantAdminToken, JSON.writeValueAsString(Map.of("semesterNumber", 1, "label", "Semester 1",
                        "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(182).toString())), Map.of());
        if (firstSemester.statusCode() != 201) return httpOutcome(firstSemester, "C2", "College Semester 1 creation failed.");
        String semesterOneId = text(JSON.readTree(firstSemester.body()), "semesterId");
        if (blank(semesterOneId)) return Outcome.fail(firstSemester.statusCode(), "Semester 1 response omitted semesterId.",
                "Check the SemesterResponse contract.", "C2 owner");
        HttpResponse<String> secondSemester = request("POST", base + "/program-years/" + programYearId + "/semesters",
                tenantAdminToken, JSON.writeValueAsString(Map.of("semesterNumber", 2, "label", "Semester 2",
                        "startDate", LocalDate.now().plusDays(183).toString(), "endDate", LocalDate.now().plusDays(365).toString())), Map.of());
        if (secondSemester.statusCode() != 201) return httpOutcome(secondSemester, "C2", "College Semester 2 creation failed.");
        semesterId = text(JSON.readTree(secondSemester.body()), "semesterId");
        if (blank(semesterId)) return Outcome.fail(secondSemester.statusCode(), "Semester 2 response omitted semesterId.",
                "Check the SemesterResponse contract.", "C2 owner");
        HttpResponse<String> createdSection = request("POST", base + "/sections", tenantAdminToken,
                JSON.writeValueAsString(Map.of("academicSessionId", academicSessionId, "semesterId", semesterId,
                        "sectionName", "C11-A", "capacity", 30)), Map.of());
        if (createdSection.statusCode() != 201) return httpOutcome(createdSection, "C2", "College semester section creation failed.");
        sectionId = text(JSON.readTree(createdSection.body()), "sectionId");
        if (blank(sectionId)) return Outcome.fail(createdSection.statusCode(), "College section response omitted sectionId.",
                "Check SectionResponse for a semester-backed college section.", "C2 owner");
        Outcome offering = ensureSubjectAndCourseOffering();
        if (!"PASS".equals(offering.status)) return offering;
        return Outcome.pass(createdSection.statusCode(), "institutionId=" + institutionId + "; academicSessionId=" + academicSessionId
                + "; departmentId=" + departmentId + "; programId=" + programId + "; programYearId=" + programYearId
                + "; semesterId=" + semesterId + "; sectionId=" + sectionId + "; " + offering.fields);
    }

    private Outcome enableSchoolStudentLogin() throws Exception {
        HttpResponse<String> state = request("GET", "/api/tenants/" + tenantId + "/classes/" + classId,
                tenantAdminToken, null, Map.of());
        if (state.statusCode() != 200) return httpOutcome(state, "C2", "School class student-login state read failed.");
        JsonNode current = JSON.readTree(state.body());
        if (current.path("studentLoginEnabled").asBoolean(false))
            return Outcome.pass(state.statusCode(), "studentLoginEnabled=true; alreadyOn=true");
        int version = current.path("rowVersion").asInt(1);
        HttpResponse<String> enabled = request("PUT", "/api/tenants/" + tenantId + "/classes/" + classId
                + "/student-login", tenantAdminToken,
                JSON.writeValueAsString(Map.of("enabled", true)), Map.of("If-Match", "\"" + version + "\""));
        if (enabled.statusCode() != 200) return httpOutcome(enabled, "C2", "School class student-login switch could not be enabled.");
        return Outcome.pass(enabled.statusCode(), "studentLoginEnabled=" + JSON.readTree(enabled.body()).path("studentLoginEnabled").asBoolean(false));
    }

    private Outcome ensureSubjectAndCourseOffering() throws Exception {
        String base = "/api/tenants/" + tenantId + "/institutions/" + institutionId;
        HttpResponse<String> subject = request("POST", base + "/subjects", tenantAdminToken,
                JSON.writeValueAsString(Map.of("subjectCode", "C11SUB", "subjectName", "C11 Lifecycle Subject",
                        "credits", 1, "isElective", false, "category", "COMPULSORY")), Map.of());
        if (subject.statusCode() != 201) return httpOutcome(subject, "C2", "Subject creation failed before staff import.");
        subjectId = text(JSON.readTree(subject.body()), "subjectId");
        if (blank(subjectId)) return Outcome.fail(subject.statusCode(), "Subject response omitted subjectId.",
                "Check SubjectResponse.", "C2 owner");
        Map<String,Object> offering = new LinkedHashMap<>();
        offering.put("subjectId", subjectId);
        offering.put("academicSessionId", academicSessionId);
        if (type.equals("SCHOOL")) offering.put("classId", classId);
        else offering.put("semesterId", semesterId);
        HttpResponse<String> createdOffering = request("POST", base + "/course-offerings",
                tenantAdminToken, JSON.writeValueAsString(offering), Map.of());
        if (createdOffering.statusCode() != 201) return httpOutcome(createdOffering, "C2", "Course offering creation failed before staff import.");
        courseOfferingId = text(JSON.readTree(createdOffering.body()), "courseOfferingId");
        if (blank(courseOfferingId)) return Outcome.fail(createdOffering.statusCode(), "Course offering response omitted courseOfferingId.",
                "Check CourseOfferingResponse.", "C2 owner");
        return Outcome.pass(createdOffering.statusCode(), "subjectId=" + subjectId + "; courseOfferingId=" + courseOfferingId);
    }

    private Outcome createTeacherAndStaffImport() throws Exception {
        String suffix = runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        teacherEmail = "c11-teacher-" + suffix + "@example.test";
        Map<String,Object> requestBody = new LinkedHashMap<>();
        requestBody.put("staffCode", "C11T" + suffix.substring(0, 8));
        requestBody.put("fullName", "C11 Lifecycle Teacher");
        requestBody.put("officialEmail", teacherEmail);
        requestBody.put("initialRoleCode", "TEACHER");
        requestBody.put("employmentStatus", "ACTIVE");
        requestBody.put("staffCategory", "TEACHING");
        requestBody.put("joinedOn", LocalDate.now().toString());
        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/staff",
                tenantAdminToken, JSON.writeValueAsString(requestBody), Map.of());
        if (created.statusCode() != 201) return httpOutcome(created, "C3", "Teacher profile creation failed.");
        JsonNode body = JSON.readTree(created.body());
        teacherStaffId = text(body.path("staff"), "id");
        String temporary = text(body.path("login"), "temporaryPassword");
        if (blank(teacherStaffId) || blank(temporary)) return Outcome.fail(created.statusCode(),
                "Teacher onboarding response omitted staff ID or one-time login password.",
                "Check StaffOnboardingResponse.", "C3 owner");
        HttpResponse<String> assigned = request("POST", "/api/tenants/" + tenantId + "/staff/" + teacherStaffId + "/assignments",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "designation", "Teacher", "effectiveFrom", LocalDate.now().toString())), Map.of());
        if (assigned.statusCode() != 201) return httpOutcome(assigned, "C3", "Teacher institution assignment failed.");
        teacherAssignmentId = text(JSON.readTree(assigned.body()), "id");
        teacherToken = changePasswordAndGetToken(realm, teacherEmail, temporary);
        if (blank(teacherToken)) return Outcome.fail(201, "Teacher could not complete first sign-in and password change.",
                "Verify the real Keycloak account and temporary-password flow.", "C1/C3 owners");
        HttpResponse<String> template = request("GET", "/api/tenants/" + tenantId
                + "/staff-import-template?institutionId=" + institutionId, tenantAdminToken, null, Map.of());
        if (template.statusCode() != 200) return httpOutcome(template, "C1", "Staff CSV template retrieval failed.");
        String csv = text(JSON.readTree(template.body()), "csvTemplate");
        if (blank(csv)) return Outcome.fail(template.statusCode(), "Staff template response omitted csvTemplate.",
                "Check ImportTemplateResponse.", "C1 owner");
        String[] rows = csv.split("\\r?\\n");
        if (rows.length > 1) {
            String[] cells = rows[1].split(",", -1);
            if (cells.length >= 3) {
                cells[0] = "C11 Import Staff";
                cells[1] = "c11-import-" + suffix + "@example.test";
                cells[2] = "+919876543212";
                if (cells.length > 4) cells[4] = "C11 Lifecycle Subject";
                if (cells.length > 5) cells[5] = type.equals("SCHOOL")
                        ? "C11 Class/A" : "C11 Lifecycle Program/Semester 2/C11-A";
                if (type.equals("COLLEGE") && cells.length > 6) cells[6] = "C11 Department";
                if (cells.length > 11) cells[11] = String.valueOf(LocalDate.now().getYear());
                rows[1] = String.join(",", cells);
                csv = String.join("\n", rows);
            }
        }
        HttpResponse<String> checked = request("POST", "/api/tenants/" + tenantId + "/staff-imports/check?institutionId="
                + institutionId, tenantAdminToken, JSON.writeValueAsString(Map.of("csvContent", csv)), Map.of());
        if (checked.statusCode() != 202) return httpOutcome(checked, "C1", "Staff import validation failed.");
        JsonNode job = JSON.readTree(checked.body());
        String jobId = text(job, "importJobId");
        if (blank(jobId) || job.path("validRows").asInt(0) < 1)
            return Outcome.blocked(checked.statusCode(), "The staff template row was rejected by validation against this tenant's structure.",
                    "Review the import row errors and supply a row matching the created class/program and subject allocation, then rerun step 6.",
                    "C11 owner and C1/C3 owners");
        HttpResponse<String> started = request("POST", "/api/tenants/" + tenantId + "/staff-imports/" + jobId + "/start",
                tenantAdminToken, JSON.writeValueAsString(Map.of("importMode", "GOOD_ROWS_ONLY")), Map.of());
        if (started.statusCode() != 200) return httpOutcome(started, "C1", "Staff import execution failed.");
        if (!"COMPLETED".equalsIgnoreCase(text(JSON.readTree(started.body()), "status")))
            return Outcome.blocked(started.statusCode(), "Staff import job has not completed yet.",
                    "Wait for completion before requesting its one-time sign-in sheet.", "C1 owner");
        HttpResponse<String> sheet = request("GET", "/api/tenants/" + tenantId + "/imports/" + jobId + "/sign-in-sheet",
                tenantAdminToken, null, Map.of());
        if (sheet.statusCode() != 200) return httpOutcome(sheet, "C1", "Staff sign-in sheet download failed.");
        return Outcome.pass(sheet.statusCode(), "teacherStaffId=" + teacherStaffId + "; teacherAssignmentId=" + teacherAssignmentId + "; teacherLogin=PASS; importJobId="
                + jobId + "; status=COMPLETED; signInSheetBytes=" + sheet.body().length());
    }

    private Outcome createStudentAndImportFamilies() throws Exception {
        Map<String,Object> student = new LinkedHashMap<>();
        student.put("institutionId", institutionId);
        student.put("fullName", "C11 Lifecycle Student");
        student.put("admissionDate", LocalDate.now().toString());
        student.put("sectionId", sectionId);
        student.put("academicSessionId", academicSessionId);
        student.put("createLogin", true);
        student.put("rollNumber", "C11-01");
        student.put("admissionNumber", "C11-" + runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 10));
        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/students",
                tenantAdminToken, JSON.writeValueAsString(student), Map.of());
        if (created.statusCode() != 201) return httpOutcome(created, "C4", "First student creation failed.");
        JsonNode body = JSON.readTree(created.body());
        studentId = text(body, "id");
        studentUserId = text(body, "userAccountId");
        String studentCode = text(body, "studentCode");
        String temporary = text(body, "temporaryPassword");
        if (blank(studentId) || blank(studentCode) || blank(temporary))
            return Outcome.fail(created.statusCode(), "Student response omitted profile ID, student code or one-time password.",
                    "Check StudentProfileResponse and institution student-login settings.", "C4 owner");
        studentToken = changePasswordAndGetToken(realm, studentCode, temporary);
        if (blank(studentToken))
            return Outcome.blocked(created.statusCode(), "Student profile was created but the student login could not complete the temporary-password change.",
                    "Verify the local Keycloak username convention for studentCode and retry the student sign-in step.", "C1/C4 owners");

        String kind = type.equals("SCHOOL") ? "STUDENT_FAMILIES_SCHOOL" : "STUDENT_FAMILIES_COLLEGE";
        HttpResponse<String> template = request("GET", "/api/tenants/" + tenantId + "/import-templates/" + kind,
                tenantAdminToken, null, Map.of());
        if (template.statusCode() != 200) return httpOutcome(template, "C1/C4", "Student-family import template retrieval failed.");
        JsonNode templateBody = JSON.readTree(template.body());
        JsonNode headerNode = templateBody.get("headers");
        if (headerNode == null || !headerNode.isArray())
            return Outcome.fail(template.statusCode(), "Student-family template omitted headers.", "Check ImportTemplateResponse.", "C1 owner");
        List<String> headers = new ArrayList<>();
        headerNode.forEach(h -> headers.add(h.asText()));
        Map<String,String> values = new LinkedHashMap<>();
        values.put("studentName", "C11 Imported Student");
        values.put("className", "C11 Class");
        values.put("programName", "C11 Lifecycle Program");
        values.put("programYear", "1");
        values.put("semester", "2");
        values.put("sectionName", type.equals("SCHOOL") ? "A" : "C11-A");
        values.put("academicYear", String.valueOf(LocalDate.now().getYear()));
        values.put("dateOfBirth", type.equals("SCHOOL") ? "2014-05-12" : "2007-05-12");
        values.put("admissionDate", LocalDate.now().toString());
        values.put("rollNumber", "C11-IMPORT");
        values.put("admissionNumber", "C11I" + runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 8));
        values.put("guardian1Name", "C11 Parent");
        values.put("guardian1Relation", "Mother");
        values.put("guardian1Mobile", "+919876543213");
        values.put("guardian1Email", "c11-parent-" + runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase() + "@example.test");
        List<String> row = headers.stream().map(h -> values.getOrDefault(h, "")).toList();
        String csv = String.join(",", headers) + "\n" + String.join(",", row) + "\n";
        HttpResponse<String> upload = request("POST", "/api/tenants/" + tenantId + "/user-imports",
                tenantAdminToken, JSON.writeValueAsString(Map.of("csvContent", csv,
                        "institutionId", institutionId, "importKind", "STUDENT_FAMILIES")), Map.of());
        if (upload.statusCode() != 202) return httpOutcome(upload, "C1/C4", "Student-family import validation failed.");
        JsonNode job = JSON.readTree(upload.body());
        String jobId = text(job, "importJobId");
        if (blank(jobId) || job.path("validRows").asInt(0) < 1)
            return Outcome.blocked(upload.statusCode(), "The first student login succeeded, but the student-family CSV row did not validate.",
                    "Review C1/C4 row errors and align the program/class/section labels with the imported structure before rerunning step 7.",
                    "C11 owner and C1/C4 owners");
        HttpResponse<String> started = request("POST", "/api/tenants/" + tenantId + "/imports/" + jobId + "/start",
                tenantAdminToken, JSON.writeValueAsString(Map.of("importMode", "GOOD_ROWS_ONLY")), Map.of());
        if (started.statusCode() != 202) return httpOutcome(started, "C1/C4", "Student-family import start failed.");
        HttpResponse<String> status = request("GET", "/api/tenants/" + tenantId + "/imports/" + jobId,
                tenantAdminToken, null, Map.of());
        if (status.statusCode() != 200) return httpOutcome(status, "C1/C4", "Student-family import status lookup failed.");
        if (!"COMPLETED".equalsIgnoreCase(text(JSON.readTree(status.body()), "status")))
            return Outcome.blocked(status.statusCode(), "Student-family import has not reached COMPLETED.",
                    "Wait for the import job to finish, then download its sign-in sheet.", "C1/C4 owners");
        HttpResponse<String> sheet = request("GET", "/api/tenants/" + tenantId + "/imports/" + jobId + "/sign-in-sheet",
                tenantAdminToken, null, Map.of());
        if (sheet.statusCode() != 200) return httpOutcome(sheet, "C1", "Student-family sign-in sheet download failed.");
        JsonNode statusBody = JSON.readTree(status.body());
        return Outcome.pass(sheet.statusCode(), "studentId=" + studentId + "; studentLogin=PASS; importJobId=" + jobId
                + "; importStatus=" + text(statusBody, "status") + "; validRows=" + statusBody.path("validRows").asInt()
                + "; signInSheetBytes=" + sheet.body().length());
    }

    private Outcome configureLeavePolicy() throws Exception {
        String base = "/api/tenants/" + tenantId + "/institutions/" + institutionId + "/staff-leave-policies";
        HttpResponse<String> current = request("GET", base, tenantAdminToken, null, Map.of());
        if (current.statusCode() != 200) return httpOutcome(current, "C3", "Staff leave policy list failed.");
        JsonNode policies = JSON.readTree(current.body());
        if (!policies.isArray() || policies.isEmpty())
            return Outcome.blocked(current.statusCode(), "No active staff leave type/policy is available to configure through this API.",
                    "Create or provision an active STAFF leave_type for this institution through the owning C3 workflow, then rerun step 8.",
                    "C11 owner and C3 leave-policy owner");
        JsonNode first = policies.get(0);
        String leaveTypeId = text(first, "leaveTypeId");
        if (blank(leaveTypeId)) return Outcome.fail(current.statusCode(), "Existing leave policy response omitted leaveTypeId.",
                "Check StaffLeavePolicyResponse.", "C3 owner");
        Map<String,Object> policy = new LinkedHashMap<>();
        policy.put("leaveTypeId", leaveTypeId);
        policy.put("staffCategory", "TEACHING");
        policy.put("daysPerYear", 12);
        policy.put("daysPerMonth", null);
        policy.put("leaveYearStartMonth", 1);
        policy.put("carryForwardLimit", 5);
        policy.put("encashmentAllowed", false);
        policy.put("canGoNegative", false);
        policy.put("documentRequiredAfterDays", 3);
        policy.put("halfDayAllowed", true);
        policy.put("countWeekends", false);
        policy.put("countHolidays", false);
        HttpResponse<String> saved = request("PUT", base, tenantAdminToken, JSON.writeValueAsString(policy), Map.of());
        if (saved.statusCode() != 200) return httpOutcome(saved, "C3", "Saving the staff leave policy failed.");
        return Outcome.pass(saved.statusCode(), "leaveTypeId=" + leaveTypeId + "; staffCategory=TEACHING; daysPerYear=12");
    }

    private Outcome createAndApproveFeeStructure() throws Exception {
        String base = "/api/tenants/" + tenantId;
        HttpResponse<String> head = request("POST", base + "/fee-heads", tenantAdminToken,
                JSON.writeValueAsString(Map.of("institutionId", institutionId, "name", "C11 Tuition", "category", "ACADEMIC")), Map.of());
        if (head.statusCode() != 200 && head.statusCode() != 201) return httpOutcome(head, "C8", "Fee head creation failed.");
        feeHeadId = text(JSON.readTree(head.body()), "id");
        if (blank(feeHeadId)) return Outcome.fail(head.statusCode(), "Fee head response omitted feeHeadId.",
                "Check FeeSetupService.createHead response.", "C8 owner");
        HttpResponse<String> policy = request("POST", base + "/fee-policies/standard", tenantAdminToken,
                JSON.writeValueAsString(Map.of("institutionId", institutionId, "effectiveFrom", LocalDate.now().toString())), Map.of());
        if (policy.statusCode() != 200 && policy.statusCode() != 201) return httpOutcome(policy, "C8", "Standard fee policy creation failed.");
        feePolicyId = text(JSON.readTree(policy.body()), "id");
        if (blank(feePolicyId)) return Outcome.fail(policy.statusCode(), "Fee policy response omitted feePolicyId.",
                "Check FeeSetupService.createStandardPolicy response.", "C8 owner");
        Map<String,Object> structure = new LinkedHashMap<>();
        structure.put("institutionId", institutionId);
        structure.put("academicSessionId", academicSessionId);
        if (type.equals("SCHOOL")) structure.put("classId", classId);
        else {
            structure.put("programYearId", programYearId);
            structure.put("semesterId", null);
        }
        structure.put("feePolicyId", feePolicyId);
        structure.put("appliesFromDate", LocalDate.now().toString());
        structure.put("lines", List.of(Map.of("feeHeadId", feeHeadId, "amount", 1000)));
        structure.put("installments", List.of(Map.of("installmentNo", 1,
                "dueDate", LocalDate.now().plusDays(1).toString(), "amount", 1000)));
        HttpResponse<String> created = request("POST", base + "/fee-structures", tenantAdminToken,
                JSON.writeValueAsString(structure), Map.of());
        if (created.statusCode() != 200) return httpOutcome(created, "C8", "Fee structure creation failed.");
        feeStructureId = text(JSON.readTree(created.body()), "feeStructureId");
        if (blank(feeStructureId)) return Outcome.fail(created.statusCode(), "Fee structure response omitted feeStructureId.",
                "Check FeeStructureService.create.", "C8 owner");

        String suffix = runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        Map<String,Object> approver = new LinkedHashMap<>();
        approver.put("staffCode", "C11M" + suffix.substring(0, 8));
        approver.put("fullName", "C11 Independent Fee and Payroll Approver");
        approver.put("officialEmail", "c11-manager-" + suffix + "@example.test");
        approver.put("initialRoleCode", "MANAGEMENT");
        approver.put("employmentStatus", "ACTIVE");
        approver.put("staffCategory", "NON_TEACHING");
        approver.put("joinedOn", LocalDate.now().toString());
        HttpResponse<String> manager = request("POST", base + "/staff", tenantAdminToken,
                JSON.writeValueAsString(approver), Map.of());
        if (manager.statusCode() != 201) return httpOutcome(manager, "C3", "Independent Management approver creation failed.");
        JsonNode managerBody = JSON.readTree(manager.body());
        secondApproverStaffId = text(managerBody.path("staff"), "id");
        secondApproverUserId = text(managerBody.path("login"), "userAccountId");
        String managerTemporary = text(managerBody.path("login"), "temporaryPassword");
        if (blank(secondApproverStaffId) || blank(secondApproverUserId) || blank(managerTemporary))
            return Outcome.fail(manager.statusCode(), "Independent approver onboarding omitted staff ID, user ID or temporary password.",
                    "Check StaffOnboardingResponse.", "C3 owner");
        HttpResponse<String> managerAssignment = request("POST", base + "/staff/" + secondApproverStaffId + "/assignments",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "designation", "Management Approver", "effectiveFrom", LocalDate.now().toString())), Map.of());
        if (managerAssignment.statusCode() != 201)
            return httpOutcome(managerAssignment, "C3", "Independent Management approver institution assignment failed.");
        secondApproverToken = changePasswordAndGetToken(realm, "c11-manager-" + suffix + "@example.test", managerTemporary);
        if (blank(secondApproverToken)) return Outcome.fail(manager.statusCode(), "Second approver could not sign in with a fresh token.",
                "Verify Keycloak user provisioning and password change.", "C1/C3 owners");

        HttpResponse<String> submitted = request("POST", base + "/fee-structures/" + feeStructureId + "/submit",
                tenantAdminToken, null, Map.of());
        if (submitted.statusCode() != 200) return httpOutcome(submitted, "C8", "Fee structure submission failed.");
        feeApprovalRequestId = text(JSON.readTree(submitted.body()), "approvalRequestId");
        if (blank(feeApprovalRequestId)) return Outcome.fail(submitted.statusCode(), "Fee structure submission omitted approvalRequestId.",
                "Check FeeStructureService.submit.", "C8 owner");
        HttpResponse<String> selfDecision = request("POST", base + "/approval-requests/" + feeApprovalRequestId + "/decisions",
                tenantAdminToken, JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED",
                        "remark", "C11 self-approval security assertion")), Map.of());
        boolean selfApprovalRefused = selfDecision.statusCode() == 400 || selfDecision.statusCode() == 403;
        if (!selfApprovalRefused)
            return Outcome.fail(selfDecision.statusCode(), "Fee preparer was not refused when attempting to approve their own fee setup.",
                    "Enforce the no-self-approval rule in the approval workflow; do not change it in C11.",
                    "C8 owner and approval-governance owner");
        HttpResponse<String> decision = request("POST", base + "/approval-requests/" + feeApprovalRequestId + "/decisions",
                secondApproverToken, JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED",
                        "remark", "Independent C11 fee approval")), Map.of());
        if (decision.statusCode() != 200) return httpOutcome(decision, "C8", "Independent second-person fee approval failed.");
        return Outcome.pass(decision.statusCode(), "feeStructureId=" + feeStructureId + "; approvalRequestId="
                + feeApprovalRequestId + "; selfApprovalRefused=true; secondApproverStaffId=" + secondApproverStaffId + "; secondApproverUserId=" + secondApproverUserId
                + "; decision=" + text(JSON.readTree(decision.body()), "subjectNewStatus"));
    }

    private Outcome recordFirstAttendance() throws Exception {
        String rosterPath = "/api/tenants/" + tenantId + "/attendance/sections/" + sectionId
                + "/roster?institutionId=" + institutionId + "&date=" + LocalDate.now();
        HttpResponse<String> roster = request("GET", rosterPath, tenantAdminToken, null, Map.of());
        if (roster.statusCode() != 200) return httpOutcome(roster, "C6", "Attendance roster retrieval failed.");
        JsonNode rows = JSON.readTree(roster.body());
        if (!rows.isArray() || rows.isEmpty())
            return Outcome.blocked(roster.statusCode(), "No enrolled students were returned for the section attendance roster.",
                    "Complete student enrolment in step 7 before taking attendance.", "C4/C6 owners");
        List<Map<String,Object>> entries = new ArrayList<>();
        for (JsonNode row : rows) {
            String id = text(row, "enrollment_id");
            if (!blank(id)) {
                if (enrollmentId == null) enrollmentId = id;
                entries.add(Map.of("enrollmentId", id, "status", "PRESENT"));
            }
        }
        if (entries.isEmpty()) return Outcome.blocked(roster.statusCode(), "Roster rows did not include enrollmentId.",
                "Check AttendanceService.roster response contract.", "C6 owner");
        Map<String,Object> session = new LinkedHashMap<>();
        session.put("institutionId", institutionId);
        session.put("sectionId", sectionId);
        session.put("timetableSlotId", timetableSlotId);
        session.put("subjectAllocationId", subjectAllocationId);
        session.put("attendanceDate", LocalDate.now().toString());
        session.put("sessionKind", "DAILY");
        session.put("notHeld", false);
        session.put("entries", entries);
        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/attendance/sessions",
                tenantAdminToken, JSON.writeValueAsString(session), Map.of());
        if (created.statusCode() != 201) return httpOutcome(created, "C6", "First attendance session creation failed.");
        attendanceSessionId = text(JSON.readTree(created.body()), "attendanceSessionId");
        if (blank(attendanceSessionId)) return Outcome.fail(created.statusCode(), "Attendance session response omitted attendanceSessionId.",
                "Check AttendanceService.createSession response.", "C6 owner");
        return Outcome.pass(created.statusCode(), "attendanceSessionId=" + attendanceSessionId + "; enrollmentId="
                + enrollmentId + "; presentEntries=" + entries.size());
    }

    private Outcome createFirstStudentInvoiceAndPayment() throws Exception {
        if (blank(enrollmentId) || blank(feeStructureId))
            return Outcome.blocked("Student enrollment or approved fee structure ID is unavailable.",
                    "Complete steps 7, 11 and 12 before assigning a fee invoice.", "C4/C6/C8 owners");
        HttpResponse<String> assigned = request("POST", "/api/tenants/" + tenantId + "/fee-structures/"
                + feeStructureId + "/assignments", tenantAdminToken,
                JSON.writeValueAsString(Map.of("enrollmentIds", List.of(enrollmentId))), Map.of());
        if (assigned.statusCode() != 200) return httpOutcome(assigned, "C8", "Fee assignment to first student failed.");
        HttpResponse<String> accounts = request("GET", "/api/tenants/" + tenantId + "/me/student-fee-accounts",
                studentToken, null, Map.of());
        if (accounts.statusCode() != 200) return httpOutcome(accounts, "C8", "Student fee-account read failed.");
        JsonNode list = JSON.readTree(accounts.body());
        if (!list.isArray() || list.isEmpty()) return Outcome.blocked(accounts.statusCode(),
                "Fee structure was assigned, but the student self-service account list is empty.",
                "Confirm the fee assignment and student account mapping before checkout.", "C8 owner");
        studentFeeAccountId = text(list.get(0), "accountId");
        HttpResponse<String> invoices = request("GET", "/api/tenants/" + tenantId + "/student-fee-accounts/"
                + studentFeeAccountId + "/invoices", studentToken, null, Map.of());
        if (invoices.statusCode() != 200) return httpOutcome(invoices, "C8", "Student invoice list failed.");
        JsonNode invoiceList = JSON.readTree(invoices.body());
        if (!invoiceList.isArray() || invoiceList.isEmpty()) return Outcome.blocked(invoices.statusCode(),
                "Fee assignment did not produce an invoice/installment for the student.",
                "Check fee assignment invoice generation in C8.", "C8 owner");
        JsonNode first = invoiceList.get(0);
        studentInvoiceId = text(first, "invoiceId");
        String checkoutInstallment = text(first, "invoiceId");
        if (blank(studentFeeAccountId) || blank(checkoutInstallment))
            return Outcome.fail(invoices.statusCode(), "Fee account or installment response omitted its identifier.",
                    "Check FeeReadService invoice response.", "C8 owner");
        HttpResponse<String> checkout = request("POST", "/api/tenants/" + tenantId + "/payments/checkout",
                studentToken, JSON.writeValueAsString(Map.of("studentFeeAccountId", studentFeeAccountId,
                        "installmentIds", List.of(checkoutInstallment), "provider", "RAZORPAY",
                        "requestKey", "c11-payment-" + runId)), Map.of());
        if (checkout.statusCode() != 200)
            return Outcome.blocked(checkout.statusCode(), "Student invoice was created, but payment checkout could not be started.",
                    "Configure a local payment-provider test credential or use the documented sandbox callback to complete payment.",
                    "C8 payment integration owner");
        JsonNode checkoutBody = JSON.readTree(checkout.body());
        String paymentId = text(checkoutBody, "paymentId");
        String providerOrderId = text(checkoutBody, "providerOrderId");
        String webhookSecret = System.getenv("EDU360_C11_RAZORPAY_WEBHOOK_SECRET");
        if (blank(webhookSecret))
            return new Outcome("BLOCKED", checkout.statusCode(),
                    "studentFeeAccountId=" + studentFeeAccountId + "; invoiceId=" + checkoutInstallment
                            + "; paymentId=" + paymentId + "; providerOrderId=" + providerOrderId + "; checkoutCreated=true",
                    "Checkout was created but no local Razorpay webhook secret was supplied to sign a deterministic payment.captured event.",
                    "Set EDU360_C11_RAZORPAY_WEBHOOK_SECRET to the same local institution webhook secret configured in the payment gateway credentials resolver.",
                    "C8 payment integration owner");
        if (blank(paymentId) || blank(providerOrderId))
            return Outcome.fail(checkout.statusCode(), "Checkout response omitted paymentId or providerOrderId.",
                    "Check CheckoutResponse.", "C8 payment integration owner");
        long amountMinor = checkoutBody.path("amount").decimalValue().movePointRight(2).longValueExact();
        Map<String,Object> entity = new LinkedHashMap<>();
        entity.put("id", "pay_c11_" + runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase());
        entity.put("order_id", providerOrderId);
        entity.put("amount", amountMinor);
        entity.put("currency", "INR");
        entity.put("notes", Map.of("institution_id", institutionId, "payment_id", paymentId));
        String eventId = "evt_c11_" + runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        String rawEvent = JSON.writeValueAsString(Map.of("event", "payment.captured",
                "payload", Map.of("payment", Map.of("entity", entity))));
        String signature = hmacSha256Hex(webhookSecret, rawEvent);
        HttpResponse<String> webhook = request("POST", "/api/webhooks/payments/" + tenantId + "/razorpay",
                null, rawEvent, Map.of("X-Razorpay-Signature", signature, "X-Razorpay-Event-Id", eventId));
        if (webhook.statusCode() == 401)
            return new Outcome("BLOCKED", webhook.statusCode(),
                    "studentFeeAccountId=" + studentFeeAccountId + "; invoiceId=" + checkoutInstallment
                            + "; paymentId=" + paymentId + "; providerOrderId=" + providerOrderId + "; webhook=401",
                    "The signed payment.captured webhook was rejected by the local credential resolver; the supplied test secret did not match the institution webhook secret.",
                    "Use the exact secret configured for this tenant/institution and rerun step 13.", "C8 payment integration owner");
        if (webhook.statusCode() != 200) return httpOutcome(webhook, "C8", "Payment reconciliation webhook failed.");
        HttpResponse<String> receipt = request("GET", "/api/tenants/" + tenantId + "/payments/" + paymentId + "/receipt",
                studentToken, null, Map.of());
        if (receipt.statusCode() != 200) return httpOutcome(receipt, "C8", "Paid invoice receipt could not be read.");
        return Outcome.pass(receipt.statusCode(), "studentFeeAccountId=" + studentFeeAccountId
                + "; invoiceId=" + checkoutInstallment + "; paymentId=" + paymentId
                + "; webhookOutcome=" + text(JSON.readTree(webhook.body()), "outcome")
                + "; receipt=PASS; paidAmountMinor=" + amountMinor);
    }

    private Outcome ensurePrincipalToken() throws Exception {
        if (!blank(principalToken)) return Outcome.pass(200, "principalToken=already-provisioned; credentials redacted");
        String suffix = runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        String email = "c11-principal-" + suffix + "@example.test";
        Map<String,Object> staff = new LinkedHashMap<>();
        staff.put("staffCode", "C11PR" + suffix.substring(0, 7));
        staff.put("fullName", "C11 Independent Principal Approver");
        staff.put("officialEmail", email);
        staff.put("initialRoleCode", type.equals("SCHOOL") ? "SCHOOL_PRINCIPAL" : "PRINCIPAL_COLLEGE");
        staff.put("employmentStatus", "ACTIVE");
        staff.put("staffCategory", "NON_TEACHING");
        staff.put("joinedOn", LocalDate.now().toString());
        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/staff",
                tenantAdminToken, JSON.writeValueAsString(staff), Map.of());
        if (created.statusCode() != 201) return httpOutcome(created, "C3", "Principal approver onboarding failed.");
        JsonNode body = JSON.readTree(created.body());
        principalStaffId = text(body.path("staff"), "id");
        String temporary = text(body.path("login"), "temporaryPassword");
        if (blank(principalStaffId) || blank(temporary))
            return Outcome.fail(created.statusCode(), "Principal onboarding omitted staff ID or temporary password.",
                    "Check StaffOnboardingResponse.", "C3 owner");
        HttpResponse<String> assignment = request("POST", "/api/tenants/" + tenantId + "/staff/"
                + principalStaffId + "/assignments", tenantAdminToken,
                JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "designation", "Principal", "effectiveFrom", LocalDate.now().toString())), Map.of());
        if (assignment.statusCode() != 201) return httpOutcome(assignment, "C3", "Principal institution assignment failed.");
        principalToken = changePasswordAndGetToken(realm, email, temporary);
        if (blank(principalToken)) return Outcome.fail(assignment.statusCode(), "Principal could not establish a fresh Keycloak session.",
                "Verify the Principal role and tenant realm account provisioning.", "C1/C3 owners");
        return Outcome.pass(assignment.statusCode(), "principalStaffId=" + principalStaffId + "; separatePrincipalLogin=PASS");
    }

    private Outcome publishFirstNotice() throws Exception {
        Outcome principalReady = ensurePrincipalToken();
        if (!"PASS".equals(principalReady.status)) return principalReady;
        Map<String,Object> notice = new LinkedHashMap<>();
        notice.put("institutionId", institutionId);
        notice.put("title", "C11 first lifecycle notice");
        notice.put("body", "This is the first notice in the C11 throwaway tenant acceptance journey.");
        notice.put("targetRoles", List.of("STUDENT", "GUARDIAN", "TEACHER"));
        notice.put("targetKind", "INSTITUTION");
        notice.put("targetId", institutionId);
        notice.put("audienceId", institutionId);
        notice.put("urgent", false);
        notice.put("requiresAcknowledgment", false);
        notice.put("audienceKind", "INSTITUTION");
        notice.put("approvalRequired", true);
        HttpResponse<String> draft = request("POST", "/api/tenants/" + tenantId + "/notice-bulletins/drafts",
                tenantAdminToken, JSON.writeValueAsString(notice), Map.of());
        if (draft.statusCode() != 201) return httpOutcome(draft, "C18", "First notice draft creation failed.");
        String noticeId = text(JSON.readTree(draft.body()), "noticeId");
        if (blank(noticeId)) return Outcome.fail(draft.statusCode(), "Notice draft response omitted noticeId.",
                "Check NoticeBulletinService.saveNoticeDraft.", "C18 owner");
        HttpResponse<String> approved = request("POST", "/api/tenants/" + tenantId + "/notice-bulletins/"
                + noticeId + "/approve?institutionId=" + institutionId, principalToken,
                JSON.writeValueAsString(Map.of("reason", "Independent C11 notice approval")), Map.of());
        if (approved.statusCode() != 200) return httpOutcome(approved, "C18", "Independent notice approval failed.");
        HttpResponse<String> published = request("POST", "/api/tenants/" + tenantId + "/notice-bulletins/"
                + noticeId + "/publish?institutionId=" + institutionId, tenantAdminToken, null, Map.of());
        if (published.statusCode() != 200) return httpOutcome(published, "C18", "First notice publish failed.");
        return Outcome.pass(published.statusCode(), "noticeId=" + noticeId + "; approvedByDifferentUser=true; published=true");
    }

    private Outcome suspendTenantAndAssertRefusal() throws Exception {
        HttpResponse<String> suspended = request("POST", "/api/platform/tenants/" + tenantId + "/suspension",
                platformToken, JSON.writeValueAsString(Map.of("reason", "C11 suspension security assertion")),
                Map.of("Idempotency-Key", "c11-suspend-" + runId,
                        "If-Match", tenantRowVersion == null ? "\"1\"" : "\"" + tenantRowVersion + "\""));
        if (suspended.statusCode() != 200) return httpOutcome(suspended, "C1", "Tenant suspension failed.");
        JsonNode body = JSON.readTree(suspended.body());
        if (body.hasNonNull("rowVersion")) tenantRowVersion = body.get("rowVersion").asInt();
        HttpResponse<String> refused = request("GET", "/api/tenants/" + tenantId + "/dashboard/summary",
                tenantAdminToken, null, Map.of());
        boolean plain = refused.statusCode() >= 400 && refused.statusCode() < 500
                && refused.body().toLowerCase().contains("suspend")
                && (refused.body().toLowerCase().contains("contact") || refused.body().toLowerCase().contains("admin"));
        if (!plain) return Outcome.fail(refused.statusCode(), "Suspended tenant user was not refused with a plain suspension message.",
                "Verify tenant-state enforcement and user-facing error copy. Do not bypass the suspended-state guard.",
                "C1 platform lifecycle owner and security owner");
        return Outcome.pass(refused.statusCode(), "tenantState=" + text(body, "state")
                + "; tenantDashboardRefused=true; plainSuspensionMessage=true; message=" + safeEvidence(refused.body()));
    }

    private Outcome renewTenant() throws Exception {
        HttpResponse<String> settings = request("GET", "/api/platform/tenants/" + tenantId + "/settings",
                platformToken, null, Map.of());
        if (settings.statusCode() != 200) return httpOutcome(settings, "C1", "Tenant renewal settings could not be read.");
        HttpResponse<String> invoices = request("GET", "/api/platform/invoices?tenantId=" + tenantId,
                platformToken, null, Map.of());
        if (invoices.statusCode() != 200) return httpOutcome(invoices, "C1", "Tenant invoice history could not be read.");
        HttpResponse<String> renewal = request("POST", "/api/platform/invoices", platformToken,
                JSON.writeValueAsString(Map.of("tenantId", tenantId,
                        "periodStart", LocalDate.now().toString(),
                        "periodEnd", LocalDate.now().plusDays(30).toString(),
                        "subtotalAmount", "1.00", "currencyCode", "INR")),
                Map.of("Idempotency-Key", "c11-renewal-invoice-" + runId));
        if (renewal.statusCode() != 201) return httpOutcome(renewal, "C1", "Renewal-period invoice creation failed.");
        renewalInvoiceId = text(JSON.readTree(renewal.body()), "invoiceId");
        if (blank(renewalInvoiceId)) return Outcome.fail(renewal.statusCode(), "Renewal invoice response omitted invoiceId.",
                "Check platform invoice response contract.", "C1 billing owner");
        HttpResponse<String> approval = request("POST", "/api/platform/invoices/" + renewalInvoiceId + "/approval",
                platformToken, null, Map.of("Idempotency-Key", "c11-renewal-approval-" + runId));
        if (approval.statusCode() < 200 || approval.statusCode() >= 300)
            return httpOutcome(approval, "C1", "Renewal invoice approval failed.");
        HttpResponse<String> payment = request("POST", "/api/platform/invoices/" + renewalInvoiceId + "/record-payment",
                platformToken, JSON.writeValueAsString(Map.of("paymentMode", "UPI",
                        "paymentReference", "C11-RENEW-" + runId)),
                Map.of("Idempotency-Key", "c11-renewal-payment-" + runId));
        if (payment.statusCode() < 200 || payment.statusCode() >= 300)
            return httpOutcome(payment, "C1", "Renewal invoice payment failed.");
        HttpResponse<String> reactivated = request("POST", "/api/platform/tenants/" + tenantId + "/reactivation",
                platformToken, null, Map.of());
        if (reactivated.statusCode() != 200) return httpOutcome(reactivated, "C1", "Tenant reactivation after renewal payment failed.");
        tenantReactivated = true;
        return new Outcome("BLOCKED", reactivated.statusCode(),
                "renewalInvoiceId=" + renewalInvoiceId + "; invoiceApproval=PASS; invoicePayment=PASS; tenantReactivated=true",
                "A renewal-period invoice was created, approved and paid, and the suspended tenant was reactivated. The branch has no HTTP renewal trigger and TenantSettingsResponse does not expose nextRenewalAt, so the test cannot prove that PlatformTenantRenewalService advanced the subscription period. The scheduled job is the only discovered renewal trigger.",
                "Expose a supported renewal operation or renewal-date readback, or arrange the scheduled renewal job in the local stack; then assert the paid renewal advances the next period.",
                "C1 platform billing/renewal owner");
    }

    private Outcome assertStudentPlanLimit() throws Exception {
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; the plan-limit request was not attempted.",
                "Resolve step 16 reactivation before testing the student quota boundary.", "C1 platform lifecycle owner");
        if (tenantStudentLimit == null || tenantStudentLimit < 1 || tenantStudentLimit > 5)
            return new Outcome("BLOCKED", null, "selectedPlanMaxStudents=" + tenantStudentLimit,
                    "The selected plan's maxStudents limit is not available or exceeds the safe C11 fixture ceiling of five.",
                    "Provide a low-cap plan fixture (maxStudents <= 5) for this tenant or a supported tenant-only plan override; C11 will not alter a global plan.",
                    "C1 plan owner and C4 student-onboarding owner");
        HttpResponse<String> directory = request("GET", "/api/tenants/" + tenantId + "/institutions/"
                + institutionId + "/students", tenantAdminToken, null, Map.of());
        if (directory.statusCode() != 200) return httpOutcome(directory, "C4", "Student directory count failed.");
        JsonNode students = JSON.readTree(directory.body());
        if (!students.isArray()) return Outcome.fail(directory.statusCode(), "Student directory response was not an array.",
                "Check StudentDetailsController.directory response.", "C4 owner");
        int count = students.size();
        if (count > tenantStudentLimit)
            return Outcome.fail(directory.statusCode(), "The tenant already has " + count + " students, above the selected plan limit " + tenantStudentLimit + ".",
                    "Check tenant quota enforcement and the plan assignment before attempting another student.", "C1 platform quota owner");
        while (count < tenantStudentLimit) {
            Map<String,Object> next = new LinkedHashMap<>();
            next.put("institutionId", institutionId);
            next.put("fullName", "C11 Limit Student " + count);
            next.put("admissionDate", LocalDate.now().toString());
            next.put("sectionId", sectionId);
            next.put("academicSessionId", academicSessionId);
            next.put("createLogin", false);
            next.put("rollNumber", "C11-LIMIT-" + count);
            next.put("admissionNumber", "C11-LIMIT-" + runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 6) + count);
            HttpResponse<String> add = request("POST", "/api/tenants/" + tenantId + "/students",
                    tenantAdminToken, JSON.writeValueAsString(next), Map.of());
            if (add.statusCode() != 201) return Outcome.blocked(add.statusCode(),
                    "The plan's reported maxStudents was " + tenantStudentLimit + " but the directory contained " + count
                            + " records; filling the remaining seats was refused before reaching the limit.",
                    "Check plan quota semantics and import-created student count, then rerun step 17.", "C1/C4 owners");
            count++;
        }
        Map<String,Object> extra = new LinkedHashMap<>();
        extra.put("institutionId", institutionId);
        extra.put("fullName", "C11 Over Limit Student");
        extra.put("admissionDate", LocalDate.now().toString());
        extra.put("sectionId", sectionId);
        extra.put("academicSessionId", academicSessionId);
        extra.put("createLogin", false);
        extra.put("rollNumber", "C11-OVER");
        extra.put("admissionNumber", "C11-OVER-" + runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 8));
        HttpResponse<String> denied = request("POST", "/api/tenants/" + tenantId + "/students",
                tenantAdminToken, JSON.writeValueAsString(extra), Map.of());
        boolean limitMessage = denied.statusCode() >= 400 && denied.statusCode() < 500
                && (denied.body().toLowerCase().contains("limit") || denied.body().toLowerCase().contains("quota")
                || denied.body().toLowerCase().contains("maximum"));
        if (!limitMessage) return Outcome.fail(denied.statusCode(), "The next student was not refused with a plan-limit message at maxStudents=" + tenantStudentLimit + ".",
                "Check TenantQuotaService.checkStudentCapacity and the selected plan limit.", "C1 platform quota owner and C4 student owner");
        return Outcome.pass(denied.statusCode(), "studentCountAtLimit=" + count + "; maxStudents=" + tenantStudentLimit
                + "; nextStudentRefused=true; message=" + safeEvidence(denied.body()));
    }

    private Outcome requestAndApproveTenantExport() throws Exception {
        HttpResponse<String> requested = request("POST", "/api/platform/tenants/" + tenantId + "/export",
                platformToken, null, Map.of("Idempotency-Key", "c11-export-" + runId));
        if (requested.statusCode() != 200) return httpOutcome(requested, "C1", "Tenant export request failed.");
        JsonNode requestBody = JSON.readTree(requested.body());
        exportRequestId = text(requestBody, "exportRequestId");
        if (blank(exportRequestId)) return Outcome.fail(requested.statusCode(), "Export response omitted exportRequestId.",
                "Check ExportRequestResponse.", "C1 owner");

        int requesterVersion = requestBody.path("rowVersion").asInt(1);
        HttpResponse<String> selfApproval = request("POST", "/api/platform/export-requests/" + exportRequestId + "/decision",
                platformToken, JSON.writeValueAsString(Map.of("decision", "APPROVED",
                        "remark", "C11 requester self-approval denial check")),
                Map.of("If-Match", "\"" + requesterVersion + "\""));
        boolean selfApprovalDenied = selfApproval.statusCode() == 401 || selfApproval.statusCode() == 403;
        if (!selfApprovalDenied)
            return Outcome.fail(selfApproval.statusCode(),
                    "The export requester/platform owner was not refused when attempting to approve their own request.",
                    "Require TENANT_EXPORT_APPROVE separation and reject requester self-approval in PlatformDataProtectionService.decideExportRequest.",
                    "C1 Data Protection owner and platform security owner");

        String dpoUsername = System.getenv("EDU360_C11_DPO_USERNAME");
        String dpoPassword = System.getenv("EDU360_C11_DPO_PASSWORD");
        if (blank(dpoUsername) || blank(dpoPassword))
            return new Outcome("BLOCKED", selfApproval.statusCode(),
                    "exportRequestId=" + exportRequestId + "; requesterSelfApprovalDenied=true",
                    "The requester was refused, but a separate DPO platform identity is not configured for approval.",
                    "Set EDU360_C11_DPO_USERNAME and EDU360_C11_DPO_PASSWORD to a different local Data Protection Officer account.",
                    "Platform Data Protection Officer and C1 owner");
        if (dpoUsername.equalsIgnoreCase(platformOwnerUsername))
            return Outcome.fail(selfApproval.statusCode(), "The configured DPO username is the same as the export requester.",
                    "Configure a distinct DPO account; requester self-approval is forbidden.", "Platform DPO owner");

        String dpoToken = token(PLATFORM_REALM, dpoUsername, dpoPassword);
        HttpResponse<String> dpoRead = request("GET", "/api/platform/export-requests/" + exportRequestId,
                dpoToken, null, Map.of());
        if (dpoRead.statusCode() != 200) return httpOutcome(dpoRead, "C1", "DPO could not read the export request.");
        int version = JSON.readTree(dpoRead.body()).path("rowVersion").asInt(1);
        HttpResponse<String> decision = request("POST", "/api/platform/export-requests/" + exportRequestId + "/decision",
                dpoToken, JSON.writeValueAsString(Map.of("decision", "APPROVED",
                        "remark", "C11 tenant-only export approval")), Map.of("If-Match", "\"" + version + "\""));
        if (decision.statusCode() != 200) return httpOutcome(decision, "C1", "Separate DPO export approval failed.");
        JsonNode approved = JSON.readTree(decision.body());
        if (!"APPROVED".equalsIgnoreCase(text(approved, "status")))
            return Outcome.fail(decision.statusCode(), "DPO decision response did not become APPROVED.",
                    "Check platform export decision state transition.", "C1 DPO workflow owner");

        long deadline = System.nanoTime() + Duration.ofSeconds(150).toNanos();
        JsonNode exportStatus = approved;
        while (System.nanoTime() < deadline) {
            HttpResponse<String> status = request("GET", "/api/platform/export-requests/" + exportRequestId,
                    dpoToken, null, Map.of());
            if (status.statusCode() != 200) return httpOutcome(status, "A5", "DPO export status poll failed.");
            exportStatus = JSON.readTree(status.body());
            String state = text(exportStatus, "status");
            if ("READY".equalsIgnoreCase(state)) break;
            if ("FAILED".equalsIgnoreCase(state) || "EXPIRED".equalsIgnoreCase(state))
                return Outcome.fail(status.statusCode(), "Approved tenant export entered terminal status " + state + ".",
                        "Inspect the A5 ExportJob and platform audit event; do not bypass tenant scoping.",
                        "A5 export worker owner and C1 Data Protection owner");
            Thread.sleep(3000);
        }
        if (!"READY".equalsIgnoreCase(text(exportStatus, "status")))
            return Outcome.blocked(200, "The DPO approved the request, but the scheduled A5 ExportJob did not make it READY within 150 seconds. Current status="
                    + text(exportStatus, "status"),
                    "Confirm ExportJob is enabled and its scheduled poll has run; rerun step 18 after the export is READY.",
                    "A5 export worker owner and C1 Data Protection owner");

        HttpResponse<byte[]> archive = requestBytes("GET", "/api/platform/export-requests/" + exportRequestId + "/download",
                dpoToken, Map.of());
        if (archive.statusCode() != 200)
            return Outcome.fail(archive.statusCode(), "READY export could not be downloaded through PlatformExportController.",
                    "Check the 24-hour export download window and file-storage reference.", "C1 Data Protection owner");
        String verification = verifyTenantExportArchive(archive.body(), tenantId, institutionId);
        if (verification.startsWith("FAIL:"))
            return Outcome.fail(archive.statusCode(), verification.substring(5),
                    "Correct the A5 archive builder so every app-table row and document belongs only to the requested tenant.",
                    "A5 export archive owner and C1 Data Protection owner");
        return Outcome.pass(archive.statusCode(), "exportRequestId=" + exportRequestId
                + "; requesterSelfApprovalRefused=true; dpoUserDistinct=true"
                + "; dpoDecision=APPROVED; exportStatus=READY; archiveBytes=" + archive.body().length
                + "; " + verification);
    }

    private Outcome runPayrollWithSecondApprover() throws Exception {
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; payroll cannot be attempted.",
                "Resolve step 16 reactivation before running payroll.", "C1 platform lifecycle owner");
        if (blank(teacherStaffId) || blank(teacherToken))
            return Outcome.blocked("Teacher staff record or teacher token is unavailable.",
                    "Complete step 6 teacher onboarding before payroll.", "C3 owner");
        Outcome principalReady = ensurePrincipalToken();
        if (!"PASS".equals(principalReady.status)) return principalReady;
        if (!blank(salaryApprovalRequestId)) {
            HttpResponse<String> salaryDecision = request("POST", "/api/tenants/" + tenantId
                    + "/approval-requests/" + salaryApprovalRequestId + "/decisions", principalToken,
                    JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED",
                            "remark", "Independent C11 salary assignment approval")), Map.of());
            if (salaryDecision.statusCode() != 200)
                return httpOutcome(salaryDecision, "C3", "Independent salary assignment approval failed.");
        }
        String payrollBase = "/api/tenants/" + tenantId + "/institutions/" + institutionId + "/payroll";
        HttpResponse<String> draft = request("POST", payrollBase + "/drafts", tenantAdminToken,
                JSON.writeValueAsString(Map.of("month", java.time.YearMonth.now().toString())), Map.of());
        if (draft.statusCode() != 201) return httpOutcome(draft, "C3", "Payroll draft creation failed.");
        payrollRunId = text(JSON.readTree(draft.body()), "payrollRunId");
        if (blank(payrollRunId)) return Outcome.fail(draft.statusCode(), "Payroll draft response omitted payrollRunId.",
                "Check PayrollRunPreview.", "C3 owner");
        JsonNode draftBody = JSON.readTree(draft.body());
        if (draftBody.path("lines").isArray() && draftBody.path("lines").isEmpty())
            return Outcome.blocked(draft.statusCode(), "Payroll draft contains no staff lines after salary setup.",
                    "Confirm the teacher has an approved salary assignment and active institution staff assignment.", "C3 owner");
        HttpResponse<String> submitted = request("POST", payrollBase + "/drafts/" + payrollRunId + "/submit",
                tenantAdminToken, null, Map.of());
        if (submitted.statusCode() != 200) return httpOutcome(submitted, "C3", "Payroll submission failed.");
        HttpResponse<String> inbox = request("GET", "/api/tenants/" + tenantId + "/approvals/inbox",
                principalToken, null, Map.of());
        if (inbox.statusCode() != 200) return httpOutcome(inbox, "C3", "Payroll approver inbox could not be read.");
        JsonNode items = JSON.readTree(inbox.body()).path("items");
        String approvalId = null;
        if (items.isArray()) for (JsonNode item : items) {
            if (payrollRunId.equals(text(item, "subjectId")) && "PAYROLL_RUN".equalsIgnoreCase(text(item, "subjectType"))) {
                approvalId = text(item, "approvalRequestId");
                break;
            }
        }
        if (blank(approvalId)) return Outcome.blocked(inbox.statusCode(), "Payroll was submitted but the separately authenticated Principal did not receive a PAYROLL_RUN approval inbox item.",
                "Check the PayrollWorkflowService approver-role routing and active Principal role assignment; do not substitute the preparer's identity.",
                "C3 payroll owner and approval-routing owner");
        HttpResponse<String> selfDecision = request("POST", "/api/tenants/" + tenantId + "/approval-requests/"
                + approvalId + "/decisions", tenantAdminToken,
                JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED",
                        "remark", "C11 payroll self-approval security assertion")), Map.of());
        if (selfDecision.statusCode() != 400 && selfDecision.statusCode() != 403)
            return Outcome.fail(selfDecision.statusCode(), "Payroll preparer was not refused when approving their own run.",
                    "Enforce payroll separation of duties; do not bypass the approval guard.", "C3 payroll owner");
        HttpResponse<String> decision = request("POST", "/api/tenants/" + tenantId + "/approval-requests/"
                + approvalId + "/decisions", principalToken,
                JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED",
                        "remark", "Independent C11 payroll approval")), Map.of());
        if (decision.statusCode() != 200) return httpOutcome(decision, "C3", "Second-person payroll approval failed.");
        HttpResponse<String> locked = request("POST", payrollBase + "/drafts/" + payrollRunId + "/lock",
                tenantAdminToken, null, Map.of());
        if (locked.statusCode() != 200) return httpOutcome(locked, "C3", "Approved payroll run could not be locked.");
        HttpResponse<String> generated = request("POST", payrollBase + "/drafts/" + payrollRunId + "/payslips",
                tenantAdminToken, null, Map.of());
        if (generated.statusCode() != 200) return httpOutcome(generated, "C3", "Payroll payslip generation failed.");
        HttpResponse<String> ownSlip = request("GET", payrollBase + "/drafts/" + payrollRunId + "/my-payslip",
                teacherToken, null, Map.of());
        if (ownSlip.statusCode() != 200) return httpOutcome(ownSlip, "C3", "Teacher could not read their own payslip.");
        return Outcome.pass(ownSlip.statusCode(), "payrollRunId=" + payrollRunId + "; approvalRequestId=" + approvalId
                + "; preparerSelfApprovalRefused=true; secondApprover=Principal; payslipsGenerated="
                + text(JSON.readTree(generated.body()), "generated") + "; teacherOwnPayslip=PASS");
    }

    private Outcome runPromotionPreviewApplyAndUndo() throws Exception {
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; promotion cannot be attempted.",
                "Resolve step 16 reactivation before running year-end promotion.", "C1 platform lifecycle owner");
        if (blank(studentId) || blank(enrollmentId))
            return Outcome.blocked("The C11 Student profile/enrollment from step 7 is unavailable.",
                    "Complete student creation and enrollment before year-end promotion.", "C4 owner");
        Outcome principalReady = ensurePrincipalToken();
        if (!"PASS".equals(principalReady.status)) return principalReady;

        HttpResponse<String> targetSession = request("POST", "/api/tenants/" + tenantId + "/academic-sessions",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "sessionLabel", "C11N" + runId.replaceAll("[^A-Za-z0-9]", "").substring(0, 8),
                        "startDate", LocalDate.now().plusDays(366).toString(),
                        "endDate", LocalDate.now().plusDays(730).toString(),
                        "academicYear", LocalDate.now().getYear() + 1, "status", "PLANNED")), Map.of());
        if (targetSession.statusCode() != 201) return httpOutcome(targetSession, "C2", "Next academic session creation for promotion failed.");
        String nextSessionId = text(JSON.readTree(targetSession.body()), "academicSessionId");
        promotionTargetSessionId = nextSessionId;
        if (blank(nextSessionId)) return Outcome.fail(targetSession.statusCode(), "Next academic session response omitted academicSessionId.",
                "Check MasterCalendarController.createAcademicSession.", "C2 owner");

        if (type.equals("SCHOOL")) {
            HttpResponse<String> sameClassSection = request("POST", "/api/tenants/" + tenantId + "/institutions/"
                    + institutionId + "/sections", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("academicSessionId", nextSessionId, "classId", classId,
                            "sectionName", "A", "capacity", 30)), Map.of());
            if (sameClassSection.statusCode() != 201) return httpOutcome(sameClassSection, "C2", "Next-year same-class section creation failed.");
            HttpResponse<String> nextClass = request("POST", "/api/tenants/" + tenantId + "/institutions/"
                    + institutionId + "/classes", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("className", "C11 Next Class", "displayOrder", 2)), Map.of());
            if (nextClass.statusCode() != 201) return httpOutcome(nextClass, "C2", "Next school class creation failed.");
            String nextClassId = text(JSON.readTree(nextClass.body()), "classId");
            promotionTargetClassId = nextClassId;
            HttpResponse<String> nextSection = request("POST", "/api/tenants/" + tenantId + "/institutions/"
                    + institutionId + "/sections", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("academicSessionId", nextSessionId, "classId", nextClassId,
                            "sectionName", "A", "capacity", 30)), Map.of());
            if (nextSection.statusCode() != 201) return httpOutcome(nextSection, "C2", "Next class section creation failed.");
            promotionTargetSectionId = text(JSON.readTree(nextSection.body()), "sectionId");
            if (blank(promotionTargetSectionId)) return Outcome.fail(nextSection.statusCode(),
                    "Next School Section response omitted sectionId.", "Check SectionResponse.", "C2 owner");
        } else {
            HttpResponse<String> nextProgramYear = request("POST", "/api/tenants/" + tenantId + "/institutions/"
                    + institutionId + "/programs/" + programId + "/years", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("yearNumber", 2, "label", "Year 2")), Map.of());
            if (nextProgramYear.statusCode() != 201) return httpOutcome(nextProgramYear, "C2", "Next college Program Year creation failed.");
            String nextProgramYearId = text(JSON.readTree(nextProgramYear.body()), "programYearId");
            promotionTargetProgramYearId = nextProgramYearId;
            HttpResponse<String> nextSemester = request("POST", "/api/tenants/" + tenantId + "/institutions/" + institutionId
                    + "/program-years/" + nextProgramYearId + "/semesters", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("semesterNumber", 1, "label", "Semester 1",
                            "startDate", LocalDate.now().plusDays(366).toString(),
                            "endDate", LocalDate.now().plusDays(548).toString())), Map.of());
            if (nextSemester.statusCode() != 201) return httpOutcome(nextSemester, "C2", "Next Program Year Semester 1 creation failed.");
            String nextSemesterId = text(JSON.readTree(nextSemester.body()), "semesterId");
            promotionTargetSemesterId = nextSemesterId;
            HttpResponse<String> nextSection = request("POST", "/api/tenants/" + tenantId + "/institutions/" + institutionId
                    + "/sections", tenantAdminToken,
                    JSON.writeValueAsString(Map.of("academicSessionId", nextSessionId, "semesterId", nextSemesterId,
                            "sectionName", "C11-A", "capacity", 30)), Map.of());
            if (nextSection.statusCode() != 201) return httpOutcome(nextSection, "C2", "Next Program Year section creation failed.");
            promotionTargetSectionId = text(JSON.readTree(nextSection.body()), "sectionId");
            if (blank(promotionTargetSectionId)) return Outcome.fail(nextSection.statusCode(),
                    "Next College Section response omitted sectionId.", "Check SectionResponse.", "C2 owner");
        }

        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/promotion-runs",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "fromSessionId", academicSessionId, "toSessionId", nextSessionId)), Map.of());
        if (created.statusCode() != 201) return httpOutcome(created, "C15", "Promotion run creation failed.");
        promotionRunId = text(JSON.readTree(created.body()), "promotionRunId");
        if (blank(promotionRunId)) return Outcome.fail(created.statusCode(), "Promotion run response omitted promotionRunId.",
                "Check PromotionRunResponse.", "C15 owner");
        HttpResponse<String> preview = request("GET", "/api/tenants/" + tenantId + "/promotion-runs/"
                + promotionRunId + "/preview", tenantAdminToken, null, Map.of());
        if (preview.statusCode() != 200) return httpOutcome(preview, "C15", "Promotion preview failed.");

        JsonNode sections = JSON.readTree(preview.body()).path("sections");
        JsonNode studentDecision = null;
        if (sections.isArray()) for (JsonNode section : sections) {
            JsonNode decisions = section.path("students");
            if (decisions.isArray()) for (JsonNode candidate : decisions) {
                if (studentId.equals(text(candidate, "studentProfileId"))) {
                    studentDecision = candidate;
                    break;
                }
            }
            if (studentDecision != null) break;
        }
        if (studentDecision == null)
            return Outcome.blocked(preview.statusCode(), "Promotion preview did not include the C11 student's enrollment.",
                    "Confirm the student remains actively enrolled in the source session and C15 includes that enrollment in its preview.",
                    "C4/C15 owners");
        String previewDecision = text(studentDecision, "decision");
        String targetSection = text(studentDecision, "targetSectionId");
        if (!"PROMOTE".equalsIgnoreCase(previewDecision))
            return Outcome.blocked(preview.statusCode(), "The C11 student's promotion preview decision is " + previewDecision
                    + ", not PROMOTE. PromotionPreviewService requires a result plus a PUBLISHED result_publication before it can derive a passing promotion decision.",
                    "Publish the student's final result through the supported C15 results workflow, then rerun C11. The current ResultPublicationController has no initial result/publication POST route (only exam/publication reads, withdraw and republish).",
                    "C15 result/promotion owner and C6 examination/results owner");
        if (blank(targetSection))
            return Outcome.blocked(preview.statusCode(), "The PROMOTE preview omitted targetSectionId for the C11 student.",
                    "Correct the C15 target-section mapping for this institution type before applying promotion.",
                    "C15 promotion owner and C2 structure owner");
        if (type.equals("COLLEGE") && blank(promotionTargetProgramYearId))
            return Outcome.blocked(preview.statusCode(), "The College promotion target Program Year was not created.",
                    "Complete C2 Program Year and Semester 1 setup before applying promotion.", "C2 owner");
        if (type.equals("SCHOOL") && blank(promotionTargetClassId))
            return Outcome.blocked(preview.statusCode(), "The School promotion target Class was not created.",
                    "Complete C2 next-Class and Section setup before applying promotion.", "C2 owner");
        if (!targetSection.equals(promotionTargetSectionId))
            return Outcome.blocked(preview.statusCode(), "The C15 preview targetSectionId does not match the C11-created next-year section.",
                    "Align C15 target-section mapping with the C2-created next Class/Program Year section before applying promotion.",
                    "C15 promotion owner and C2 structure owner");

        HttpResponse<String> submitted = request("POST", "/api/tenants/" + tenantId + "/promotion-runs/"
                + promotionRunId + "/submission", tenantAdminToken, null, Map.of());
        if (submitted.statusCode() != 200) return httpOutcome(submitted, "C15", "Promotion run submission failed.");
        HttpResponse<String> decision = request("POST", "/api/tenants/" + tenantId + "/promotion-runs/"
                + promotionRunId + "/decisions", principalToken,
                JSON.writeValueAsString(Map.of("decision", "APPROVED", "comment", "Independent C11 promotion approval")), Map.of());
        if (decision.statusCode() != 200) return httpOutcome(decision, "C15", "Principal promotion approval failed.");
        HttpResponse<String> applied = request("POST", "/api/tenants/" + tenantId + "/promotion-runs/"
                + promotionRunId + "/execution", tenantAdminToken, null, Map.of());
        if (applied.statusCode() != 200) return httpOutcome(applied, "C15", "Promotion execution failed.");

        HttpResponse<String> roster = request("GET", "/api/tenants/" + tenantId + "/attendance/sections/"
                + targetSection + "/roster?institutionId=" + institutionId + "&date=" + LocalDate.now().plusDays(366),
                tenantAdminToken, null, Map.of());
        if (roster.statusCode() != 200) return httpOutcome(roster, "C6", "New-year attendance roster could not be read after promotion.");
        JsonNode rosterRows = JSON.readTree(roster.body());
        String promotedEnrollmentId = null;
        if (rosterRows.isArray()) for (JsonNode row : rosterRows) {
            if (studentId.equals(text(row, "student_profile_id"))) {
                promotedEnrollmentId = text(row, "enrollment_id");
                break;
            }
        }
        if (blank(promotedEnrollmentId))
            return Outcome.blocked(roster.statusCode(), "Promotion was applied, but the C11 student did not appear in the target section roster.",
                    "Verify C15 target enrollment creation and the targetSectionId returned by the student's preview.",
                    "C15/C6 owners");

        Map<String,Object> attendance = new LinkedHashMap<>();
        attendance.put("institutionId", institutionId);
        attendance.put("sectionId", targetSection);
        attendance.put("attendanceDate", LocalDate.now().plusDays(366).toString());
        attendance.put("sessionKind", "DAILY");
        attendance.put("notHeld", false);
        attendance.put("entries", List.of(Map.of("enrollmentId", promotedEnrollmentId, "status", "PRESENT")));
        HttpResponse<String> marked = request("POST", "/api/tenants/" + tenantId + "/attendance/sessions",
                tenantAdminToken, JSON.writeValueAsString(attendance), Map.of());
        if (marked.statusCode() != 201) return httpOutcome(marked, "C6", "New-year attendance creation failed.");

        HttpResponse<String> undo = request("POST", "/api/tenants/" + tenantId + "/promotion-runs/"
                + promotionRunId + "/undo", tenantAdminToken, null, Map.of());
        if (undo.statusCode() != 200) return httpOutcome(undo, "C15", "Promotion undo did not return its execution summary.");
        JsonNode undoBody = JSON.readTree(undo.body());
        String undoStatus = text(undoBody, "status");
        int blocked = undoBody.path("executionSummary").path("blocked").asInt(0);
        String undoMessage = text(undoBody, "message");
        if (!"PARTIAL_EXECUTED".equalsIgnoreCase(undoStatus) || blocked < 1
                || !undoMessage.toLowerCase().contains("attendance"))
            return Outcome.fail(undo.statusCode(), "Promotion undo did not report an attendance-based refusal for the applied C11 student's placement.",
                    "PromotionService.undoPromotionRun must preserve the target enrollment when attendance exists in the destination academic session.",
                    "C15 promotion owner and C6 attendance owner");
        HttpResponse<String> rosterAfterUndo = request("GET", "/api/tenants/" + tenantId + "/attendance/sections/"
                + targetSection + "/roster?institutionId=" + institutionId + "&date=" + LocalDate.now().plusDays(366),
                tenantAdminToken, null, Map.of());
        if (rosterAfterUndo.statusCode() != 200) return httpOutcome(rosterAfterUndo, "C6", "Could not verify the promoted student remains after undo refusal.");
        boolean remainsPromoted = false;
        JsonNode afterRows = JSON.readTree(rosterAfterUndo.body());
        if (afterRows.isArray()) for (JsonNode row : afterRows)
            if (studentId.equals(text(row, "student_profile_id"))) remainsPromoted = true;
        if (!remainsPromoted)
            return Outcome.fail(rosterAfterUndo.statusCode(), "The C11 student's target enrollment disappeared after the undo attempt.",
                    "Check C15 PromotionStudentTransactionService undo guard and target-session attendance enforcement.",
                    "C15 promotion owner");
        academicSessionId = nextSessionId;
        enrollmentId = promotedEnrollmentId;
        sectionId = targetSection;
        if (type.equals("COLLEGE")) {
            programYearId = promotionTargetProgramYearId;
            semesterId = promotionTargetSemesterId;
        } else {
            classId = promotionTargetClassId;
        }
        return Outcome.pass(undo.statusCode(), "promotionRunId=" + promotionRunId + "; previewDecision=PROMOTE; targetSessionId=" + promotionTargetSessionId
                + "; targetSectionId=" + promotionTargetSectionId + "; applied=true; newYearAttendance=true; undoStatus=" + undoStatus + "; blockedItems=" + blocked
                + "; studentStillInTargetSection=true; message=" + safeEvidence(undoMessage));
    }

    private Outcome verifyStudentAndParentPortals() throws Exception {
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; portal reads cannot be attempted.",
                "Resolve step 16 reactivation before testing student and parent portals.", "C1 platform lifecycle owner");
        if (blank(studentToken) || blank(studentId))
            return Outcome.blocked("The first student profile/login from step 7 is unavailable.",
                    "Complete student creation and login before testing student/parent portal isolation.", "C4 owner");
        HttpResponse<String> studentAttendance = request("GET", "/api/tenants/" + tenantId + "/portal/student/attendance",
                studentToken, null, Map.of());
        if (studentAttendance.statusCode() != 200) return httpOutcome(studentAttendance, "C4", "Student's own attendance portal read failed.");
        HttpResponse<String> studentTimetable = request("GET", "/api/tenants/" + tenantId + "/portal/student/timetable",
                studentToken, null, Map.of());
        if (studentTimetable.statusCode() != 200) return httpOutcome(studentTimetable, "C4", "Student's own timetable portal read failed.");
        String suffix = runId.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        parentEmail = "c11-portal-parent-" + suffix + "@example.test";
        parentMobile = "+9198" + suffix.replaceAll("[^0-9]", "").substring(0, 8);
        if (parentMobile.length() < 12) parentMobile = "+919876543214";
        Map<String,Object> parent = new LinkedHashMap<>();
        parent.put("userType", "GUARDIAN");
        parent.put("displayName", "C11 Lifecycle Parent");
        parent.put("email", parentEmail);
        parent.put("mobile", parentMobile);
        parent.put("initialRoleCode", type.equals("SCHOOL") ? "PARENT_SCHOOL" : "PARENT_COLLEGE");
        parent.put("scopeType", "INSTITUTION");
        parent.put("institutionId", institutionId);
        HttpResponse<String> createdParent = request("POST", "/api/tenants/" + tenantId + "/users",
                tenantAdminToken, JSON.writeValueAsString(parent), Map.of());
        if (createdParent.statusCode() != 201) return httpOutcome(createdParent, "C4", "Parent/guardian account creation failed.");
        String parentUserId = text(JSON.readTree(createdParent.body()), "userAccountId");
        String parentTemporary = text(JSON.readTree(createdParent.body()), "temporaryPassword");
        if (blank(parentUserId) || blank(parentTemporary))
            return Outcome.fail(createdParent.statusCode(), "Parent user response omitted account ID or temporary password.",
                    "Check CreateUserResponse.", "C4 owner");
        parentToken = changePasswordAndGetToken(realm, parentEmail, parentTemporary);
        if (blank(parentToken)) return Outcome.fail(createdParent.statusCode(), "Parent could not complete a fresh Keycloak login.",
                "Verify guardian account realm and password change.", "C1/C4 owners");
        HttpResponse<String> link = request("POST", "/api/tenants/" + tenantId + "/students/" + studentId
                + "/guardian-links", tenantAdminToken,
                JSON.writeValueAsString(Map.of("fullName", "C11 Lifecycle Parent", "mobile", parentMobile,
                        "email", parentEmail, "relationship", "Mother", "isPrimary", true)), Map.of());
        if (link.statusCode() != 201) return httpOutcome(link, "C4", "Guardian link creation failed.");
        JsonNode linkBody = JSON.readTree(link.body());
        guardianLinkId = text(linkBody, "studentGuardianLinkId");
        String linkStatus = text(linkBody, "status");
        HttpResponse<String> children = request("GET", "/api/tenants/" + tenantId + "/guardian/children",
                parentToken, null, Map.of());
        if (children.statusCode() != 200) return httpOutcome(children, "C4", "Parent linked-children portal read failed.");
        JsonNode childList = JSON.readTree(children.body());
        boolean ownChildVisible = false, otherChildVisible = false;
        if (childList.isArray()) for (JsonNode child : childList)
            if (studentId.equals(text(child, "studentProfileId"))) ownChildVisible = true;
        HttpResponse<String> directory = request("GET", "/api/tenants/" + tenantId + "/institutions/"
                + institutionId + "/students", tenantAdminToken, null, Map.of());
        if (directory.statusCode() != 200) return httpOutcome(directory, "C4", "Student directory read for parent-isolation fixture failed.");
        JsonNode directoryRows = JSON.readTree(directory.body());
        if (directoryRows.isArray()) for (JsonNode row : directoryRows) {
            String candidate = text(row, "id");
            if (!blank(candidate) && !candidate.equals(studentId)) { otherStudentId = candidate; break; }
        }
        if (blank(otherStudentId)) {
            Map<String,Object> unrelated = new LinkedHashMap<>();
            unrelated.put("institutionId", institutionId);
            unrelated.put("fullName", "C11 Unlinked Student");
            unrelated.put("admissionDate", LocalDate.now().toString());
            unrelated.put("sectionId", sectionId);
            unrelated.put("academicSessionId", academicSessionId);
            unrelated.put("createLogin", false);
            unrelated.put("rollNumber", "C11-UNLINKED");
            unrelated.put("admissionNumber", "C11-UNLINKED-" + suffix.substring(0, 8));
            HttpResponse<String> createdOther = request("POST", "/api/tenants/" + tenantId + "/students",
                    tenantAdminToken, JSON.writeValueAsString(unrelated), Map.of());
            if (createdOther.statusCode() == 201) otherStudentId = text(JSON.readTree(createdOther.body()), "id");
        }
        if (blank(otherStudentId))
            return Outcome.blocked(children.statusCode(), "No second unlinked student could be created or found to prove that the parent sees only their own child.",
                    "Provide a second student in the same tenant within the plan limit, then rerun the parent isolation step.", "C4 owner");
        if (childList.isArray()) for (JsonNode child : childList)
            if (!studentId.equals(text(child, "studentProfileId"))) otherChildVisible = true;
        HttpResponse<String> ownFeed = request("GET", "/api/tenants/" + tenantId + "/portal/guardian/children/"
                + studentId + "/attendance", parentToken, null, Map.of());
        HttpResponse<String> otherFeed = request("GET", "/api/tenants/" + tenantId + "/portal/guardian/children/"
                + otherStudentId + "/attendance", parentToken, null, Map.of());
        forgedStudentId = UUID.randomUUID().toString();
        HttpResponse<String> forged = request("GET", "/api/tenants/" + tenantId + "/portal/guardian/children/"
                + forgedStudentId + "/attendance", parentToken, null, Map.of());
        boolean otherDenied = otherFeed.statusCode() == 403 || otherFeed.statusCode() == 404;
        boolean forgedDenied = forged.statusCode() == 403 || forged.statusCode() == 404;
        if (!otherDenied || !forgedDenied || otherChildVisible)
            return Outcome.fail(forged.statusCode(), "Parent could read an unlinked student or a forged student ID, or the children list included an unlinked child.",
                    "Enforce active guardian-child link scoping in GuardianLinkService.requireActiveGuardianChild.", "C4 privacy/security owner");
        if (!"ACTIVE".equalsIgnoreCase(linkStatus) || !ownChildVisible || ownFeed.statusCode() != 200)
            return new Outcome("BLOCKED", ownFeed.statusCode(),
                    "parentUserId=" + parentUserId + "; guardianLinkId=" + guardianLinkId + "; linkStatus=" + linkStatus
                            + "; ownChildVisible=" + ownChildVisible + "; unlinkedChildDenied=" + otherDenied
                            + "; forgedStudentIdDenied=" + forgedDenied,
                    "The parent account was created and authenticated, and unlinked/forged student IDs were refused, but the guardian link is not ACTIVE or the parent cannot yet read the linked child.",
                    "Complete the supported guardian-link activation/verification workflow; the current GuardianLinkController exposes link creation and change approval but no explicit activation route.",
                    "C4 guardian-link owner");
        return Outcome.pass(ownFeed.statusCode(), "studentOwnAttendance=PASS; studentOwnTimetable=PASS; parentOwnChildVisible=true; unlinkedChildDenied=true; forgedStudentIdRefused=true; guardianLinkId=" + guardianLinkId);
    }

    private Outcome submitAndApproveCommunityPost() throws Exception {
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; community post cannot be attempted.",
                "Resolve step 16 reactivation before testing community approval.", "C1 platform lifecycle owner");
        Outcome principalReady = ensurePrincipalToken();
        if (!"PASS".equals(principalReady.status)) return principalReady;
        if (blank(teacherToken)) return Outcome.blocked("Teacher token from step 6 is unavailable.",
                "Complete step 6 teacher onboarding before submitting the community post.", "C3/C18 owners");
        Map<String,Object> post = new LinkedHashMap<>();
        post.put("institutionId", institutionId);
        post.put("text", "C11 lifecycle community post " + runId);
        post.put("audienceKind", "INSTITUTION");
        post.put("audienceTargetId", null);
        post.put("fileIds", List.of());
        post.put("studentTags", List.of());
        post.put("direct", false);
        post.put("photoConsentDeclaration", false);
        HttpResponse<String> created = request("POST", "/api/tenants/" + tenantId + "/community/posts",
                teacherToken, JSON.writeValueAsString(post), Map.of());
        if (created.statusCode() != 200) return httpOutcome(created, "C18", "Teacher community post submission failed.");
        JsonNode body = JSON.readTree(created.body());
        communityPostId = text(body, "postId");
        if (blank(communityPostId) || !"PENDING_APPROVAL".equalsIgnoreCase(text(body, "status")))
            return Outcome.fail(created.statusCode(), "Community post was not submitted into PENDING_APPROVAL.",
                    "Check CommunityService.createPost and the community approval chain.", "C18 owner");
        HttpResponse<String> inbox = request("GET", "/api/tenants/" + tenantId + "/approvals/inbox",
                principalToken, null, Map.of());
        if (inbox.statusCode() != 200) return httpOutcome(inbox, "C18", "Independent community approver inbox could not be read.");
        String approvalId = null;
        JsonNode items = JSON.readTree(inbox.body()).path("items");
        if (items.isArray()) for (JsonNode item : items)
            if (communityPostId.equals(text(item, "subjectId")) && "COMMUNITY_POST".equalsIgnoreCase(text(item, "subjectType"))) {
                approvalId = text(item, "approvalRequestId"); break;
            }
        if (blank(approvalId)) return Outcome.blocked(inbox.statusCode(), "The post is pending approval but no independent approver inbox item was returned.",
                "Check the ref.approval_chain_step configuration for COMMUNITY_POST and the Principal role assignment.", "C18 owner");
        HttpResponse<String> decision = request("POST", "/api/tenants/" + tenantId + "/approval-requests/"
                + approvalId + "/decisions", principalToken,
                JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED", "remark", "Independent C11 community approval")), Map.of());
        if (decision.statusCode() != 200) return httpOutcome(decision, "C18", "Independent community approval failed.");
        HttpResponse<String> feed = request("GET", "/api/tenants/" + tenantId + "/community/feed?institutionId="
                + institutionId, studentToken, null, Map.of());
        if (feed.statusCode() != 200) return httpOutcome(feed, "C18", "Student community feed read failed after approval.");
        return Outcome.pass(feed.statusCode(), "communityPostId=" + communityPostId + "; author=teacher; approver=separate Principal; status=APPROVED");
    }

    private Outcome refuseTransferCertificateWithDues() throws Exception {
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; certificate request cannot be attempted.",
                "Resolve step 16 reactivation before testing the no-dues guard.", "C1 platform lifecycle owner");
        if (blank(studentId) || blank(enrollmentId))
            return Outcome.blocked("Student profile or enrollment ID from step 7 is unavailable.",
                    "Complete student creation and enrollment before requesting the transfer certificate.", "C4 owner");
        if (blank(feeHeadId) || blank(feePolicyId) || blank(academicSessionId) || blank(feeStructureId)
                || blank(secondApproverToken))
            return Outcome.blocked("The approved fee head/policy, academic session or second approver from step 11 is unavailable.",
                    "Complete step 11 fee setup and second-person approval before creating a separate unpaid transfer-dues assignment.",
                    "C8 owner and C11 owner");

        String base = "/api/tenants/" + tenantId + "/documents/certificates";
        HttpResponse<String> dues = request("GET", base + "/students/" + studentId + "/no-dues",
                tenantAdminToken, null, Map.of());
        if (dues.statusCode() != 200) return httpOutcome(dues, "C9", "Student no-dues status lookup failed.");
        JsonNode clearance = JSON.readTree(dues.body());

        Map<String,Object> duesStructure = new LinkedHashMap<>();
        duesStructure.put("institutionId", institutionId);
        duesStructure.put("academicSessionId", academicSessionId);
        duesStructure.put("programYearId", type.equals("COLLEGE") ? programYearId : null);
        duesStructure.put("classId", type.equals("SCHOOL") ? classId : null);
        duesStructure.put("semesterId", null);
        duesStructure.put("feePolicyId", feePolicyId);
        duesStructure.put("appliesFromDate", LocalDate.now().toString());
        duesStructure.put("lines", List.of(Map.of("feeHeadId", feeHeadId, "amount", new BigDecimal("500.00"))));
        duesStructure.put("installments", List.of(Map.of("installmentNo", 1,
                "dueDate", LocalDate.now().plusDays(30).toString(), "amount", new BigDecimal("500.00"))));
        HttpResponse<String> createdDuesStructure = request("POST", "/api/tenants/" + tenantId + "/fee-structures",
                tenantAdminToken, JSON.writeValueAsString(duesStructure), Map.of());
        if (createdDuesStructure.statusCode() != 200 && createdDuesStructure.statusCode() != 201)
            return httpOutcome(createdDuesStructure, "C8", "Separate unpaid transfer-dues fee structure creation failed.");
        String transferDuesStructureId = text(JSON.readTree(createdDuesStructure.body()), "feeStructureId");
        if (blank(transferDuesStructureId))
            return Outcome.fail(createdDuesStructure.statusCode(), "Transfer-dues fee structure response omitted feeStructureId.",
                    "Check FeeStructureService.create response.", "C8 owner");

        HttpResponse<String> submitted = request("POST", "/api/tenants/" + tenantId + "/fee-structures/"
                + transferDuesStructureId + "/submit", tenantAdminToken, null, Map.of());
        if (submitted.statusCode() != 200) return httpOutcome(submitted, "C8", "Transfer-dues fee structure submission failed.");
        String approvalRequestId = text(JSON.readTree(submitted.body()), "approvalRequestId");
        if (blank(approvalRequestId))
            return Outcome.fail(submitted.statusCode(), "Transfer-dues fee structure submission omitted approvalRequestId.",
                    "Check FeeStructureService.submit response.", "C8 owner");
        HttpResponse<String> approved = request("POST", "/api/tenants/" + tenantId + "/approval-requests/"
                + approvalRequestId + "/decisions", secondApproverToken,
                JSON.writeValueAsString(Map.of("stepNo", 1, "decision", "APPROVED",
                        "remark", "C11 independent approval for transfer-certificate dues")), Map.of());
        if (approved.statusCode() != 200)
            return httpOutcome(approved, "C8", "Independent approval of transfer-dues fee structure failed.");

        HttpResponse<String> assigned = request("POST", "/api/tenants/" + tenantId + "/fee-structures/"
                + transferDuesStructureId + "/assignments", tenantAdminToken,
                JSON.writeValueAsString(Map.of("enrollmentIds", List.of(enrollmentId))), Map.of());
        if (assigned.statusCode() != 200)
            return httpOutcome(assigned, "C8", "Unpaid transfer-dues fee assignment failed.");
        dues = request("GET", base + "/students/" + studentId + "/no-dues", tenantAdminToken, null, Map.of());
        if (dues.statusCode() != 200) return httpOutcome(dues, "C9", "Student no-dues status recheck failed.");
        clearance = JSON.readTree(dues.body());
        if (clearance.path("clear").asBoolean(true))
            return Outcome.fail(dues.statusCode(), "A newly approved and assigned unpaid fee structure did not make the student's no-dues status outstanding.",
                    "Check C8 fee assignment and C9 NoDuesVerificationService integration.", "C8/C9 owners");
        boolean feeDuesPresent = false;
        JsonNode duesItems = clearance.path("items");
        if (duesItems.isArray()) for (JsonNode item : duesItems) {
            if ("FEES".equalsIgnoreCase(text(item, "source"))
                    && "OUTSTANDING_FEE_INVOICE".equalsIgnoreCase(text(item, "code"))
                    && item.path("itemCount").asLong(0) > 0
                    && item.path("outstandingAmount").decimalValue().signum() > 0) {
                feeDuesPresent = true;
                break;
            }
        }
        if (!feeDuesPresent)
            return Outcome.fail(dues.statusCode(), "No-Dues was blocked for a reason other than the new outstanding fee installment.",
                    "Verify the C8 fee invoice read model returns OUTSTANDING_FEE_INVOICE for this student's unpaid installment.",
                    "C8 fee owner and C9 no-dues owner");

        HttpResponse<String> templates = request("GET", base + "/templates?institutionId=" + institutionId,
                tenantAdminToken, null, Map.of());
        if (templates.statusCode() != 200) return httpOutcome(templates, "C9", "Transfer-certificate template list failed.");
        String templateId = null;
        JsonNode templateRows = JSON.readTree(templates.body());
        if (templateRows.isArray()) for (JsonNode template : templateRows)
            if ("TRANSFER_CERTIFICATE".equalsIgnoreCase(text(template, "type"))) {
                templateId = text(template, "certificateTemplateId"); break;
            }
        if (blank(templateId)) {
            HttpResponse<String> createdTemplate = request("POST", base + "/templates?institutionId=" + institutionId,
                    tenantAdminToken, JSON.writeValueAsString(Map.of("type", "TRANSFER_CERTIFICATE",
                            "name", "C11 Transfer Certificate", "templateHtml",
                            "<html><body><h1>Transfer Certificate</h1><p>{{studentName}}</p></body></html>")), Map.of());
            if (createdTemplate.statusCode() != 201) return httpOutcome(createdTemplate, "C9", "Transfer-certificate template creation failed.");
            templateId = text(JSON.readTree(createdTemplate.body()), "certificateTemplateId");
        }
        if (blank(templateId)) return Outcome.fail(200, "Transfer-certificate template response omitted templateId.",
                "Check CertificateService.Template response.", "C9 owner");
        HttpResponse<String> requestCertificate = request("POST", base + "/requests", tenantAdminToken,
                JSON.writeValueAsString(Map.of("studentId", studentId, "templateId", templateId,
                        "reason", "C11 transfer certificate request while dues remain")), Map.of());
        if (requestCertificate.statusCode() != 201)
            return httpOutcome(requestCertificate, "C9", "Transfer certificate request did not create a pending request.");
        JsonNode certificateRequest = JSON.readTree(requestCertificate.body());
        String certificateRequestId = text(certificateRequest, "requestId");
        if (blank(certificateRequestId))
            certificateRequestId = text(certificateRequest, "certificateRequestId");
        if (blank(certificateRequestId))
            return Outcome.fail(requestCertificate.statusCode(), "Transfer certificate response omitted request ID.",
                    "Check CertificateService.Request response.", "C9 owner");
        if (!"NO_DUES_PENDING".equalsIgnoreCase(text(certificateRequest, "status")))
            return Outcome.fail(requestCertificate.statusCode(), "Certificate request was not held in NO_DUES_PENDING despite outstanding fees.",
                    "Check CertificateService.request and NoDuesVerificationService guard.", "C9 owner");

        Outcome principalReady = ensurePrincipalToken();
        if (!"PASS".equals(principalReady.status)) return principalReady;
        HttpResponse<String> approvalAttempt = request("POST", base + "/requests/" + certificateRequestId + "/approve",
                principalToken, null, Map.of());
        if (approvalAttempt.statusCode() != 200)
            return httpOutcome(approvalAttempt, "C9", "Independent Principal approval attempt did not return the pending no-dues state.");
        if (!"NO_DUES_PENDING".equalsIgnoreCase(text(JSON.readTree(approvalAttempt.body()), "status")))
            return Outcome.fail(approvalAttempt.statusCode(), "Principal approval changed the certificate request despite outstanding dues.",
                    "Keep the request in NO_DUES_PENDING until No-Dues clearance is clear or a separate authorised override is recorded.",
                    "C9 certificate owner and governance owner");

        HttpResponse<String> prepare = request("POST", base + "/requests/" + certificateRequestId + "/prepare",
                principalToken, null, Map.of());
        if (prepare.statusCode() != 400 || !prepare.body().toLowerCase().contains("approved"))
            return Outcome.fail(prepare.statusCode(), "Transfer certificate preparation was not refused while the request remained NO_DUES_PENDING.",
                    "CertificateService.prepare must refuse issuance until approval and no-dues clearance are complete.",
                    "C9 certificate owner");
        HttpResponse<String> issuances = request("GET", base + "/issuances?institutionId=" + institutionId,
                principalToken, null, Map.of());
        if (issuances.statusCode() != 200) return httpOutcome(issuances, "C9", "Could not verify that no transfer certificate was issued.");
        JsonNode issued = JSON.readTree(issuances.body());
        if (issued.isArray()) for (JsonNode item : issued)
            if (certificateRequestId.equals(text(item, "certificateRequestId")))
                return Outcome.fail(issuances.statusCode(), "An issuance exists for the transfer certificate request despite outstanding dues.",
                        "Recheck CertificateService.prepare and no-dues enforcement.", "C9 owner");
        return Outcome.pass(prepare.statusCode(), "studentId=" + studentId
                + "; transferDuesStructureId=" + transferDuesStructureId
                + "; certificateRequestId=" + certificateRequestId
                + "; requestStatus=NO_DUES_PENDING; independentPrincipalApproval=NO_DUES_PENDING"
                + "; preparationRefused=true; issuanceCreated=false; message=" + safeEvidence(prepare.body()));
    }

    private Outcome verifyLibraryFinePosting() throws Exception {
        // A fine goes to the fee account only when the school has a fee item of the type Library.
        HttpResponse<String> libraryHead = request("POST", "/api/tenants/" + tenantId + "/fee-heads", tenantAdminToken,
                JSON.writeValueAsString(Map.of("institutionId", institutionId, "name", "C16 Library fine", "category", "LIBRARY")), Map.of());
        if (libraryHead.statusCode() != 200 && libraryHead.statusCode() != 201)
            return httpOutcome(libraryHead, "C8", "Library fee item creation failed.");
        if (!tenantReactivated) return Outcome.blocked("Tenant was not reactivated after suspension; library circulation cannot be attempted.",
                "Resolve step 16 reactivation before testing library fine posting.", "C1 platform lifecycle owner");
        if (blank(studentUserId) || blank(studentToken))
            return Outcome.blocked("The first student login is unavailable for library circulation and fee-ledger verification.",
                    "Complete step 7 student onboarding first.", "C4 owner");
        HttpResponse<String> policy = request("GET", "/api/tenants/" + tenantId + "/library/fine-policy/member?institutionId="
                + institutionId, tenantAdminToken, null, Map.of());
        if (policy.statusCode() != 200) return httpOutcome(policy, "C18", "Library member fine policy read failed.");
        HttpResponse<String> configured = request("PUT", "/api/tenants/" + tenantId + "/library/fine-policy/member",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "memberType", "STUDENT", "gracePeriodDays", 0, "dailyAmount", 50,
                        "maximumAmount", 500, "maxRenewals", 0)), Map.of());
        if (configured.statusCode() != 200) return httpOutcome(configured, "C18", "Student library fine policy setup failed.");
        HttpResponse<String> book = request("POST", "/api/tenants/" + tenantId + "/library/catalog",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "isbn", "C11-" + runId, "title", "C11 Fine Test Book", "author", "EDU360",
                        "category", "REFERENCE", "copies", 1)), Map.of());
        if (book.statusCode() != 200) return httpOutcome(book, "C18", "Library test book creation failed.");
        libraryBookId = text(JSON.readTree(book.body()), "bookId");
        HttpResponse<String> copies = request("GET", "/api/tenants/" + tenantId + "/library/catalog/"
                + libraryBookId + "/copies?institutionId=" + institutionId, tenantAdminToken, null, Map.of());
        if (copies.statusCode() != 200) return httpOutcome(copies, "C18", "Library copy lookup failed.");
        JsonNode copyList = JSON.readTree(copies.body());
        if (!copyList.isArray() || copyList.isEmpty()) return Outcome.blocked(copies.statusCode(),
                "The library catalog did not expose the newly created copy.", "Check C18 catalog copy creation.", "C18 owner");
        libraryCopyId = text(copyList.get(0), "id");
        HttpResponse<String> issue = request("POST", "/api/tenants/" + tenantId + "/library/circulations",
                tenantAdminToken, JSON.writeValueAsString(Map.of("institutionId", institutionId,
                        "bookId", libraryBookId, "copyId", libraryCopyId, "borrowerUserId", studentUserId,
                        "borrowerRole", "STUDENT", "dueDate", LocalDate.now().toString())), Map.of());
        if (issue.statusCode() != 200) return httpOutcome(issue, "C18", "Library test circulation issue failed.");
        libraryCirculationId = text(JSON.readTree(issue.body()), "circulationId");
        HttpResponse<String> returned = request("POST", "/api/tenants/" + tenantId + "/library/circulations/"
                + libraryCirculationId + "/return?institutionId=" + institutionId,
                tenantAdminToken, null, Map.of());
        if (returned.statusCode() != 200) return httpOutcome(returned, "C18", "Library book return failed.");
        JsonNode returnBody = JSON.readTree(returned.body());
        String feePostingStatus = text(returnBody, "feePostingStatus");
        BigDecimal fineAssessed = returnBody.hasNonNull("fineAssessed")
                ? returnBody.get("fineAssessed").decimalValue() : BigDecimal.ZERO;
        if (fineAssessed.signum() <= 0)
            return new Outcome("BLOCKED", returned.statusCode(),
                    "circulationId=" + libraryCirculationId + "; fineAssessed=" + fineAssessed
                            + "; feePostingStatus=" + feePostingStatus + "; dueDate=" + LocalDate.now(),
                    "The real library circulation was issued and returned, but the database date calculation assessed no overdue fine because the API forbids a past due date at issue time. The C8 adapter is connected; a deterministic overdue clock is missing.",
                    "Provide a test-clock/overdue simulation hook or run this step after the due date; then assert the fine is posted once to the student fee account.",
                    "C18 library owner and C8 fee-adapter owner");
        HttpResponse<String> fines = request("GET", "/api/tenants/" + tenantId + "/library/fines?institutionId="
                + institutionId, tenantAdminToken, null, Map.of());
        if (fines.statusCode() != 200) return httpOutcome(fines, "C18", "Library fine register lookup failed.");
        JsonNode fineRows = JSON.readTree(fines.body());
        if (fineRows.isArray()) for (JsonNode fine : fineRows)
            if (libraryCirculationId.equals(text(fine, "circulation_id"))) libraryFineId = text(fine, "id");
        if (blank(libraryFineId)) return Outcome.fail(fines.statusCode(), "Return response assessed a fine but no fine register row exists for the circulation.",
                "Check CampusOperationsService.returnBook fine insert and libraryFines query.", "C18 owner");
        if (!"POSTED".equalsIgnoreCase(feePostingStatus))
            return Outcome.blocked(returned.statusCode(), "The library fine exists but the return response did not report C8 fee posting. feePostingStatus=" + feePostingStatus,
                    "Verify C8FeeAccountExtraChargeAdapter and student fee-account mapping.", "C8/C18 owners");
        HttpResponse<String> repeatedReturn = request("POST", "/api/tenants/" + tenantId + "/library/circulations/"
                + libraryCirculationId + "/return?institutionId=" + institutionId,
                tenantAdminToken, null, Map.of());
        boolean repeatedReturnHandled = repeatedReturn.statusCode() == 200
                || repeatedReturn.statusCode() == 400 || repeatedReturn.statusCode() == 409;
        if (!repeatedReturnHandled)
            return httpOutcome(repeatedReturn, "C18", "Repeated library return did not return a controlled already-returned or idempotent response.");
        if (blank(studentFeeAccountId)) {
            HttpResponse<String> accounts = request("GET", "/api/tenants/" + tenantId + "/me/student-fee-accounts",
                    studentToken, null, Map.of());
            if (accounts.statusCode() != 200) return httpOutcome(accounts, "C8", "Student fee account lookup for library fine verification failed.");
            JsonNode accountRows = JSON.readTree(accounts.body());
            if (accountRows.isArray() && !accountRows.isEmpty()) studentFeeAccountId = text(accountRows.get(0), "accountId");
        }
        if (blank(studentFeeAccountId)) return Outcome.blocked(returned.statusCode(), "Library fine posted but the student fee account ID is unavailable for ledger verification.",
                "Check C8 student fee-account self-service mapping.", "C8 owner");
        String ledgerPath = "/api/tenants/" + tenantId + "/student-fee-accounts/" + studentFeeAccountId + "/ledger";
        HttpResponse<String> ledger1 = request("GET", ledgerPath, studentToken, null, Map.of());
        if (ledger1.statusCode() != 200) return httpOutcome(ledger1, "C8", "Student fee ledger read after library fine posting failed.");
        HttpResponse<String> ledger2 = request("GET", ledgerPath, studentToken, null, Map.of());
        if (ledger2.statusCode() != 200) return httpOutcome(ledger2, "C8", "Repeated student fee ledger read failed.");
        // The student has one library fine in this run; the ledger shows a plain text, not the fine id.
        String narrative = "Library fine charge";
        int count1 = 0, count2 = 0;
        JsonNode entries1 = JSON.readTree(ledger1.body()).path("entries");
        JsonNode entries2 = JSON.readTree(ledger2.body()).path("entries");
        if (entries1.isArray()) for (JsonNode entry : entries1) if (narrative.equals(text(entry, "narrative"))) count1++;
        if (entries2.isArray()) for (JsonNode entry : entries2) if (narrative.equals(text(entry, "narrative"))) count2++;
        if (count1 != 1 || count2 != 1)
            return Outcome.fail(ledger2.statusCode(), "Library fine ledger narrative count was " + count1 + " then " + count2 + "; expected exactly one.",
                    "Check C8FeeAccountExtraChargeAdapter idempotency using LIBRARY_FINE and fineId.", "C8/C18 owners");
        return Outcome.pass(ledger2.statusCode(), "circulationId=" + libraryCirculationId + "; fineId=" + libraryFineId
                + "; fineAssessed=" + fineAssessed + "; feePostingStatus=POSTED; repeatedReturnHttp=" + repeatedReturn.statusCode() + "; repeatedReturnHandled=true; ledgerNarrativeCount=1 on both reads");
    }

    private String hmacSha256Hex(String secret, String rawBody) throws Exception {
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return java.util.HexFormat.of().formatHex(mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8)));
    }

    private String changePasswordAndGetToken(String tokenRealm, String email, String temporaryPassword) throws Exception {
        String temporaryToken = token(tokenRealm, email, temporaryPassword);
        String replacement = "C11-" + UUID.randomUUID().toString().replace("-", "") + "aA9!";
        HttpResponse<String> changed = request("POST", "/api/auth/change-password", temporaryToken,
                JSON.writeValueAsString(Map.of("currentPassword", temporaryPassword, "newPassword", replacement)), Map.of());
        if (changed.statusCode() < 200 || changed.statusCode() >= 300) return null;
        return token(tokenRealm, email, replacement);
    }

    private String token(String tokenRealm, String username, String password) throws Exception {
        String form = "client_id=edu360-frontend&grant_type=password&username=" + enc(username) + "&password=" + enc(password);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(KEYCLOAK + "/realms/" + tokenRealm + "/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("Keycloak token request returned HTTP " + response.statusCode());
        String accessToken = text(JSON.readTree(response.body()), "access_token");
        if (blank(accessToken)) throw new IOException("Keycloak response omitted access_token");
        return accessToken;
    }

    private HttpResponse<byte[]> requestBytes(String method, String path, String bearer,
            Map<String, String> headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(API + path))
                .header("Accept", "application/zip");
        if (!blank(bearer)) builder.header("Authorization", "Bearer " + bearer);
        headers.forEach(builder::header);
        builder.method(method, HttpRequest.BodyPublishers.noBody());
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private String verifyTenantExportArchive(byte[] archiveBytes, String expectedTenantId, String expectedInstitutionId) throws Exception {
        Set<String> entryNames = new HashSet<>();
        List<String> manifestDocumentPaths = new ArrayList<>();
        int tenantScopedTables = 0;
        int tenantRows = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archiveBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                entryNames.add(name);
                byte[] bytes = zip.readAllBytes();
                if (name.endsWith(".csv") && !name.equals("documents_manifest.csv")) {
                    List<List<String>> records = parseCsvRecords(new String(bytes, StandardCharsets.UTF_8));
                    if (records.isEmpty()) return "FAIL:Export table CSV " + name + " is empty.";
                    int tenantColumn = records.get(0).indexOf("tenant_id");
                    if (tenantColumn < 0) return "FAIL:Export table CSV " + name + " has no tenant_id column to verify isolation.";
                    tenantScopedTables++;
                    for (int row = 1; row < records.size(); row++) {
                        List<String> values = records.get(row);
                        if (tenantColumn >= values.size() || !expectedTenantId.equals(values.get(tenantColumn)))
                            return "FAIL:Export table CSV " + name + " contains a row whose tenant_id is not " + expectedTenantId + ".";
                        tenantRows++;
                    }
                } else if (name.equals("documents_manifest.csv")) {
                    List<List<String>> records = parseCsvRecords(new String(bytes, StandardCharsets.UTF_8));
                    if (!records.isEmpty()) {
                        int pathColumn = records.get(0).indexOf("archive_path");
                        int institutionColumn = records.get(0).indexOf("institution_id");
                        if (pathColumn < 0 || institutionColumn < 0)
                            return "FAIL:documents_manifest.csv omitted archive_path or institution_id.";
                        for (int row = 1; row < records.size(); row++) {
                            if (pathColumn >= records.get(row).size() || institutionColumn >= records.get(row).size())
                                return "FAIL:Document manifest row omitted archive_path or institution_id.";
                            String documentPath = records.get(row).get(pathColumn);
                            String documentInstitutionId = records.get(row).get(institutionColumn);
                            if (!documentPath.startsWith("documents/"))
                                return "FAIL:Document manifest contains an archive path outside documents/.";
                            if (!documentInstitutionId.isBlank() && !expectedInstitutionId.equals(documentInstitutionId))
                                return "FAIL:Document manifest contains a document from another institution in this standalone tenant.";
                            manifestDocumentPaths.add(documentPath);
                        }
                    }
                }
            }
        }
        if (tenantScopedTables == 0 || tenantRows == 0)
            return "FAIL:Export ZIP contained no tenant-scoped table rows to verify.";
        Set<String> actualDocumentPaths = new HashSet<>();
        for (String name : entryNames) if (name.startsWith("documents/")) actualDocumentPaths.add(name);
        if (!actualDocumentPaths.equals(new HashSet<>(manifestDocumentPaths)))
            return "FAIL:Export document files do not exactly match the tenant-filtered documents manifest.";
        if (!entryNames.contains("data_dictionary.md") || !entryNames.contains("documents_manifest.csv"))
            return "FAIL:Export ZIP is missing its data dictionary or document manifest.";
        return "tenantScopedTables=" + tenantScopedTables + "; tenantRowsVerified=" + tenantRows
                + "; documentFilesVerified=" + actualDocumentPaths.size() + "; tenantIdOnly=true";
    }

    private static List<List<String>> parseCsvRecords(String csv) {
        List<List<String>> records = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < csv.length(); i++) {
            char ch = csv.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (ch == ',' && !quoted) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if ((ch == '\n' || ch == '\r') && !quoted) {
                if (ch == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) records.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            records.add(row);
        }
        return records;
    }

    private HttpResponse<String> request(String method, String path, String bearer, String body,
            Map<String, String> headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(API + path)).header("Accept", "application/json");
        if (!blank(bearer)) builder.header("Authorization", "Bearer " + bearer);
        headers.forEach(builder::header);
        if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private Outcome httpOutcome(HttpResponse<String> response, String chunk, String what) {
        String fields = safeFields(response.body());
        String reason = fields.isBlank() ? "HTTP " + response.statusCode() : fields;
        boolean missing = response.statusCode() == 404;
        return new Outcome(missing ? "BLOCKED" : "FAIL", response.statusCode(), reason,
                what + " Response: " + reason,
                missing ? "Route is missing; verify the exact path in " + chunk + " and record it as an OPEN endpoint."
                        : "Inspect the response and correct the request or dependency, then rerun.",
                "C11 owner and " + chunk + " owner");
    }

    private void record(int n, String name, String status, Integer http, String fields,
            String what, String next, String contact) throws IOException {
        StepResult result = new StepResult(n, name, status);
        results.add(result);
        byNumber.put(n, result);
        String failure = status.equals("PASS") ? "—" : safeEvidence("What happened: " + what
                + " Why: " + (blank(fields) ? what : fields)
                + " Next: " + next + " Contact: " + contact);
        String line = "| " + n + " | " + safe(name) + " | " + type + " | " + status + " | "
                + (http == null ? "—" : http) + " | " + safeEvidence(fields) + " | " + failure + " |\n";
        Files.writeString(projectRoot().resolve(evidencePath), line, StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.APPEND);
    }

    private void writeFooter() throws IOException {
        String footer = "\n## Run metadata\n\n- Run ID: " + runId + "\n"
                + "- Tenant: " + (tenantId == null ? "not created" : tenantName + " (" + tenantId + "), host " + subdomain) + "\n"
                + "- Cleanup: this test intentionally leaves the throwaway tenant for inspection. After retaining evidence, remove the tenant, its Keycloak realm and linked test artifacts using the approved owner process.\n"
                + "- Secrets, bearer tokens and temporary/replacement passwords are never written to this file.\n"
                + "- Totals: PASS=" + count("PASS") + ", FAIL=" + count("FAIL") + ", BLOCKED=" + count("BLOCKED") + "\n";
        Files.writeString(projectRoot().resolve(evidencePath), footer, StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.APPEND);
    }

    private long count(String status) { return results.stream().filter(r -> r.status.equals(status)).count(); }
    private static Path projectRoot() {
        Path cwd = Path.of("").toAbsolutePath();
        if (Files.isDirectory(cwd.resolve("docs"))) return cwd;
        if (Files.isDirectory(cwd.resolve("..").resolve("docs"))) return cwd.resolve("..").normalize();
        return cwd;
    }
    private static String safeFields(String raw) {
        try {
            JsonNode node = JSON.readTree(raw);
            if (node == null || !node.isObject()) return "";
            List<String> keys = List.of("tenantId", "tenantName", "tenantType", "state", "planId", "invoiceId",
                    "keycloakRealm", "rowVersion", "status", "errorCode");
            List<String> values = new ArrayList<>();
            for (String key : keys) if (node.hasNonNull(key)) values.add(key + "=" + safeEvidence(node.get(key).asText()));
            return String.join("; ", values);
        } catch (Exception ignored) { return ""; }
    }
    private static String text(JsonNode node, String key) { return node != null && node.hasNonNull(key) ? node.get(key).asText() : null; }
    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static String safe(String value) {
        if (value == null || value.isBlank()) return "";
        String clean = value.replace("|", "/").replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
        return clean.length() > 220 ? clean.substring(0, 220) + "..." : clean;
    }

    private static String safeEvidence(String value) {
        if (value == null || value.isBlank()) return "";
        String clean = safe(value);
        clean = clean.replaceAll("(?i)(\"(?:email|mobile|phone|fullName|studentName|guardianName)\"\\s*:\\s*\")[^\"]*(\")", "$1[redacted]$2");
        clean = clean.replaceAll("(?i)(password|temporaryPassword|access_token|refresh_token|authorization|secret|client_secret)[\"'=:\\s]+[^,\\s\"}]+", "$1=[redacted]");
        clean = clean.replaceAll("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+", "Bearer [redacted]");
        clean = clean.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "[email redacted]");
        clean = clean.replaceAll("(?<![A-Za-z0-9])\\+?\\d[\\d .()\\-]{8,}\\d(?![A-Za-z0-9])", "[phone redacted]");
        return clean;
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static String env(String key, String fallback) { String value = System.getenv(key); return blank(value) ? fallback : value; }

    @FunctionalInterface private interface CheckedAction { Outcome run() throws Exception; }
    private record StepResult(int number, String name, String status) {}
    private record Outcome(String status, Integer http, String fields, String what, String next, String contact) {
        static Outcome pass(int http, String fields) { return new Outcome("PASS", http, fields, "", "", ""); }
        static Outcome fail(Integer http, String what, String next, String contact) { return new Outcome("FAIL", http, "", what, next, contact); }
        static Outcome blocked(String what, String next, String contact) { return new Outcome("BLOCKED", null, "", what, next, contact); }
        static Outcome blocked(int http, String what, String next, String contact) { return new Outcome("BLOCKED", http, "", what, next, contact); }
    }
}
