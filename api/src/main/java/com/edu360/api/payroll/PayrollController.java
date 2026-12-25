package com.edu360.api.payroll;

import java.time.YearMonth;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileService;
import com.edu360.api.files.StoredFile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/payroll",
        "/api/tenants/{tenantId}/institutions/{institutionId}/payroll"})
public class PayrollController {
    private final PayrollOrchestrationService payroll;
    private final PayrollWorkflowService workflow;
    private final PayrollPayslipService payslips;
    private final PayrollSensitiveAccessService sensitiveAccess;
    private final PayrollAdjustmentService adjustments;
    private final StatutoryComponentService components;
    private final SalaryTemplateService templates;
    private final FileService files;
    private final SalaryAssignmentService salaryAssignments;
    private final StaffPayoutBankAccountService bankAccounts;

    public PayrollController(PayrollOrchestrationService payroll, PayrollWorkflowService workflow,
            PayrollPayslipService payslips, PayrollSensitiveAccessService sensitiveAccess,
            PayrollAdjustmentService adjustments, StatutoryComponentService components, SalaryTemplateService templates,
            FileService files, SalaryAssignmentService salaryAssignments, StaffPayoutBankAccountService bankAccounts) {
        this.payroll = payroll;
        this.workflow = workflow;
        this.payslips = payslips;
        this.sensitiveAccess = sensitiveAccess;
        this.adjustments = adjustments;
        this.components = components;
        this.templates = templates;
        this.files = files;
        this.salaryAssignments = salaryAssignments;
        this.bankAccounts = bankAccounts;
    }

    @PostMapping("/drafts")
    public ResponseEntity<PayrollOrchestrationService.PayrollRunPreview> createDraft(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @Valid @RequestBody DraftRequest request, Authentication authentication) {
        TenantPrincipal principal = principal(tenantId, authentication);
        return ResponseEntity.status(201).body(payroll.createDraft(
                tenantId, principal, institutionId, request.month()));
    }

    @GetMapping("/drafts/{month}")
    public ResponseEntity<PayrollOrchestrationService.PayrollRunPreview> preview(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable String month, Authentication authentication) {
        TenantPrincipal principal = principal(tenantId, authentication);
        return ResponseEntity.ok(payroll.preview(tenantId, principal, institutionId, YearMonth.parse(month)));
    }

    @PostMapping("/drafts/{runId}/submit")
    public ResponseEntity<PayrollWorkflowService.WorkflowResult> submit(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, Authentication authentication) {
        return ResponseEntity.ok(workflow.submit(tenantId, principal(tenantId, authentication), institutionId, runId));
    }

    @PostMapping("/drafts/{runId}/lock")
    public ResponseEntity<PayrollWorkflowService.WorkflowResult> lock(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, Authentication authentication) {
        return ResponseEntity.ok(workflow.lock(tenantId, principal(tenantId, authentication), institutionId, runId));
    }

    @PostMapping("/drafts/{runId}/paid")
    public ResponseEntity<PayrollWorkflowService.WorkflowResult> paid(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, @Valid @RequestBody PayrollWorkflowService.PaymentRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(workflow.markPaid(tenantId, principal(tenantId, authentication),
                institutionId, runId, request));
    }

    @PostMapping("/drafts/{runId}/unlock-requests")
    public ResponseEntity<PayrollWorkflowService.WorkflowResult> unlock(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, @Valid @RequestBody PayrollWorkflowService.UnlockRequest request,
            Authentication authentication) {
        return ResponseEntity.status(201).body(workflow.requestUnlock(tenantId,
                principal(tenantId, authentication), institutionId, runId, request));
    }

    @PostMapping("/salary-assignments")
    public ResponseEntity<SalaryAssignmentService.SalaryRevisionSubmitted> submitSalaryAssignment(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,
            @Valid @RequestBody SalaryAssignmentService.SalaryAssignmentCommand request,
            Authentication authentication) {
        return ResponseEntity.status(201).body(salaryAssignments.submit(tenantId,
                principal(tenantId,authentication),institutionId,request));
    }

    @GetMapping("/salary-assignments/{staffProfileId}")
    public ResponseEntity<java.util.List<PayrollSensitiveAccessService.SalaryAssignmentView>> salaryAssignments(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID staffProfileId, Authentication authentication) {
        return ResponseEntity.ok(sensitiveAccess.salaryAssignments(tenantId,
                principal(tenantId, authentication), institutionId, staffProfileId));
    }

    @PostMapping("/drafts/{runId}/payslips")
    public ResponseEntity<PayrollPayslipService.PayslipGenerationResult> generatePayslips(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, Authentication authentication) {
        return ResponseEntity.status(201).body(payslips.generate(tenantId,
                principal(tenantId, authentication), institutionId, runId));
    }

    @GetMapping("/drafts/{runId}/payslips")
    public ResponseEntity<java.util.List<PayrollSensitiveAccessService.PayslipView>> adminPayslips(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, Authentication authentication) {
        return ResponseEntity.ok(sensitiveAccess.adminPayslips(tenantId,
                principal(tenantId, authentication), institutionId, runId));
    }

