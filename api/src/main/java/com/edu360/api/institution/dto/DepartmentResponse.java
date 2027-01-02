package com.edu360.api.institution.dto;

import java.util.UUID;

public record DepartmentResponse(
        UUID departmentId,
        UUID institutionId,
        String departmentCode,
        String departmentName,
        UUID hodStaffAssignmentId,
        String status,
        long facultyCount,
        long studentCount,
        int rowVersion,
        /** Full name of the staff member on the ACTIVE HOD assignment; null when there is none. */
        String hodName
) {
    public DepartmentResponse(UUID departmentId, UUID institutionId, String departmentCode,
            String departmentName, UUID hodStaffAssignmentId, String status,
            long facultyCount, long studentCount, int rowVersion) {
        this(departmentId, institutionId, departmentCode, departmentName, hodStaffAssignmentId, status,
                facultyCount, studentCount, rowVersion, null);
    }
    public DepartmentResponse(UUID departmentId, UUID institutionId, String departmentCode,
            String departmentName, UUID hodStaffAssignmentId, String status) {
        this(departmentId, institutionId, departmentCode, departmentName, hodStaffAssignmentId, status, 0, 0, 1);
    }
}
