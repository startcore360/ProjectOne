package com.edu360.api.admissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.edu360.api.admissions.service.AdmissionService;
import com.edu360.api.exception.BusinessRuleViolationException;

/** The applicant's phone is checked on the server the same way the applicant portal's phone field checks it. */
class ApplicantPhoneRuleTest {

    @Test
    void numberWithCountryCodeIsAcceptedAndTidied() {
        assertThat(AdmissionService.applicantPhone(Map.of("phone", "+91 98765-43210"))).isEqualTo("+919876543210");
    }

    @Test
    void numberWithoutCountryCodeIsRefusedOnThePhoneField() {
        assertThatThrownBy(() -> AdmissionService.applicantPhone(Map.of("phone", "12345")))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        ex -> assertThat(ex.getFieldName()).isEqualTo("phone"));
    }

    @Test
    void missingNumberIsStillRequired() {
        assertThatThrownBy(() -> AdmissionService.applicantPhone(Map.of("phone", " ")))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
