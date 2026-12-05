package com.edu360.api.imports;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Explicit staff-import hierarchy. ref.standard_role has institution-level eligibility metadata,
 * not an assignability rank, so this mapping is intentionally maintained in code and covered
 * against every seeded standard role by StaffImportRoleHierarchyTest.
 */
public final class StaffImportRoleHierarchy {
    private StaffImportRoleHierarchy() {}

    private static final Map<String,Integer> RANKS = Map.ofEntries(
        Map.entry("PRODUCT_OWNER",0), Map.entry("PLATFORM_ADMIN",0), Map.entry("BILLING_MANAGER",0),
        Map.entry("SUPPORT_MANAGER",0), Map.entry("RELEASE_MANAGER",0), Map.entry("DATA_PROTECTION_OFFICER",0),
        Map.entry("MANAGEMENT",0), Map.entry("DATA_PROTECTION_CONTACT",1), Map.entry("GOVERNING_BODY_APPROVER",1),
        Map.entry("VICE_CHANCELLOR",1), Map.entry("REGISTRAR",2), Map.entry("FINANCE_DIRECTOR",2),
        Map.entry("CONTROLLER_OF_EXAMINATIONS",2), Map.entry("UNIVERSITY_ADMIN",0),
        Map.entry("UNIVERSITY_ACCOUNTANT",2), Map.entry("UNIVERSITY_HR_MANAGER",2),
        Map.entry("RESEARCH_COORDINATOR",3), Map.entry("AUDIT_OFFICER",2), Map.entry("COMPLIANCE_OFFICER",2),
        Map.entry("ACCREDITATION_COORDINATOR_UNIVERSITY",3), Map.entry("QUALITY_ASSURANCE_OFFICER",3),
        Map.entry("LEGAL_OFFICER",2), Map.entry("PRINCIPAL_COLLEGE",1), Map.entry("VICE_PRINCIPAL_COLLEGE",2),
        Map.entry("COLLEGE_ADMIN",0), Map.entry("COLLEGE_ACCOUNTANT",2), Map.entry("COLLEGE_AUDIT_OFFICER",3),
        Map.entry("ACCREDITATION_COORDINATOR_COLLEGE",3), Map.entry("HEAD_OF_DEPARTMENT",2),
        Map.entry("PROFESSOR",3), Map.entry("ASSOCIATE_PROFESSOR",3), Map.entry("ASSISTANT_PROFESSOR",3),
        Map.entry("LAB_ASSISTANT",4), Map.entry("RESEARCH_ASSISTANT",4), Map.entry("DEPARTMENT_COORDINATOR",3),
        Map.entry("OFFICE_STAFF",4), Map.entry("ADMISSION_OFFICER",3), Map.entry("EXAMINATION_CLERK",4),
        Map.entry("RECORDS_OFFICER",4), Map.entry("LIBRARIAN",3), Map.entry("LIBRARY_ASSISTANT",4),
        Map.entry("IT_ADMINISTRATOR",2), Map.entry("SYSTEM_OPERATOR",4), Map.entry("HR_MANAGER",2),
        Map.entry("HR_EXECUTIVE",3), Map.entry("PAYROLL_OFFICER",2), Map.entry("PLACEMENT_OFFICER",3),
        Map.entry("ALUMNI_COORDINATOR",4), Map.entry("HOSTEL_WARDEN",4), Map.entry("TRANSPORT_MANAGER",3),
        Map.entry("DRIVER",4), Map.entry("SECURITY_SUPERVISOR",4), Map.entry("HOUSEKEEPING_SUPERVISOR",4),
        Map.entry("STUDENT_COLLEGE",5), Map.entry("PARENT_COLLEGE",5), Map.entry("SCHOOL_PRINCIPAL",1),
        Map.entry("VICE_PRINCIPAL_SCHOOL",2), Map.entry("SCHOOL_ADMIN",0), Map.entry("SCHOOL_ACCOUNTANT",2),
        Map.entry("CLASS_TEACHER",3), Map.entry("SUBJECT_TEACHER",3), Map.entry("STUDENT_SCHOOL",5),
        Map.entry("SCHOOL_OFFICE_STAFF",4), Map.entry("OFFICE_ADMIN_MANAGER",3), Map.entry("SCHOOL_LIBRARIAN",3),
        Map.entry("SCHOOL_LAB_ASSISTANT",4), Map.entry("SCHOOL_IT_SUPPORT",3), Map.entry("TRANSPORT_STAFF",4),
        Map.entry("HOSTEL_STAFF",4), Map.entry("SECURITY_STAFF",4), Map.entry("PARENT_SCHOOL",5),
        Map.entry("APPLICANT",5)
    );

    public static int rank(String roleCode) {
        return roleCode == null ? -1 : RANKS.getOrDefault(roleCode, -1);
    }

    public static Set<String> missingStandardRoles(Collection<String> standardRoleCodes) {
        Set<String> missing = new TreeSet<>(standardRoleCodes);
        missing.removeAll(RANKS.keySet());
        return Set.copyOf(missing);
    }

    public static Set<String> mappedRoleCodes() {
        return RANKS.keySet();
    }
}
