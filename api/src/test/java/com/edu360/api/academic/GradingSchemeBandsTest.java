package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Retest 22 Dec, school results step A1: a grading scheme carries grade bands and replaces the active one. */
class GradingSchemeBandsTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private GradingSchemeVersionRepository repository;
    private GradeBandStore store;
    private GradingSchemeService service;

    private static CreateGradingSchemeRequest.Band band(String label, int from, int points, boolean pass) {
        return new CreateGradingSchemeRequest.Band(label, BigDecimal.valueOf(from), BigDecimal.valueOf(points), pass);
    }

    private static final List<CreateGradingSchemeRequest.Band> GOOD = List.of(
            band("A", 80, 10, true), band("B", 60, 8, true), band("C", 33, 5, true), band("E", 0, 0, false));

    @BeforeEach
    void setUp() {
        repository = mock(GradingSchemeVersionRepository.class);
        store = mock(GradeBandStore.class);
        when(store.available()).thenReturn(true);
        when(store.nextVersionNo(any(), any(), anyString())).thenReturn(1);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new GradingSchemeService(repository, mock(PermissionEvaluatorService.class), mock(AuditLogService.class));
        service.setBandStore(store);
    }

    private TenantPrincipal principal() {
        TenantPrincipal p = mock(TenantPrincipal.class);
        when(p.userAccountId()).thenReturn(userId);
        when(p.tenantId()).thenReturn(tenantId);
        return p;
    }

    @Test
    void validBandsAreSavedWithTheDraft() {
        GradingSchemeResponse created = service.createGradingScheme(tenantId, principal(),
                new CreateGradingSchemeRequest(institutionId, "School grades", LocalDate.now(), GOOD));
        assertThat(created.status()).isEqualTo("DRAFT");
        verify(store).insert(eq(tenantId), eq(created.gradingSchemeVersionId()), eq(GOOD), eq(userId));
    }

    @Test
    void bandsMustStartAtZeroHavePassGradesAboveFailGradesAndNoRepeats() {
        assertThatThrownBy(() -> GradeBandStore.validate(List.of(band("A", 50, 10, true))))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("0%");
        assertThatThrownBy(() -> GradeBandStore.validate(List.of(band("A", 50, 10, false), band("E", 0, 0, false))))
                .hasMessageContaining("pass");
        assertThatThrownBy(() -> GradeBandStore.validate(List.of(band("A", 50, 10, false), band("E", 0, 0, true))))
                .hasMessageContaining("above a pass grade");
        assertThatThrownBy(() -> GradeBandStore.validate(List.of(band("A", 50, 10, true), band("a", 0, 0, false))))
                .hasMessageContaining("listed twice");
        assertThatThrownBy(() -> GradeBandStore.validate(List.of(band("A", 0, 10, true), band("B", 0, 0, false))))
                .hasMessageContaining("start at 0%");
        GradeBandStore.validate(GOOD);
    }

    @Test
    void invalidBandsSaveNothing() {
        assertThatThrownBy(() -> service.createGradingScheme(tenantId, principal(),
                new CreateGradingSchemeRequest(institutionId, "Bad", LocalDate.now(), List.of(band("A", 40, 1, true)))))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void activatingRetiresTheOldSchemeAndTellsThePrincipal() {
        UUID schemeId = UUID.randomUUID();
        GradingSchemeVersion draft = GradingSchemeVersion.builder().id(new GradingSchemeVersionId(tenantId, schemeId))
                .institutionId(institutionId).schemeName("School grades").status("DRAFT").build();
        when(repository.findByIdTenantIdAndIdGradingSchemeVersionId(tenantId, schemeId)).thenReturn(Optional.of(draft));
        when(store.bands(tenantId, schemeId)).thenReturn(List.of(
                new GradingSchemeResponse.BandView("A", BigDecimal.TEN, BigDecimal.TEN, true)));

        GradingSchemeResponse active = service.activateGradingScheme(tenantId, principal(), schemeId);

        assertThat(active.status()).isEqualTo("ACTIVE");
        assertThat(active.bands()).hasSize(1);
        verify(store).retireOtherActive(tenantId, institutionId, schemeId, userId);
        verify(store).notifyPrincipals(eq(tenantId), eq(institutionId), eq(schemeId), eq("School grades"), eq("made active"), eq(userId));
    }

    @Test
    void aSchemeWithoutBandsOrAlreadyActiveCannotBeActivated() {
        UUID schemeId = UUID.randomUUID();
        GradingSchemeVersion draft = GradingSchemeVersion.builder().id(new GradingSchemeVersionId(tenantId, schemeId))
                .institutionId(institutionId).schemeName("Empty").status("DRAFT").build();
        when(repository.findByIdTenantIdAndIdGradingSchemeVersionId(tenantId, schemeId)).thenReturn(Optional.of(draft));
        when(store.bands(tenantId, schemeId)).thenReturn(List.of());
        assertThatThrownBy(() -> service.activateGradingScheme(tenantId, principal(), schemeId))
                .hasMessageContaining("no grade bands");

        draft.setStatus("ACTIVE");
        assertThatThrownBy(() -> service.activateGradingScheme(tenantId, principal(), schemeId))
                .hasMessageContaining("Only a draft");
        verify(store, never()).retireOtherActive(any(), any(), any(), any());
    }
}
