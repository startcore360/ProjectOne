package com.edu360.api.identity;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class StudentDetailsService {
    private final StudentProfileRepository students;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;

    @Transactional(readOnly = true)
    public List<StudentDirectoryResponse> directory(UUID tenantId, UUID institutionId, TenantPrincipal actor) {
        authorize(tenantId, institutionId, actor);
        return students.findByTenantIdAndInstitutionIdOrderByStudentCodeAsc(tenantId, institutionId)
                .stream().map(StudentDirectoryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public StudentDirectoryResponse byUserAccount(UUID tenantId, UUID userAccountId, TenantPrincipal actor) {
        if (actor == null || !tenantId.equals(actor.tenantId())) {
            throw new ResourceNotFoundException("Student record not found in this tenant.");
        }
        StudentProfile student = students.findByTenantIdAndUserAccountId(tenantId, userAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("No student profile is linked to this user account. Check the account and contact your Institution Admin if it should be linked."));
        authorize(tenantId, student.getInstitutionId(), actor);
        return StudentDirectoryResponse.from(student);
    }

    @Transactional
    public StudentSensitiveDetailsResponse sensitiveDetails(UUID tenantId, UUID studentId, TenantPrincipal actor) {
        StudentProfile student = students.findById(studentId).filter(s -> tenantId.equals(s.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student record not found in this tenant. Check the student and contact your Institution Admin if it should be here."));
        authorize(tenantId, student.getInstitutionId(), actor);
        audit.record(new AuditEntry(AuditEventType.SENSITIVE_VIEW, "STUDENT_SEARCH", "STUDENT_PROFILE",
                student.getStudentProfileId(), student.getInstitutionId(), null,
                java.util.Map.of("viewed_section", "SENSITIVE_DETAILS"), 1, "H", "SUCCESS"));
        return StudentSensitiveDetailsResponse.from(student);
    }

    private void authorize(UUID tenantId, UUID institutionId, TenantPrincipal actor) {
        if (actor == null || !tenantId.equals(actor.tenantId())) {
            throw new ResourceNotFoundException("Student record not found in this tenant.");
        }
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "STUDENT_SEARCH",
                RbacScope.institution(institutionId), RbacTarget.NONE);
    }
}
