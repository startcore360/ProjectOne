package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** QA TC-22: notification titles use plain words, not workflow codes. */
class ApprovalNotifierLabelTest {
    @Test
    void leaveAndMarksCodesReadAsPlainWords() {
        assertThat(ApprovalNotifier.label("TEACHER_LEAVE_SCHOOL")).isEqualTo("leave request");
        assertThat(ApprovalNotifier.label("FACULTY_LEAVE_COLLEGE")).isEqualTo("leave request");
        assertThat(ApprovalNotifier.label("MARKS_SCHOOL")).isEqualTo("exam marks");
        assertThat(ApprovalNotifier.label("FEE_STRUCTURE")).isEqualTo("fee structure");
        assertThat(ApprovalNotifier.label("SALARY_CHANGE_SCHOOL")).isEqualTo("salary change");
    }

    @Test
    void ux39GrammarFitsTheLabel() {
        assertThat(ApprovalNotifier.withArticle("exam marks")).isEqualTo("Exam marks");
        assertThat(ApprovalNotifier.withArticle("attendance correction")).isEqualTo("An attendance correction");
        assertThat(ApprovalNotifier.withArticle("exam timetable")).isEqualTo("An exam timetable");
        assertThat(ApprovalNotifier.withArticle("leave request")).isEqualTo("A leave request");
        assertThat(ApprovalNotifier.wasOrWere("exam marks")).isEqualTo("were");
        assertThat(ApprovalNotifier.wasOrWere("leave request")).isEqualTo("was");
    }
}
