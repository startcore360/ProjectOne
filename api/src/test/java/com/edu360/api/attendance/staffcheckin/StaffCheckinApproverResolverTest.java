package com.edu360.api.attendance.staffcheckin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.institution.DepartmentRepository;
import com.edu360.api.institution.Institution;

class StaffCheckinApproverResolverTest {
    @Test
    void principalCorrectionRoutesToConfiguredHigherAuthorityOwnerPost() {
        var resolver = new StaffCheckinApproverResolver(mock(JdbcTemplate.class), mock(DepartmentRepository.class));
        var institution = Institution.builder().institutionType("SCHOOL").build();
        var location = InstitutionAttendanceLocation.builder()
                .approverForPrincipalRole("MANAGEMENT").build();

        var route = resolver.firstApprover(UUID.randomUUID(),"SCHOOL_PRINCIPAL",null,institution,location);

        assertThat(route).isPresent();
        assertThat(route.orElseThrow().roleCode()).isEqualTo("MANAGEMENT");
        assertThat(route.orElseThrow().userId()).isNull();
    }
}
