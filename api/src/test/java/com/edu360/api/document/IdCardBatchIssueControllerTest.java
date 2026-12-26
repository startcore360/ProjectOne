package com.edu360.api.document;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.controller.IdCardController;
import com.edu360.api.document.service.IdCardService;
import com.edu360.api.identity.UserType;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class IdCardBatchIssueControllerTest {
    @Test
    void classOrSectionBatchUsesAuthenticatedTenantAndInstitutionScope() {
        IdCardService service = mock(IdCardService.class);
        IdCardController controller = new IdCardController(service);
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID();
        UUID audience = UUID.randomUUID(), template = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, user, UserType.STAFF, "Issuer", false);
        Authentication auth = mock(Authentication.class);
        when(auth.getPrincipal()).thenReturn(principal);
        IdCardController.BatchIssueRequest request = new IdCardController.BatchIssueRequest(
                institution, "SECTION", audience, template, LocalDate.of(2027, 12, 1), java.util.List.of(user));

        controller.issueBatch(tenant, request, auth);

        verify(service).issueBatch(principal, institution, "SECTION", audience, template,
                LocalDate.of(2027, 12, 1), java.util.List.of(user));
    }
}
