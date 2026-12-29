package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;

/** UD-43: Library is a valid type of fee item; an unknown type is still refused. */
class FeeHeadLibraryTypeTest {
    private final UUID tenant = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Admin", false);

    private FeeSetupService service() throws ReflectiveOperationException {
        Constructor<?> constructor = FeeSetupService.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (FeeSetupService) constructor.newInstance(Arrays.stream(constructor.getParameterTypes())
                .map(type -> type.getName().endsWith("PermissionEvaluatorService")
                        ? mock(type, call -> call.getMethod().getReturnType() == com.edu360.api.rbac.PermissionDecision.class
                                ? com.edu360.api.rbac.PermissionDecision.allow() : RETURNS_DEFAULTS.answer(call))
                        : mock(type)).toArray());
    }

    @Test
    void libraryIsAccepted() throws Exception {
        assertThat(service().createHead(tenant, actor,
                new FeeSetupService.FeeHeadRequest(UUID.randomUUID(), "Library fine", "library")))
                .containsEntry("category", "LIBRARY");
    }

    @Test
    void unknownTypeIsRefused() {
        assertThatThrownBy(() -> service().createHead(tenant, actor,
                new FeeSetupService.FeeHeadRequest(UUID.randomUUID(), "Books", "BOOKS")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("valid fee-head category");
    }
}
