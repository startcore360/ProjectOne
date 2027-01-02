package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.idempotency.IdempotencyService;
import com.edu360.api.identity.UserType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

class ScholarshipControllerTest {
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), scheme = UUID.randomUUID(), claim = UUID.randomUUID();
    private final ScholarshipService service = mock(ScholarshipService.class);
    private final IdempotencyService idempotency = mock(IdempotencyService.class);
    private final ScholarshipController controller = new ScholarshipController(service, idempotency);
    private final TestingAuthenticationToken caller = new TestingAuthenticationToken(
            new TenantPrincipal(tenant, user, UserType.STAFF, "Accountant", false), null);
    private final ScholarshipService.PickRequest picks = new ScholarshipService.PickRequest(
            List.of(new ScholarshipService.Pick(UUID.randomUUID(), "Good marks")));

    @Test
    void aRepeatedKeyGivesTheFirstAnswerWithoutMakingASecondList() {
        when(idempotency.claim(eq(tenant), eq(user), eq("SCHOLARSHIP_RUN"), eq("key-12345"), any())).thenReturn(
                new IdempotencyService.Claim(claim, true, 201, new ObjectMapper().valueToTree(Map.of("listId", "first"))));
        var answer = controller.pickStudents(tenant, scheme, "key-12345", picks, caller);
        assertThat(answer.getStatusCode().value()).isEqualTo(201);
        assertThat(answer.getBody()).isEqualTo(Map.of("listId", "first"));
        verifyNoInteractions(service);
    }

    @Test
    void aFailedRequestFreesTheKeySoItCanBeSentAgain() {
        when(idempotency.claim(any(), any(), any(), any(), any())).thenReturn(new IdempotencyService.Claim(claim, false, null, null));
        when(service.pickStudents(any(), any(), any(), any(), eq(claim))).thenThrow(new BusinessRuleViolationException("X", "no"));
        assertThatThrownBy(() -> controller.pickStudents(tenant, scheme, "key-12345", picks, caller))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(idempotency).release(tenant, user, claim);
    }

    @Test
    void anotherTenantIsRefused() {
        assertThatThrownBy(() -> controller.schemes(UUID.randomUUID(), UUID.randomUUID(), caller)).isInstanceOf(UnauthorizedException.class);
        verify(service, never()).listSchemes(any(), any(), any());
    }
}
