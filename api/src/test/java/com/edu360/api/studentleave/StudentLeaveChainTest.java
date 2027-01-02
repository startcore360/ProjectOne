package com.edu360.api.studentleave;

import static org.assertj.core.api.Assertions.assertThat;

import com.edu360.api.studentleave.StudentLeaveChain.Posts;
import com.edu360.api.studentleave.StudentLeaveChain.Step;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** D1 §7 AP-11/12/13: who decides a student leave, by school days, with missing or shared posts. */
class StudentLeaveChainTest {
    private static final UUID MENTOR = UUID.randomUUID();
    private static final UUID HOD = UUID.randomUUID();
    private static final UUID CT = UUID.randomUUID();
    private static final UUID APPLICANT = UUID.randomUUID();
    private static final Posts COLLEGE_POSTS = new Posts(MENTOR, HOD, null);

    private static List<Step> college(String days, Posts posts) {
        return StudentLeaveChain.build("COLLEGE", new BigDecimal(days), posts, APPLICANT);
    }

    private static List<Step> school(String days, Posts posts) {
        return StudentLeaveChain.build("SCHOOL", new BigDecimal(days), posts, APPLICANT);
    }

    @Test
    void collegeUpToTwoDaysTheMentorDecides() {
        assertThat(college("0.5", COLLEGE_POSTS)).containsExactly(new Step("MENTOR", MENTOR));
        assertThat(college("2", COLLEGE_POSTS)).containsExactly(new Step("MENTOR", MENTOR));
    }

    @Test
    void collegeThreeToSevenDaysMentorForwardsToHod() {
        assertThat(college("3", COLLEGE_POSTS)).containsExactly(new Step("MENTOR", MENTOR), new Step("HEAD_OF_DEPARTMENT", HOD));
        assertThat(college("7", COLLEGE_POSTS)).hasSize(2);
    }

    @Test
    void collegeMoreThanSevenDaysGoesToThePrincipal() {
        assertThat(college("8", COLLEGE_POSTS)).containsExactly(new Step("MENTOR", MENTOR),
                new Step("HEAD_OF_DEPARTMENT", HOD), new Step("PRINCIPAL_COLLEGE", null));
    }

    @Test
    void missingMentorTheHodTakesStepOne() {
        Posts noMentor = new Posts(null, HOD, null);
        assertThat(college("1", noMentor)).containsExactly(new Step("HEAD_OF_DEPARTMENT", HOD));
        assertThat(college("5", noMentor)).containsExactly(new Step("HEAD_OF_DEPARTMENT", HOD));
        assertThat(college("9", noMentor)).containsExactly(new Step("HEAD_OF_DEPARTMENT", HOD), new Step("PRINCIPAL_COLLEGE", null));
    }

    @Test
    void missingHodThePrincipalTakesItsPlace() {
        Posts noHod = new Posts(MENTOR, null, null);
        assertThat(college("4", noHod)).containsExactly(new Step("MENTOR", MENTOR), new Step("PRINCIPAL_COLLEGE", null));
        assertThat(college("10", noHod)).containsExactly(new Step("MENTOR", MENTOR), new Step("PRINCIPAL_COLLEGE", null));
    }

    @Test
    void noPostsAtAllThePrincipalDecidesAlone() {
        assertThat(college("1", new Posts(null, null, null))).containsExactly(new Step("PRINCIPAL_COLLEGE", null));
        assertThat(college("12", null)).containsExactly(new Step("PRINCIPAL_COLLEGE", null));
    }

    @Test
    void mentorWhoIsAlsoTheHodActsOnceAtTheHodStep() {
        Posts same = new Posts(HOD, HOD, null);
        assertThat(college("2", same)).containsExactly(new Step("MENTOR", HOD));
        assertThat(college("5", same)).containsExactly(new Step("HEAD_OF_DEPARTMENT", HOD));
        assertThat(college("8", same)).containsExactly(new Step("HEAD_OF_DEPARTMENT", HOD), new Step("PRINCIPAL_COLLEGE", null));
    }

    @Test
    void theApplicantNeverHoldsAStep() {
        // A teacher applying for their own child, where they are the section's mentor.
        Posts applicantIsMentor = new Posts(APPLICANT, HOD, null);
        assertThat(college("1", applicantIsMentor)).containsExactly(new Step("HEAD_OF_DEPARTMENT", HOD));
        Posts applicantIsTeacher = new Posts(null, null, APPLICANT);
        assertThat(school("1", applicantIsTeacher)).containsExactly(new Step("SCHOOL_PRINCIPAL", null));
    }

    @Test
    void schoolUpToThreeDaysTheClassTeacherDecides() {
        Posts posts = new Posts(null, null, CT);
        assertThat(school("3", posts)).containsExactly(new Step("CLASS_TEACHER", CT));
        assertThat(school("4", posts)).containsExactly(new Step("CLASS_TEACHER", CT), new Step("SCHOOL_PRINCIPAL", null));
    }

    @Test
    void schoolWithoutClassTeacherGoesToThePrincipal() {
        assertThat(school("1", new Posts(null, null, null))).containsExactly(new Step("SCHOOL_PRINCIPAL", null));
        assertThat(school("6", new Posts(null, null, null))).containsExactly(new Step("SCHOOL_PRINCIPAL", null));
    }

    @Test
    void labelsActionsAndProcesses() {
        assertThat(StudentLeaveChain.stepLabel("MENTOR")).isEqualTo("With the mentor");
        assertThat(StudentLeaveChain.stepLabel("HEAD_OF_DEPARTMENT")).isEqualTo("With the HOD");
        assertThat(StudentLeaveChain.stepLabel("PRINCIPAL_COLLEGE")).isEqualTo("With the Principal");
        assertThat(StudentLeaveChain.stepLabel("SCHOOL_PRINCIPAL")).isEqualTo("With the Principal");
        assertThat(StudentLeaveChain.stepLabel("CLASS_TEACHER")).isEqualTo("With the class teacher");
        assertThat(StudentLeaveChain.stepLabel(null)).isNull();
        assertThat(StudentLeaveChain.actionFor("MENTOR")).isEqualTo("STUDENT_LEAVE_APPROVE_MENTOR");
        assertThat(StudentLeaveChain.actionFor("HEAD_OF_DEPARTMENT")).isEqualTo("STUDENT_LEAVE_APPROVE_HOD");
        assertThat(StudentLeaveChain.actionFor("CLASS_TEACHER")).isEqualTo("STUDENT_LEAVE_APPROVE_CT");
        assertThat(StudentLeaveChain.actionFor("SCHOOL_PRINCIPAL")).isEqualTo("STUDENT_LEAVE_APPROVE_PRINCIPAL");
        assertThat(StudentLeaveChain.actionFor("COLLEGE_ADMIN")).isNull();
        assertThat(StudentLeaveChain.processFor("SCHOOL")).isEqualTo("STUDENT_LEAVE_SCHOOL");
        assertThat(StudentLeaveChain.processFor("COLLEGE")).isEqualTo("STUDENT_LEAVE_COLLEGE");
    }
}
