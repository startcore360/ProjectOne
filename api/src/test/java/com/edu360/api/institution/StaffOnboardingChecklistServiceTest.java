package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.List;

import org.junit.jupiter.api.Test;

class StaffOnboardingChecklistServiceTest {
    @Test void qualificationDocumentsAreSeededAsPendingChecklistItem() throws Exception {
        Field defaults=StaffOnboardingChecklistService.class.getDeclaredField("DEFAULTS");
        defaults.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<StaffOnboardingChecklistService.TemplateItem> items=
                (List<StaffOnboardingChecklistService.TemplateItem>)defaults.get(null);
        var qualification=items.stream().filter(item->"QUALIFICATIONS".equals(item.itemCode())).findFirst().orElseThrow();
        assertThat(qualification.label()).isEqualTo("Qualification documents");
        assertThat(qualification.owner()).isEqualTo("STAFF");
        assertThat(qualification.enabled()).isTrue();
    }
}
