package com.edu360.api.campusops;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.finance.FeeAssignmentService;

class C8FeeAccountExtraChargeAdapterTest {
    @Test
    void delegatesSourceIdentityToC8PostingServiceOnEachAttempt() {
        FeeAssignmentService fees = mock(FeeAssignmentService.class);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();
        UUID student = UUID.randomUUID(), source = UUID.randomUUID(), actor = UUID.randomUUID();
        when(fees.postExtraCharge(tenant, institution, student, new BigDecimal("125.00"),
                "LIBRARY", "LIBRARY_FINE", source, actor)).thenReturn(UUID.randomUUID());
        C8FeeAccountExtraChargeAdapter adapter = new C8FeeAccountExtraChargeAdapter(fees);

        adapter.postExtraCharge(tenant, institution, student, new BigDecimal("125.00"),
                "LIBRARY", "LIBRARY_FINE", source, actor);
        adapter.postExtraCharge(tenant, institution, student, new BigDecimal("125.00"),
                "LIBRARY", "LIBRARY_FINE", source, actor);

        verify(fees, times(2)).postExtraCharge(tenant, institution, student, new BigDecimal("125.00"),
                "LIBRARY", "LIBRARY_FINE", source, actor);
    }
}
