package com.edu360.api.institution;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.RbacPrincipal;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: GET the current class teacher of every section in one institution.
 * HOW: read-only, CLASS_TEACHER_ASSIGN (the same people who assign class teachers), via ClassTeacherAssignmentService.
 * WHY: the Class teachers page could assign but never showed who already holds each section.
 */
@RestController
@RequestMapping({
        "/v1/tenants/{tenantId}/institutions/{institutionId}",
        "/api/tenants/{tenantId}/institutions/{institutionId}"
})
@RequiredArgsConstructor
public class ClassTeacherListController {

    private final ClassTeacherAssignmentService classTeachers;

    @GetMapping("/class-teachers")
    public ResponseEntity<List<ClassTeacherAssignmentService.CurrentClassTeacher>> list(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof TenantPrincipal principal))
            throw new UnauthorizedException("This is a tenant-side action; no tenant principal on this request.");
        if (!tenantId.equals(principal.tenantId()))
            throw new UnauthorizedException("tenantId in the URL does not match the authenticated tenant.");
        return ResponseEntity.ok(classTeachers.currentClassTeachers(
                new RbacPrincipal(principal.tenantId(), principal.userAccountId()), institutionId));
    }
}
