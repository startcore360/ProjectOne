package com.edu360.api.governance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class NoDuesVerificationServiceC16Test {
    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void certificateClearanceBlocksOnFeesLibraryAndTransportDues() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID(),user=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        doAnswer(invocation -> Map.of("studentId",student,"institutionId",institution,
                "userAccountId",user.toString()))
                .when(jdbc).query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(student));
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),anyString())).thenReturn(true);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if(sql.contains("app.v_fee_invoice")) return List.of(Map.of(
                    "item_count",1L,"amount",new BigDecimal("120.00")));
            if(sql.contains("app.v_student_library_dues_flag")) return List.of(Map.of(
                    "has_library_dues",true,"outstanding_fine_balance",new BigDecimal("15.00")));
            if(sql.contains("app.v_student_transport_dues_flag")) return List.of(Map.of(
                    "outstanding_items",1L,"outstanding_amount",new BigDecimal("35.00")));
            if(sql.contains("app.v_student_transport_unlinked_dues")) return List.of(Map.of(
                    "unlinked_allocations",0L,"unlinked_fee_amount",BigDecimal.ZERO));
            return List.of();
        });
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "pending_departments",0L,"outstanding_items",0L));
        TenantContext.set(tenant,IsolationMode.SHARED,null,"ALL",Set.of(),null,null);
        NoDuesVerificationService service=new NoDuesVerificationService(jdbc);

        NoDuesVerificationService.ClearanceResult result=service.verifyClearance(student);

        assertThat(result.clear()).isFalse();
        assertThat(result.status()).isEqualTo("NO_DUES_PENDING");
        assertThat(result.items()).extracting(NoDuesVerificationService.DuesItem::source)
                .contains("FEES","LIBRARY","TRANSPORT");
        assertThat(result.items()).extracting(NoDuesVerificationService.DuesItem::outstandingAmount)
                .contains(new BigDecimal("120.00"),new BigDecimal("15.00"),new BigDecimal("35.00"));
    }

    @Test
    void studentWithoutSignInAccountIsCheckedByStudentRecordNotBlocked() {
        // 148: before, every student without a sign-in account failed with LIBRARY_ACCOUNT_UNLINKED.
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        doAnswer(invocation -> Map.of("studentId",student,"institutionId",institution,"userAccountId",""))
                .when(jdbc).query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(student));
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),anyString())).thenReturn(true);
        java.util.List<Object[]> libraryArgs=new java.util.ArrayList<>();
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if(sql.contains("app.v_fee_invoice")) return List.of(Map.of("item_count",0L,"amount",BigDecimal.ZERO));
            if(sql.contains("app.v_student_library_dues_flag")) {
                libraryArgs.add(java.util.Arrays.copyOfRange(invocation.getArguments(),1,invocation.getArguments().length));
                return List.of(Map.of("has_library_dues",true,"outstanding_fine_balance",new BigDecimal("10.00")),
                               Map.of("has_library_dues",false,"outstanding_fine_balance",new BigDecimal("5.00")));
            }
            if(sql.contains("app.v_student_transport_dues_flag")) return List.of(Map.of("outstanding_items",0L,"outstanding_amount",BigDecimal.ZERO));
            if(sql.contains("app.v_student_transport_unlinked_dues")) return List.of(Map.of("unlinked_allocations",0L,"unlinked_fee_amount",BigDecimal.ZERO));
            return List.of();
        });
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "pending_departments",0L,"outstanding_items",0L));
        TenantContext.set(tenant,IsolationMode.SHARED,null,"ALL",Set.of(),null,null);

        NoDuesVerificationService.ClearanceResult result=new NoDuesVerificationService(jdbc).verifyClearance(student);

        assertThat(result.items()).extracting(NoDuesVerificationService.DuesItem::code).doesNotContain("LIBRARY_ACCOUNT_UNLINKED");
        assertThat(result.items()).filteredOn(item -> item.source().equals("LIBRARY")).singleElement()
                .satisfies(item -> assertThat(item.outstandingAmount()).isEqualByComparingTo("15.00"));
        assertThat(libraryArgs).singleElement().satisfies(args -> assertThat(args).containsExactly(tenant,institution,student));
    }

    @Test
    void missingTransportReadModelsFailClosed() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),student=UUID.randomUUID(),user=UUID.randomUUID();
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        doAnswer(invocation -> Map.of("studentId",student,"institutionId",institution,
                "userAccountId",user.toString()))
                .when(jdbc).query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(student));
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),anyString())).thenAnswer(invocation ->
                !((String)invocation.getArgument(2)).contains("v_student_transport"));
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if(sql.contains("app.v_fee_invoice")) return List.of(Map.of("item_count",0L,"amount",BigDecimal.ZERO));
            if(sql.contains("app.v_student_library_dues_flag")) return List.of();
            return List.of();
        });
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "pending_departments",0L,"outstanding_items",0L));
        TenantContext.set(tenant,IsolationMode.SHARED,null,"ALL",Set.of(),null,null);
        NoDuesVerificationService service=new NoDuesVerificationService(jdbc);

        NoDuesVerificationService.ClearanceResult result=service.verifyClearance(student);

        assertThat(result.clear()).isFalse();
        assertThat(result.items()).anySatisfy(item -> {
            assertThat(item.source()).isEqualTo("TRANSPORT");
            assertThat(item.code()).isEqualTo("INTEGRATION_UNAVAILABLE");
            assertThat(item.blocking()).isTrue();
        });
    }
}
