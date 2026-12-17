package com.edu360.api.academic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class AcademicYearRolloverServiceTest {
    @Test void openingTheSameAcademicYearTwiceReturnsSavedSummaryWithoutCreatingAnything(){
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        AcademicYearRolloverService service=new AcademicYearRolloverService(jdbc,permissions,new ObjectMapper());
        UUID tenant=UUID.randomUUID(),actor=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID from=UUID.randomUUID(),target=UUID.randomUUID(),rollover=UUID.randomUUID();
        LocalDate start=LocalDate.of(2027,4,1),end=LocalDate.of(2028,3,31);
        OpenAcademicYearRequest request=new OpenAcademicYearRequest(institution,from,"2027-28",start,end,2027);
        when(jdbc.queryForObject(startsWith("SELECT count(*) FROM app.academic_session"),eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(contains("SELECT academic_year"),eq(Integer.class),any(Object[].class))).thenReturn(2026);
        Object[] sessionRow={target,start,end,2027};
        when(jdbc.query(contains("SELECT academic_session_id,start_date,end_date,academic_year"),any(RowMapper.class),any(Object[].class)))
                .thenReturn(Collections.singletonList(sessionRow));
        when(jdbc.query(contains("INSERT INTO app.academic_year_rollover"),any(RowMapper.class),any(Object[].class)))
                .thenReturn(List.of());
        when(jdbc.queryForObject(contains("SELECT rollover_id"),eq(UUID.class),any(Object[].class))).thenReturn(rollover);
        when(jdbc.queryForObject(contains("SELECT status FROM app.academic_year_rollover"),eq(String.class),any(Object[].class))).thenReturn("OPENED");
        when(jdbc.queryForObject(contains("SELECT copied_counts::text"),eq(String.class),any(Object[].class)))
                .thenReturn("{\"sections\":2,\"unpaidDuesCarried\":3}");

        AcademicYearRolloverResponse response=service.open(new RbacPrincipal(tenant,actor),request);

        assertFalse(response.preview());
        assertEquals(target,response.academicSessionId());
        assertEquals(2,response.copied().get("sections"));
        assertEquals(3,response.copied().get("unpaidDuesCarried"));
        assertTrue(response.message().contains("Nothing new was created"));
        verify(jdbc,times(2)).update(anyString(),any(Object[].class));
        verify(jdbc,never()).update(contains("INSERT INTO app.section"),any(Object[].class));
        verify(jdbc,never()).update(contains("INSERT INTO app.academic_year_dues_carry"),any(Object[].class));
    }
}
