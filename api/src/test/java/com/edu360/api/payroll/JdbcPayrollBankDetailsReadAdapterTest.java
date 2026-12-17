package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.Optional;
import java.time.LocalDate;
import java.util.UUID;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class JdbcPayrollBankDetailsReadAdapterTest {
    @Test
    void returnsOnlyApprovedEffectiveRevisionForTheSameInstitutionAndApproval() throws Exception {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        BankAccountFieldEncryption encryption=new BankAccountFieldEncryption("test",
                "test:"+Base64.getEncoder().encodeToString(new byte[32]));
        JdbcPayrollBankDetailsReadAdapter adapter=new JdbcPayrollBankDetailsReadAdapter(jdbc,encryption);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(staff),eq(LocalDate.of(2026,11,30))))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getString("account_holder_name")).thenReturn("Staff member");
                    when(rs.getString("bank_name")).thenReturn("Example Bank");
                    var encrypted=encryption.encrypt("123456789012");
                    when(rs.getString("account_number")).thenReturn(null);
                    when(rs.getBytes("account_number_ciphertext")).thenReturn(encrypted.ciphertext());
                    when(rs.getString("account_number_key_id")).thenReturn("test");
                    when(rs.getString("ifsc_code")).thenReturn("ABCD0123456");
                    return extractor.extractData(rs);
                });

        Optional<PayrollBankDetailsReadPort.BankDetails> result=adapter.findForStaff(tenant,institution,staff,LocalDate.of(2026,11,30));

        assertTrue(result.isPresent());
        assertTrue(result.get().accountNumber().endsWith("9012"));
        verify(jdbc).query(org.mockito.ArgumentMatchers.argThat(sql ->
                sql.contains("d.decision='APPROVED'") && sql.contains("d.approval_request_id=b.approval_request_id")
                    && sql.contains("b.effective_from<=?")),
                any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(staff),eq(LocalDate.of(2026,11,30)));
    }

    @Test
    void missingApprovedRevisionReturnsEmpty() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(),any(),any(),any())).thenReturn(Optional.empty());
        BankAccountFieldEncryption encryption=new BankAccountFieldEncryption("test",
                "test:"+Base64.getEncoder().encodeToString(new byte[32]));
        assertTrue(new JdbcPayrollBankDetailsReadAdapter(jdbc,encryption)
                .findForStaff(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),LocalDate.of(2026,11,30)).isEmpty());
    }
}