    @GetMapping("/drafts/{runId}/payslips/{payslipId}/file")
    public ResponseEntity<byte[]> downloadAdminPayslip(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,
            @PathVariable UUID runId,@PathVariable UUID payslipId,Authentication authentication) throws java.io.IOException {
        TenantPrincipal principal=principal(tenantId,authentication);
        UUID fileId=sensitiveAccess.adminPayslipFileId(tenantId,principal,institutionId,runId,payslipId);
        try(StoredFile stored=files.download(principal,fileId)) {
            return ResponseEntity.ok()
                    .contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                    .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                            org.springframework.http.ContentDisposition.attachment()
                                    .filename(stored.filename(),java.nio.charset.StandardCharsets.UTF_8).build().toString())
                    .body(stored.content().readAllBytes());
        }
    }

    @GetMapping("/drafts/{runId}/my-payslip")
    public ResponseEntity<PayrollSensitiveAccessService.PayslipView> ownPayslip(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, Authentication authentication) {
        return ResponseEntity.ok(sensitiveAccess.ownPayslip(tenantId,
                principal(tenantId, authentication), institutionId, runId));
    }

    @GetMapping(value = "/drafts/{runId}/bank-export", produces = "text/csv")
    public ResponseEntity<byte[]> bankExport(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, Authentication authentication) {
        PayrollSensitiveAccessService.BankExport export = sensitiveAccess.bankCsv(tenantId,
                principal(tenantId, authentication), institutionId, runId);
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment()
                                .filename(export.filename(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(export.csv().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @GetMapping("/bank-accounts")
    public ResponseEntity<java.util.List<StaffPayoutBankAccountService.AdminBankAccountView>> bankAccounts(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,
            @RequestParam(required=false) UUID staffProfileId,Authentication authentication) {
        // FE-SECURITY-003: when one staff member is asked for, send only that person's row. The service call
        // (and its permission check) is unchanged; this only trims what leaves the server.
        var rows=bankAccounts.adminAccounts(tenantId,principal(tenantId,authentication),institutionId);
        return ResponseEntity.ok(staffProfileId==null?rows
                :rows.stream().filter(row->staffProfileId.equals(row.staffProfileId())).toList());
    }

    @GetMapping("/drafts/{runId}/bank-accounts")
    public ResponseEntity<java.util.List<StaffPayoutBankAccountService.AdminBankAccountView>> bankAccountsForRun(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,@PathVariable UUID runId,
            Authentication authentication) {
        return ResponseEntity.ok(bankAccounts.adminAccountsForRun(
                tenantId,principal(tenantId,authentication),institutionId,runId));
    }

    @GetMapping("/bank-accounts/missing")
    public ResponseEntity<java.util.List<StaffPayoutBankAccountService.AdminBankAccountView>> missingBankAccounts(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,Authentication authentication) {
        return ResponseEntity.ok(bankAccounts.adminAccounts(tenantId,principal(tenantId,authentication),institutionId)
                .stream().filter(row->"MISSING".equals(row.status())).toList());
    }

    @GetMapping("/salary-templates")
    public ResponseEntity<java.util.List<SalaryTemplateService.SalaryTemplateView>> salaryTemplates(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(templates.list(tenantId,principal(tenantId,authentication),institutionId));
    }

    @PostMapping("/salary-templates")
    public ResponseEntity<SalaryTemplateService.SalaryTemplateView> createSalaryTemplate(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @Valid @RequestBody SalaryTemplateService.TemplateCommand request, Authentication authentication) {
        return ResponseEntity.status(201).body(templates.create(tenantId,
                principal(tenantId,authentication),institutionId,request));
    }

    /** NEW-08: retire a salary template so a wrongly built one can be replaced. */
    @PostMapping("/salary-templates/{templateId}/retire")
    public ResponseEntity<Void> retireSalaryTemplate(@PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID templateId, Authentication authentication) {
        templates.retire(tenantId,principal(tenantId,authentication),institutionId,templateId);
        return ResponseEntity.noContent().build();
    }

    /** NEW-08: retire a salary component that no active template uses. */
    @PostMapping("/salary-components/{componentId}/retire")
    public ResponseEntity<Void> retireSalaryComponent(@PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID componentId, Authentication authentication) {
        components.retire(tenantId,principal(tenantId,authentication),institutionId,componentId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/salary-components")
    public ResponseEntity<java.util.List<StatutoryComponentService.SalaryComponentView>> salaryComponents(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(components.list(tenantId,principal(tenantId,authentication),institutionId));
    }

    @PostMapping("/salary-components")
    public ResponseEntity<StatutoryComponentService.SalaryComponentView> saveSalaryComponent(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @Valid @RequestBody StatutoryComponentService.ComponentCommand request,
            Authentication authentication) {
        return ResponseEntity.status(201).body(components.save(tenantId,
                principal(tenantId,authentication),institutionId,request));
    }

    @PostMapping("/drafts/{runId}/lines/{lineId}/adjustments")
    public ResponseEntity<PayrollAdjustmentService.AdjustmentResult> addAdjustment(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable UUID runId, @PathVariable UUID lineId,
            @Valid @RequestBody PayrollAdjustmentService.AdjustmentCommand request,
            Authentication authentication) {
        return ResponseEntity.status(201).body(adjustments.add(tenantId,
                principal(tenantId,authentication),institutionId,runId,lineId,request));
    }

    private static TenantPrincipal principal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your Admin.");
        }
        return principal;
    }

    public record DraftRequest(@NotNull YearMonth month) {}
}
