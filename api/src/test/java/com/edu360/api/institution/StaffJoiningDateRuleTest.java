package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.edu360.api.exception.BusinessRuleViolationException;

/** QA S4a: any joining date from 1950 up to today, on create, edit and import alike. */
class StaffJoiningDateRuleTest {

    @Test
    void pastYearsTodayAndEmptyAreAccepted() {
        assertThatCode(() -> StaffDirectoryService.validateJoiningDate(LocalDate.of(2019, 6, 1))).doesNotThrowAnyException();
        assertThatCode(() -> StaffDirectoryService.validateJoiningDate(LocalDate.of(1950, 1, 1))).doesNotThrowAnyException();
        assertThatCode(() -> StaffDirectoryService.validateJoiningDate(LocalDate.now())).doesNotThrowAnyException();
        assertThatCode(() -> StaffDirectoryService.validateJoiningDate(null)).doesNotThrowAnyException();
    }

    @Test
    void futureDatesAndDatesBefore1950AreRefusedOnTheJoinedOnField() {
        assertThatThrownBy(() -> StaffDirectoryService.validateJoiningDate(LocalDate.now().plusDays(1)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("future");
        assertThatThrownBy(() -> StaffDirectoryService.validateJoiningDate(LocalDate.of(1949, 12, 31)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("1950");
    }
}
