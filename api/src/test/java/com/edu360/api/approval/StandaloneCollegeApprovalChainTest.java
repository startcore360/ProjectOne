package com.edu360.api.approval;

import static com.edu360.api.approval.StandaloneCollegeApprovalChain.GOVERNING_BODY;
import static com.edu360.api.approval.StandaloneCollegeApprovalChain.HR_MANAGER;
import static com.edu360.api.approval.StandaloneCollegeApprovalChain.MANAGEMENT;
import static com.edu360.api.approval.StandaloneCollegeApprovalChain.PRINCIPAL;
import static com.edu360.api.approval.StandaloneCollegeApprovalChain.VICE_PRINCIPAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Holders;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;

/** The standalone-college ladder (TPA-16): every kind against every combination of filled posts. */
class StandaloneCollegeApprovalChainTest {

    private static final String ACCOUNTANT = "COLLEGE_ACCOUNTANT";

    /** All 16 combinations of (principal, vicePrincipal, management, governingBody). */
    private static List<Holders> allHolders() {
        List<Holders> out = new ArrayList<>();
        for (int mask = 0; mask < 16; mask++) {
            out.add(new Holders((mask & 8) != 0, (mask & 4) != 0, (mask & 2) != 0, (mask & 1) != 0));
        }
        return out;
    }

    private static String firstOf(Holders h, String... order) {
        for (String role : order) {
            if (h.has(StandaloneCollegeApprovalChain.COLLEGE_POSTS, role)) return role;
        }
        return null;
    }

    private static List<String> list(String... roles) {
        List<String> out = new ArrayList<>();
        for (String r : roles) if (r != null) out.add(r);
        return List.copyOf(out);
    }

    // ---- MONEY

    static Stream<Arguments> moneyRows() {
        List<Arguments> rows = new ArrayList<>();
        for (Holders h : allHolders()) {
            // Ordinary requester: first of P / M / GB, then final M else GB unless that level already decided.
            String first = firstOf(h, PRINCIPAL, MANAGEMENT, GOVERNING_BODY);
            String fin = (MANAGEMENT.equals(first) || GOVERNING_BODY.equals(first)) ? null
                    : firstOf(h, MANAGEMENT, GOVERNING_BODY);
            rows.add(Arguments.of(ACCOUNTANT, h, list(first, fin)));
            // Principal (College) requester: M, else GB; never the Principal.
            rows.add(Arguments.of(PRINCIPAL, h, list(firstOf(h, MANAGEMENT, GOVERNING_BODY))));
            // Management requester: GB, else Principal; then the final step cannot be Management (the requester).
            String mFirst = firstOf(h, GOVERNING_BODY, PRINCIPAL);
            String mFinal = GOVERNING_BODY.equals(mFirst) ? null : firstOf(h, GOVERNING_BODY);
            rows.add(Arguments.of(MANAGEMENT, h, list(mFirst, mFinal)));
        }
        return rows.stream();
    }

    @ParameterizedTest
    @MethodSource("moneyRows")
    void money(String requester, Holders holders, List<String> expected) {
        List<String> steps = StandaloneCollegeApprovalChain.steps(Kind.MONEY, requester, holders);
        assertEquals(expected, steps);
        assertFalse(steps.contains(requester));
        assertFalse(steps.contains(VICE_PRINCIPAL));
    }

    // ---- RECORDS (never the Vice Principal, D1 §13.3)

