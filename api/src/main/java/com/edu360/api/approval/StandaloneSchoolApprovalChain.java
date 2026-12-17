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
 */
public final class StandaloneSchoolApprovalChain {

    public static final String PRINCIPAL = "SCHOOL_PRINCIPAL";
    public static final String VICE_PRINCIPAL = "VICE_PRINCIPAL_SCHOOL";
    public static final String MANAGEMENT = "MANAGEMENT";
    public static final String GOVERNING_BODY = "GOVERNING_BODY_APPROVER";

    public enum Kind { MONEY, RECORDS, PRINCIPAL }

    /** Which approver posts have an active holder at the institution. */
    public record Holders(boolean principal, boolean vicePrincipal, boolean management, boolean governingBody) {
        public boolean has(String role) {
            return switch (role) {
                case PRINCIPAL -> principal;
                case VICE_PRINCIPAL -> vicePrincipal;
                case MANAGEMENT -> management;
                case GOVERNING_BODY -> governingBody;
                default -> false;
            };
        }
    }

    private StandaloneSchoolApprovalChain() {}

    public static List<String> steps(Kind kind, String requesterRole, Holders holders) {
        String requester = requesterRole == null ? "" : requesterRole.trim().toUpperCase(java.util.Locale.ROOT);
        List<String> chain = new ArrayList<>();
        switch (kind) {
            case MONEY -> {
                addFirstAvailable(chain, requester, holders, principalFirstOrder(requester));
                // The final money approval by Management (or the Governing Body Approver when there is no
                // Management), unless that level already decided as the first approver.
                if (!chain.contains(MANAGEMENT) && !chain.contains(GOVERNING_BODY)) {
                    addFirstAvailable(chain, requester, holders, List.of(MANAGEMENT, GOVERNING_BODY));
                }
            }
            case RECORDS -> {
                List<String> order = switch (requester) {
                    case VICE_PRINCIPAL -> List.of(PRINCIPAL, MANAGEMENT, GOVERNING_BODY);
                    // The Principal is the one asking: the level above decides, never the Vice Principal.
                    case PRINCIPAL -> List.of(MANAGEMENT, GOVERNING_BODY);
                    case MANAGEMENT -> List.of(VICE_PRINCIPAL, PRINCIPAL, GOVERNING_BODY);
                    default -> List.of(VICE_PRINCIPAL, PRINCIPAL, MANAGEMENT, GOVERNING_BODY);
                };
                addFirstAvailable(chain, requester, holders, order);
            }
            case PRINCIPAL -> addFirstAvailable(chain, requester, holders, principalFirstOrder(requester));
        }
        return List.copyOf(chain);
    }

    /** Principal first; the posts above take over when the Principal is the requester. */
    private static List<String> principalFirstOrder(String requester) {
        return switch (requester) {
            case PRINCIPAL -> List.of(MANAGEMENT, GOVERNING_BODY);
            case MANAGEMENT -> List.of(GOVERNING_BODY, PRINCIPAL);
            default -> List.of(PRINCIPAL, MANAGEMENT, GOVERNING_BODY);
        };
    }

    private static void addFirstAvailable(List<String> chain, String requester, Holders holders, List<String> order) {
        for (String role : order) {
            if (role.equals(requester) || chain.contains(role)) {
                continue;
            }
            if (holders.has(role)) {
                chain.add(role);
                return;
            }
        }
    }
}
