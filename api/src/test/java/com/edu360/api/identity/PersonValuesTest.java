package com.edu360.api.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** What people type in a file or form, and what is stored (the values the database CHECK constraints accept). */
class PersonValuesTest {

    @Test
    void genderAcceptsEverydayWordsAndStoresTheDatabaseValue() {
        assertThat(PersonValues.gender("Female")).isEqualTo("FEMALE");
        assertThat(PersonValues.gender(" f ")).isEqualTo("FEMALE");
        assertThat(PersonValues.gender("MALE")).isEqualTo("MALE");
        assertThat(PersonValues.gender("Non-binary")).isEqualTo("NON_BINARY");
        assertThat(PersonValues.gender("non binary")).isEqualTo("NON_BINARY");
        assertThat(PersonValues.gender("Prefer not to say")).isEqualTo("UNDISCLOSED");
        assertThat(PersonValues.gender("girl")).isNull();
        assertThat(PersonValues.isGender("girl")).isFalse();
        assertThat(PersonValues.isGender("")).isTrue();
        assertThat(PersonValues.isGender(null)).isTrue();
    }

    @Test
    void bloodGroupAcceptsTheWaysSchoolsWriteIt() {
        assertThat(PersonValues.bloodGroup("B+")).isEqualTo("B+");
        assertThat(PersonValues.bloodGroup("b +ve")).isEqualTo("B+");
        assertThat(PersonValues.bloodGroup("B positive")).isEqualTo("B+");
        assertThat(PersonValues.bloodGroup("AB-ve")).isEqualTo("AB-");
        assertThat(PersonValues.bloodGroup("O Negative")).isEqualTo("O-");
        assertThat(PersonValues.bloodGroup("o pos")).isEqualTo("O+");
        assertThat(PersonValues.bloodGroup("C+")).isNull();
        assertThat(PersonValues.isBloodGroup("unknown")).isFalse();
        assertThat(PersonValues.isBloodGroup(" ")).isTrue();
    }

    @Test
    void mobileBecomesTheStoredInternationalForm() {
        assertThat(PersonValues.mobile("9876543210")).isEqualTo("+919876543210");
        assertThat(PersonValues.mobile("98765 43210")).isEqualTo("+919876543210");
        assertThat(PersonValues.mobile("098765-43210")).isEqualTo("+919876543210");
        assertThat(PersonValues.mobile("919876543210")).isEqualTo("+919876543210");
        assertThat(PersonValues.mobile("+91 98765 43210")).isEqualTo("+919876543210");
        assertThat(PersonValues.mobile("+14155550123")).isEqualTo("+14155550123");
        assertThat(PersonValues.mobile("12345")).isNull();
        assertThat(PersonValues.mobile("5876543210")).isNull();
        assertThat(PersonValues.mobile("")).isNull();
    }

    @Test
    void relationshipKnowsTheFourNamedOnesAndSavesTheRestAsOther() {
        assertThat(PersonValues.relationship("Father")).isEqualTo("FATHER");
        assertThat(PersonValues.relationship("mother")).isEqualTo("MOTHER");
        assertThat(PersonValues.relationship("Legal guardian")).isEqualTo("LEGAL_GUARDIAN");
        assertThat(PersonValues.relationship("Guardian")).isEqualTo("LEGAL_GUARDIAN");
        assertThat(PersonValues.relationship("Local sponsor")).isEqualTo("LOCAL_SPONSOR");
        assertThat(PersonValues.relationship("Grandfather")).isEqualTo("OTHER");
        assertThat(PersonValues.relationship(null)).isEqualTo("OTHER");
    }

    @Test
    void maritalStatusAndCountryCode() {
        assertThat(PersonValues.maritalStatus("Married")).isEqualTo("MARRIED");
        assertThat(PersonValues.maritalStatus("widow")).isEqualTo("WIDOWED");
        assertThat(PersonValues.maritalStatus("engaged")).isNull();
        assertThat(PersonValues.countryCode("in")).isEqualTo("IN");
        assertThat(PersonValues.countryCode("IND")).isNull();
    }

    @Test
    void everyWordShownInATemplateIsAccepted() {
        PersonValues.GENDER_WORDS.forEach(w -> assertThat(PersonValues.gender(w)).as(w).isNotNull());
        PersonValues.MARITAL_WORDS.forEach(w -> assertThat(PersonValues.maritalStatus(w)).as(w).isNotNull());
        PersonValues.BLOOD_GROUPS.forEach(w -> assertThat(PersonValues.bloodGroup(w)).as(w).isEqualTo(w));
        assertThat(PersonValues.RELATIONSHIP_WORDS.stream().map(PersonValues::relationship).toList())
                .containsExactlyElementsOf(PersonValues.RELATIONSHIPS);
    }
}