    static Stream<Arguments> recordsRows() {
        List<Arguments> rows = new ArrayList<>();
        for (Holders h : allHolders()) {
            rows.add(Arguments.of(ACCOUNTANT, h, list(firstOf(h, PRINCIPAL, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(VICE_PRINCIPAL, h, list(firstOf(h, PRINCIPAL, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(PRINCIPAL, h, list(firstOf(h, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(MANAGEMENT, h, list(firstOf(h, PRINCIPAL, GOVERNING_BODY))));
        }
        return rows.stream();
    }

    @ParameterizedTest
    @MethodSource("recordsRows")
    void records(String requester, Holders holders, List<String> expected) {
        List<String> steps = StandaloneCollegeApprovalChain.steps(Kind.RECORDS, requester, holders);
        assertEquals(expected, steps);
        assertFalse(steps.contains(VICE_PRINCIPAL));
        assertFalse(steps.contains(requester));
    }

    // ---- EXAM TIMETABLE (Vice Principal first)

    static Stream<Arguments> examRows() {
        List<Arguments> rows = new ArrayList<>();
        for (Holders h : allHolders()) {
            rows.add(Arguments.of("EXAM_CONTROLLER", h,
                    list(firstOf(h, VICE_PRINCIPAL, PRINCIPAL, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(VICE_PRINCIPAL, h, list(firstOf(h, PRINCIPAL, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(PRINCIPAL, h, list(firstOf(h, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(MANAGEMENT, h, list(firstOf(h, VICE_PRINCIPAL, PRINCIPAL, GOVERNING_BODY))));
        }
        return rows.stream();
    }

    @ParameterizedTest
    @MethodSource("examRows")
    void examTimetable(String requester, Holders holders, List<String> expected) {
        List<String> steps = StandaloneCollegeApprovalChain.examTimetableSteps(requester, holders);
        assertEquals(expected, steps);
        assertFalse(steps.contains(requester));
    }

    // ---- PRINCIPAL kind (notices, community posts, events)

    static Stream<Arguments> principalRows() {
        List<Arguments> rows = new ArrayList<>();
        for (Holders h : allHolders()) {
            rows.add(Arguments.of("FACULTY", h, list(firstOf(h, PRINCIPAL, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(PRINCIPAL, h, list(firstOf(h, MANAGEMENT, GOVERNING_BODY))));
            rows.add(Arguments.of(MANAGEMENT, h, list(firstOf(h, GOVERNING_BODY, PRINCIPAL))));
        }
        return rows.stream();
    }

    @ParameterizedTest
    @MethodSource("principalRows")
    void principalKind(String requester, Holders holders, List<String> expected) {
        assertEquals(expected, StandaloneCollegeApprovalChain.steps(Kind.PRINCIPAL, requester, holders));
    }

    // ---- spot checks in plain words

    @Test
    void accountantMoneyGoesPrincipalThenManagement() {
        assertEquals(List.of(PRINCIPAL, MANAGEMENT),
                StandaloneCollegeApprovalChain.steps(Kind.MONEY, ACCOUNTANT, new Holders(true, true, true, true)));
    }

    @Test
    void recordsAreOneStepEvenWhenEveryPostIsFilled() {
        assertEquals(List.of(PRINCIPAL),
                StandaloneCollegeApprovalChain.steps(Kind.RECORDS, ACCOUNTANT, new Holders(true, true, true, true)));
    }

    @Test
    void examTimetableStartsAtTheVicePrincipal() {
        assertEquals(List.of(VICE_PRINCIPAL),
                StandaloneCollegeApprovalChain.examTimetableSteps("EXAM_CONTROLLER", new Holders(true, true, true, true)));
    }

    @Test
    void lowerCaseRequesterIsNormalised() {
        assertEquals(List.of(MANAGEMENT), StandaloneCollegeApprovalChain.steps(Kind.MONEY, " principal_college ",
                new Holders(true, true, true, true)));
    }

    @Test
    void nobodyMeansAnEmptyChain() {
        Holders nobody = new Holders(false, false, false, false);
        for (Kind kind : Kind.values()) {
            assertEquals(List.of(), StandaloneCollegeApprovalChain.steps(kind, ACCOUNTANT, nobody));
        }
        assertEquals(List.of(), StandaloneCollegeApprovalChain.examTimetableSteps(ACCOUNTANT, nobody));
    }

    // ---- HR verify in front of MONEY (payroll run, payroll unlock, salary change)

    @Test
    void hrManagerVerifiesFirstWhenPresent() {
        assertEquals(List.of(HR_MANAGER, PRINCIPAL, MANAGEMENT),
                StandaloneCollegeApprovalChain.withHrVerify(List.of(PRINCIPAL, MANAGEMENT), "PAYROLL_OFFICER", true));
    }

    @Test
    void noHrManagerLeavesTheMoneyChain() {
        assertEquals(List.of(PRINCIPAL, MANAGEMENT),
                StandaloneCollegeApprovalChain.withHrVerify(List.of(PRINCIPAL, MANAGEMENT), "PAYROLL_OFFICER", false));
    }

    @Test
    void hrManagerRequesterNeverVerifiesOwnRequest() {
        assertEquals(List.of(PRINCIPAL, MANAGEMENT),
                StandaloneCollegeApprovalChain.withHrVerify(List.of(PRINCIPAL, MANAGEMENT), "hr_manager", true));
    }

    @Test
    void hrStepIsNotAddedTwice() {
        assertEquals(List.of(HR_MANAGER, PRINCIPAL),
                StandaloneCollegeApprovalChain.withHrVerify(List.of(HR_MANAGER, PRINCIPAL), "PAYROLL_OFFICER", true));
    }
}
