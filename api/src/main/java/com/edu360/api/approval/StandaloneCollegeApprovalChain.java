package com.edu360.api.approval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Holders;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Posts;

/**
 * WHAT: the approval ladder of a STANDALONE COLLEGE in one pure function (decision TPA-16), the college twin of
 * {@link StandaloneSchoolApprovalChain}. Given the kind of item, the requester's role and which posts exist, it
 * returns the ordered approver role codes, one per step.
 *
 * HOW: it reuses the school ladder with the college posts ({@link #COLLEGE_POSTS}):
 * <ul>
 *   <li>MONEY: exactly the school MONEY rule - Principal (College), else Management, else Governing Body Approver;
 *       then a final Management (else Governing Body Approver) approval unless that level already decided.</li>
 *   <li>RECORDS: ONE step - Principal (College), else Management, else Governing Body Approver. The Vice
 *       Principal (College) does not approve college records (D1 §13.3), so the Vice Principal post is treated as
 *       empty here.</li>
 *   <li>EXAM TIMETABLE ({@link #examTimetableSteps}): Vice Principal (College) first, else Principal (College),
 *       else Management, else Governing Body Approver - the school RECORDS order with college posts.</li>
 *   <li>PRINCIPAL: the school PRINCIPAL rule with college posts.</li>
 *   <li>HR verify ({@link #withHrVerify}): payroll run, payroll unlock and salary change put the HR Manager in
 *       front of the MONEY chain when an HR Manager holds the post and is not the requester.</li>
 * </ul>
 * A role is never both requester and approver and never appears twice in one chain. An empty result means nobody
 * can approve: the caller refuses the request.
 *
 * WHY pure: every row of the table is covered by a plain unit test, and schools and universities never call it.
 */
public final class StandaloneCollegeApprovalChain {

    public static final String PRINCIPAL = "PRINCIPAL_COLLEGE";
    public static final String VICE_PRINCIPAL = "VICE_PRINCIPAL_COLLEGE";
    public static final String MANAGEMENT = StandaloneSchoolApprovalChain.MANAGEMENT;
    public static final String GOVERNING_BODY = StandaloneSchoolApprovalChain.GOVERNING_BODY;
    public static final String HR_MANAGER = "HR_MANAGER";

    public static final Posts COLLEGE_POSTS = new Posts(PRINCIPAL, VICE_PRINCIPAL, MANAGEMENT, GOVERNING_BODY);

    private StandaloneCollegeApprovalChain() {}

    public static List<String> steps(Kind kind, String requesterRole, Holders holders) {
        Holders effective = kind == Kind.RECORDS
                // D1 §13.3: college records are decided by the Principal (College), never the Vice Principal.
                ? new Holders(holders.principal(), false, holders.management(), holders.governingBody())
                : holders;
        return StandaloneSchoolApprovalChain.steps(COLLEGE_POSTS, kind, requesterRole, effective);
    }

    /** Exam timetable: Vice Principal (College), else Principal (College), else Management, else Governing Body. */
    public static List<String> examTimetableSteps(String requesterRole, Holders holders) {
        return StandaloneSchoolApprovalChain.steps(COLLEGE_POSTS, Kind.RECORDS, requesterRole, holders);
    }

    /**
     * The HR Manager verifies first (payroll run, payroll unlock, salary change) when one holds the post and is not
     * the requester; the given chain follows unchanged.
     */
    public static List<String> withHrVerify(List<String> chain, String requesterRole, boolean hrManagerHolder) {
        String requester = requesterRole == null ? "" : requesterRole.trim().toUpperCase(Locale.ROOT);
        if (!hrManagerHolder || HR_MANAGER.equals(requester) || chain.contains(HR_MANAGER)) {
            return List.copyOf(chain);
        }
        List<String> out = new ArrayList<>(chain.size() + 1);
        out.add(HR_MANAGER);
        out.addAll(chain);
        return List.copyOf(out);
    }
}
