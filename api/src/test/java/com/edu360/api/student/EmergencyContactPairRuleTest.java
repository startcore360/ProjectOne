package com.edu360.api.student;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.edu360.api.exception.BusinessRuleViolationException;

/** An emergency contact is a name and a mobile together; the relationship is optional. */
class EmergencyContactPairRuleTest {

    private static EmergencyContactController.Contact contact(String name, String relationship, String mobile) {
        return new EmergencyContactController.Contact(name, relationship, mobile);
    }

    @Test
    void emptyContactClearsIt() {
        assertThatCode(() -> EmergencyContactController.requireNameAndMobileTogether(contact("", null, " ")))
                .doesNotThrowAnyException();
    }

    @Test
    void nameAndMobileWithoutRelationshipIsAccepted() {
        assertThatCode(() -> EmergencyContactController.requireNameAndMobileTogether(contact("Asha Rao", "", "+919876543210")))
                .doesNotThrowAnyException();
    }

    @Test
    void mobileWithoutNameIsRefusedOnTheNameField() {
        assertThatThrownBy(() -> EmergencyContactController.requireNameAndMobileTogether(contact("", "", "+919876543210")))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        ex -> org.assertj.core.api.Assertions.assertThat(ex.getFieldName()).isEqualTo("name"));
    }

    @Test
    void nameOrRelationshipWithoutMobileIsRefusedOnTheMobileField() {
        assertThatThrownBy(() -> EmergencyContactController.requireNameAndMobileTogether(contact("Asha Rao", "Spouse", "")))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        ex -> org.assertj.core.api.Assertions.assertThat(ex.getFieldName()).isEqualTo("mobile"));
        assertThatThrownBy(() -> EmergencyContactController.requireNameAndMobileTogether(contact("", "Spouse", "")))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
