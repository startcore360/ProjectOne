package com.edu360.api.studentleave;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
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
import com.edu360.api.studentleave.dto.LeaveApplicantResponse;
import com.edu360.api.studentleave.dto.StudentLeaveCancelRequest;
import com.edu360.api.studentleave.dto.StudentLeaveCreateRequest;
import com.edu360.api.studentleave.dto.StudentLeaveResponse;

/** Student leave for students and parents (college and school). Approvers use the shared approvals inbox. */
@RestController
@RequestMapping("/api/tenants/{tenantId}/student-leave")
public class StudentLeaveController {

    private final StudentLeaveService service;
    private final StudentLeaveListService staffList;

    public StudentLeaveController(StudentLeaveService service, StudentLeaveListService staffList) {
        this.service = service;
        this.staffList = staffList;
    }

    /** The staff list (STUDENT_LEAVE_VIEW). Reason and paper are present only for people who may open the paper. */
    @GetMapping
    public StudentLeaveListService.Page list(@PathVariable UUID tenantId,
            @RequestParam(required = false) UUID institutionId, @RequestParam(required = false) String status,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String search, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize, Authentication auth) {
        TenantPrincipal principal = principal(auth, tenantId);
        if (principal.userType() != com.edu360.api.identity.UserType.STAFF) {
            throw new UnauthorizedException("Only staff can open the student leave list.");
        }
        return staffList.list(tenantId, principal,
                new StudentLeaveListService.Filter(institutionId, status, from, to, search, page, pageSize));
    }

    @GetMapping("/applicants")
    public List<LeaveApplicantResponse> applicants(@PathVariable UUID tenantId, Authentication auth) {
        return service.applicants(tenantId, principal(auth, tenantId));
    }

    @GetMapping("/mine")
    public List<StudentLeaveResponse> mine(@PathVariable UUID tenantId, Authentication auth) {
        return service.mine(tenantId, principal(auth, tenantId));
    }

    @PostMapping
    public ResponseEntity<StudentLeaveResponse> apply(@PathVariable UUID tenantId,
            @Valid @RequestBody StudentLeaveCreateRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.apply(tenantId, principal(auth, tenantId), body));
    }

    @PostMapping("/{leaveRequestId}/cancel")
    public StudentLeaveResponse cancel(@PathVariable UUID tenantId, @PathVariable UUID leaveRequestId,
            @Valid @RequestBody(required = false) StudentLeaveCancelRequest body, Authentication auth) {
        return service.cancel(tenantId, principal(auth, tenantId), leaveRequestId, body);
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Sign in to use student leave.");
        }
        if (!tenantId.equals(p.tenantId())) {
            throw new UnauthorizedException("Cross-tenant access forbidden");
        }
        return p;
    }
}
