package com.edu360.api.approval;

import java.util.ArrayList;
import java.util.List;

/**
 * WHAT: the whole approval matrix of a STANDALONE SCHOOL in one pure function (decision TPA-16,
 * docs/STANDALONE_SCHOOL_HIERARCHY.md): given the kind of item, the requester's role and which posts
 * exist, it returns the ordered list of approver role codes, one per step.
 *
 * HOW: three families.
 * <ul>
 *   <li>MONEY (payroll, own salary change, fee structure, concession, scholarship, receipt cancel, late fine,
 *       fee month unlock): Principal first. A Principal requester goes to Management, then Governing Body
 *       Approver; a Management requester goes to the Governing Body Approver, then the Principal. After the
 *       first approver Management gives a final approval (the Governing Body Approver when there is no
 *       Management; skipped when neither exists).</li>
 *   <li>RECORDS (exam timetable, attendance correction, bulk attendance, guardian change, promotion,
 *       certificate, withdraw a result): Vice Principal first; the Principal when there is no Vice Principal or
 *       the Vice Principal is the requester; Management when the Principal is the requester.</li>
 *   <li>PRINCIPAL (notices, community posts, events): the Principal; Management when the Principal asks.</li>
 * </ul>
 * A role is never both requester and approver, and never appears twice in one chain (Addendum rules 11 and 12).
 * An empty result means nobody can approve: the caller blocks the request and tells the School Admin.
 *
 * WHY pure: it holds no database or Spring state, so every row of the matrix is covered by a plain unit test and
 * the colleges and universities, which never call it, cannot be affected.
 *
 * The ladder is written once against a {@link Posts} record (which role code fills each post). The school calls
 * keep the school posts ({@link #SCHOOL_POSTS}) and give exactly the same output as before; the standalone
 * college ladder ({@link StandaloneCollegeApprovalChain}) reuses the same rules with the college posts.
 */
public final class StandaloneSchoolApprovalChain {

    public static final String PRINCIPAL = "SCHOOL_PRINCIPAL";
    public static final String VICE_PRINCIPAL = "VICE_PRINCIPAL_SCHOOL";
    public static final String MANAGEMENT = "MANAGEMENT";
    public static final String GOVERNING_BODY = "GOVERNING_BODY_APPROVER";

    public enum Kind { MONEY, RECORDS, PRINCIPAL }

    /** Which role code fills each approver post (school and standalone college use different codes). */
    public record Posts(String principal, String vicePrincipal, String management, String governingBody) {}

    /** The standalone-school posts; every school call uses these. */
    public static final Posts SCHOOL_POSTS = new Posts(PRINCIPAL, VICE_PRINCIPAL, MANAGEMENT, GOVERNING_BODY);

    /** Which approver posts have an active holder at the institution. */
    public record Holders(boolean principal, boolean vicePrincipal, boolean management, boolean governingBody) {
        /** School role codes. */
        public boolean has(String role) {
            return has(SCHOOL_POSTS, role);
        }

        public boolean has(Posts posts, String role) {
            if (role == null) return false;
            if (role.equals(posts.principal())) return principal;
            if (role.equals(posts.vicePrincipal())) return vicePrincipal;
            if (role.equals(posts.management())) return management;
            if (role.equals(posts.governingBody())) return governingBody;
            return false;
        }
    }

    private StandaloneSchoolApprovalChain() {}

    /** The standalone-school matrix (school posts). */
    public static List<String> steps(Kind kind, String requesterRole, Holders holders) {
        return steps(SCHOOL_POSTS, kind, requesterRole, holders);
    }

    /** The same ladder for any set of posts. */
    public static List<String> steps(Posts posts, Kind kind, String requesterRole, Holders holders) {
        String requester = requesterRole == null ? "" : requesterRole.trim().toUpperCase(java.util.Locale.ROOT);
        String p = posts.principal();
        String vp = posts.vicePrincipal();
        String m = posts.management();
        String gb = posts.governingBody();
        List<String> chain = new ArrayList<>();
        switch (kind) {
            case MONEY -> {
                addFirstAvailable(posts, chain, requester, holders, principalFirstOrder(posts, requester));
                // The final money approval by Management (or the Governing Body Approver when there is no
                // Management), unless that level already decided as the first approver.
                if (!chain.contains(m) && !chain.contains(gb)) {
                    addFirstAvailable(posts, chain, requester, holders, List.of(m, gb));
                }
            }
            case RECORDS -> {
                List<String> order;
                if (requester.equals(vp)) {
                    order = List.of(p, m, gb);
                } else if (requester.equals(p)) {
                    // The Principal is the one asking: the level above decides, never the Vice Principal.
                    order = List.of(m, gb);
                } else if (requester.equals(m)) {
                    order = List.of(vp, p, gb);
                } else {
                    order = List.of(vp, p, m, gb);
                }
                addFirstAvailable(posts, chain, requester, holders, order);
            }
            case PRINCIPAL -> addFirstAvailable(posts, chain, requester, holders, principalFirstOrder(posts, requester));
        }
        return List.copyOf(chain);
    }

    /** Principal first; the posts above take over when the Principal is the requester. */
    private static List<String> principalFirstOrder(Posts posts, String requester) {
        if (requester.equals(posts.principal())) {
            return List.of(posts.management(), posts.governingBody());
        }
        if (requester.equals(posts.management())) {
            return List.of(posts.governingBody(), posts.principal());
        }
        return List.of(posts.principal(), posts.management(), posts.governingBody());
    }

    private static void addFirstAvailable(Posts posts, List<String> chain, String requester, Holders holders,
            List<String> order) {
        for (String role : order) {
            if (role.equals(requester) || chain.contains(role)) {
                continue;
            }
            if (holders.has(posts, role)) {
                chain.add(role);
                return;
            }
        }
    }
}
