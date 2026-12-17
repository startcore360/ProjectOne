package com.edu360.api.approval;

import static com.edu360.api.approval.StandaloneSchoolApprovalChain.GOVERNING_BODY;
import static com.edu360.api.approval.StandaloneSchoolApprovalChain.MANAGEMENT;
import static com.edu360.api.approval.StandaloneSchoolApprovalChain.PRINCIPAL;
import static com.edu360.api.approval.StandaloneSchoolApprovalChain.VICE_PRINCIPAL;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Holders;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;

class StandaloneSchoolApprovalChainTest {

    private static final Holders ALL = new Holders(true, true, true, true);
    private static final Holders NO_MANAGEMENT = new Holders(true, true, false, true);
    private static final Holders NO_MANAGEMENT_NO_GBA = new Holders(true, true, false, false);
    private static final Holders NO_VP = new Holders(true, false, true, true);
    private static final Holders NOBODY = new Holders(false, false, false, false);

    private static List<String> steps(Kind kind, String requester, Holders holders) {
        return StandaloneSchoolApprovalChain.steps(kind, requester, holders);
    }

    // ---- MONEY: payroll, fee structure, concession, scholarship, receipt cancel, late fine, fee month unlock

    @Test
    void moneyAccountantGoesPrincipalThenManagement() {
        assertEquals(List.of(PRINCIPAL, MANAGEMENT), steps(Kind.MONEY, "SCHOOL_ACCOUNTANT", ALL));
    }

    @Test
    void moneyGoverningBodyTakesTheManagementStepWhenThereIsNoManagement() {
        assertEquals(List.of(PRINCIPAL, GOVERNING_BODY), steps(Kind.MONEY, "SCHOOL_ACCOUNTANT", NO_MANAGEMENT));
    }

    @Test
    void moneyManagementStepIsSkippedWhenNeitherExists() {
        assertEquals(List.of(PRINCIPAL), steps(Kind.MONEY, "SCHOOL_ACCOUNTANT", NO_MANAGEMENT_NO_GBA));
    }

    @Test
    void moneyPrincipalRequesterGoesToManagementOnly() {
        assertEquals(List.of(MANAGEMENT), steps(Kind.MONEY, PRINCIPAL, ALL));
    }

    @Test
    void moneyPrincipalRequesterWithNoManagementGoesToGoverningBody() {
        assertEquals(List.of(GOVERNING_BODY), steps(Kind.MONEY, PRINCIPAL, NO_MANAGEMENT));
    }

    @Test
    void moneyManagementRequesterGoesToGoverningBody() {
        assertEquals(List.of(GOVERNING_BODY), steps(Kind.MONEY, MANAGEMENT, ALL));
    }

    @Test
    void moneyManagementRequesterWithoutGoverningBodyFallsBackToPrincipal() {
        assertEquals(List.of(PRINCIPAL), steps(Kind.MONEY, MANAGEMENT, new Holders(true, true, true, false)));
    }

    @Test
    void moneyWithNoPrincipalManagementDecidesOnce() {
        assertEquals(List.of(MANAGEMENT), steps(Kind.MONEY, "SCHOOL_ACCOUNTANT", new Holders(false, true, true, true)));
    }

    @Test
    void moneyNobodyMeansBlocked() {
        assertEquals(List.of(), steps(Kind.MONEY, "SCHOOL_ACCOUNTANT", NOBODY));
    }

    // ---- RECORDS: exam timetable, attendance fix, bulk attendance, guardian, promotion, certificate, withdraw result

    @Test
    void recordsVicePrincipalFirst() {
        assertEquals(List.of(VICE_PRINCIPAL), steps(Kind.RECORDS, "SCHOOL_ADMIN", ALL));
    }

    @Test
    void recordsPrincipalWhenThereIsNoVicePrincipal() {
        assertEquals(List.of(PRINCIPAL), steps(Kind.RECORDS, "SCHOOL_ADMIN", NO_VP));
    }

    @Test
    void recordsPrincipalWhenTheVicePrincipalIsTheRequester() {
        assertEquals(List.of(PRINCIPAL), steps(Kind.RECORDS, VICE_PRINCIPAL, ALL));
    }

    @Test
    void recordsManagementWhenThePrincipalIsTheRequester() {
        assertEquals(List.of(MANAGEMENT), steps(Kind.RECORDS, PRINCIPAL, ALL));
    }

    @Test
    void recordsNeverAddAMoneyStep() {
        assertEquals(1, steps(Kind.RECORDS, "SCHOOL_ADMIN", ALL).size());
    }

    // ---- PRINCIPAL: notices, community posts, events

    @Test
    void noticesGoToThePrincipal() {
        assertEquals(List.of(PRINCIPAL), steps(Kind.PRINCIPAL, "SCHOOL_ADMIN", ALL));
        assertEquals(List.of(PRINCIPAL), steps(Kind.PRINCIPAL, "SUBJECT_TEACHER", ALL));
    }

    @Test
    void noticeFromThePrincipalGoesToManagement() {
        assertEquals(List.of(MANAGEMENT), steps(Kind.PRINCIPAL, PRINCIPAL, ALL));
    }

    @Test
    void noRequesterRoleStillWorks() {
        assertEquals(List.of(PRINCIPAL, MANAGEMENT), steps(Kind.MONEY, null, ALL));
    }

    @Test
    void requesterRoleIsCaseInsensitive() {
        assertEquals(List.of(MANAGEMENT), steps(Kind.MONEY, "school_principal", ALL));
    }

    @Test
    void anApproverIsNeverTwiceInOneChain() {
        for (Kind kind : Kind.values()) {
            for (String requester : new String[] {PRINCIPAL, VICE_PRINCIPAL, MANAGEMENT, GOVERNING_BODY, "SCHOOL_ACCOUNTANT"}) {
                List<String> chain = steps(kind, requester, ALL);
                assertEquals(chain.size(), chain.stream().distinct().count(), kind + "/" + requester);
                assertEquals(false, chain.contains(requester), kind + "/" + requester + " approves itself");
            }
        }
    }
}
