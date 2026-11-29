package com.edu360.api.academic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class PromotionPreviewServiceRuleTest {
    private Object placement(JdbcTemplate jdbc,UUID institution,UUID from,UUID to,UUID classId,UUID semesterId,boolean passed) throws Exception {
        PromotionPreviewService service=new PromotionPreviewService(mock(PromotionRunRepository.class),
                mock(PromotionRunItemRepository.class),jdbc,mock(com.edu360.api.rbac.PermissionEvaluatorService.class),
                new com.fasterxml.jackson.databind.ObjectMapper());
        PromotionRun run=PromotionRun.builder().id(new PromotionRunId(UUID.randomUUID(),UUID.randomUUID()))
                .institutionId(institution).fromSessionId(from).toSessionId(to).status("DRAFT").build();
        Method method=PromotionPreviewService.class.getDeclaredMethod("resolveTargetPlacement",
                UUID.class,PromotionRun.class,UUID.class,UUID.class,String.class,boolean.class);
        method.setAccessible(true);
        return method.invoke(service,run.getId().getTenantId(),run,classId,semesterId,"A",passed);
    }
    private String decision(Object result)throws Exception{
        Method method=result.getClass().getDeclaredMethod("decision");method.setAccessible(true);return (String)method.invoke(result);
    }
    private UUID target(Object result)throws Exception{
        Method method=result.getClass().getDeclaredMethod("targetSectionId");method.setAccessible(true);return (UUID)method.invoke(result);
    }

    @Test void schoolPromotionTargetsTheNextConfiguredClass()throws Exception{
        JdbcTemplate jdbc=mock(JdbcTemplate.class);UUID institution=UUID.randomUUID(),from=UUID.randomUUID(),to=UUID.randomUUID();
        UUID currentClass=UUID.randomUUID(),nextClass=UUID.randomUUID(),targetSection=UUID.randomUUID();
        doReturn(List.of(nextClass),List.of(targetSection)).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        Object result=placement(jdbc,institution,from,to,currentClass,null,true);
        assertEquals("PROMOTE",decision(result));assertEquals(targetSection,target(result));
    }

    @Test void collegePromotionTargetsTheNextSemester()throws Exception{
        JdbcTemplate jdbc=mock(JdbcTemplate.class);UUID institution=UUID.randomUUID(),from=UUID.randomUUID(),to=UUID.randomUUID();
        UUID currentSemester=UUID.randomUUID(),nextSemester=UUID.randomUUID(),targetSection=UUID.randomUUID();
        doReturn(List.of(nextSemester),List.of(targetSection)).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        Object result=placement(jdbc,institution,from,to,null,currentSemester,true);
        assertEquals("PROMOTE",decision(result));assertEquals(targetSection,target(result));
    }

    @Test void passedFinalCollegeSemesterBecomesAlumni()throws Exception{
        JdbcTemplate jdbc=mock(JdbcTemplate.class);UUID institution=UUID.randomUUID(),from=UUID.randomUUID(),to=UUID.randomUUID();
        UUID currentSemester=UUID.randomUUID();
        doReturn(List.of()).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        when(jdbc.queryForObject(contains("SELECT CASE WHEN s.semester_number"),eq(Integer.class),any(),any())).thenReturn(1);
        Object result=placement(jdbc,institution,from,to,null,currentSemester,true);
        assertEquals("GRADUATE",decision(result));assertNull(target(result));
    }
}
