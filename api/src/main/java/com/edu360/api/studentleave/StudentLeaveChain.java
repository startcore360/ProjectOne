package com.edu360.api.studentleave;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * WHAT: builds the approval steps of one student leave request (D1 Part II §7, ref chains
 * STUDENT_LEAVE_COLLEGE and STUDENT_LEAVE_SCHOOL).
 *
 * HOW:
 *   COLLEGE  rung 1 the section's mentor (named), rung 2 the department's HOD (named), rung 3 the college
 *            Principal (by role). Up to 2 days the mentor decides; 3 to 7 days the HOD; more than 7 days the
 *            Principal. Every rung below the deciding one forwards (its approval moves the request on).
 *   SCHOOL   rung 1 the section's class teacher (named), rung 2 the School Principal (by role). Up to 3 days
 *            the class teacher decides; more needs the Principal.
 * A missing post (or a post held by the person who applied) is taken by the next rung up, and two steps in
 * a row for the same person become one step at the higher rung, so nobody acts twice (Addendum rule 12) and
 * the requester never decides their own request (rule 11).
 *
 * WHY pure: no database here, so the thresholds and fallbacks are unit-tested on their own.
 */
public final class StudentLeaveChain {

    public static final String COLLEGE_PROCESS = "STUDENT_LEAVE_COLLEGE";
    public static final String SCHOOL_PROCESS = "STUDENT_LEAVE_SCHOOL";

    public static final String MENTOR = "MENTOR";
    public static final String HOD = "HEAD_OF_DEPARTMENT";
    public static final String COLLEGE_PRINCIPAL = "PRINCIPAL_COLLEGE";
    public static final String CLASS_TEACHER = "CLASS_TEACHER";
    public static final String SCHOOL_PRINCIPAL = "SCHOOL_PRINCIPAL";

    public static final BigDecimal MENTOR_LIMIT = new BigDecimal("2");
    public static final BigDecimal HOD_LIMIT = new BigDecimal("7");
    public static final BigDecimal CLASS_TEACHER_LIMIT = new BigDecimal("3");

    /** One approval step: the role written on the step and, for a named post, the person. */
    public record Step(String roleCode, UUID userId) {}

    /** The posts found for the student's section; null when the post is empty. */
    public record Posts(UUID mentorUserId, UUID hodUserId, UUID classTeacherUserId) {}

    private StudentLeaveChain() {}

    public static boolean isStudentLeaveProcess(String processCode) {
        return COLLEGE_PROCESS.equalsIgnoreCase(processCode) || SCHOOL_PROCESS.equalsIgnoreCase(processCode);
    }

    public static String processFor(String institutionType) {
        return "SCHOOL".equalsIgnoreCase(institutionType) ? SCHOOL_PROCESS : COLLEGE_PROCESS;
    }

    public static List<Step> build(String institutionType, BigDecimal days, Posts posts, UUID requesterUserId) {
        Objects.requireNonNull(days, "days");
        Posts p = posts == null ? new Posts(null, null, null) : posts;
        List<Step> ladder = new ArrayList<>();
        int level;
        if ("SCHOOL".equalsIgnoreCase(institutionType)) {
            ladder.add(new Step(CLASS_TEACHER, usable(p.classTeacherUserId(), requesterUserId)));
            ladder.add(new Step(SCHOOL_PRINCIPAL, null));
            level = days.compareTo(CLASS_TEACHER_LIMIT) <= 0 ? 1 : 2;
        } else {
            ladder.add(new Step(MENTOR, usable(p.mentorUserId(), requesterUserId)));
            ladder.add(new Step(HOD, usable(p.hodUserId(), requesterUserId)));
            ladder.add(new Step(COLLEGE_PRINCIPAL, null));
            level = days.compareTo(MENTOR_LIMIT) <= 0 ? 1 : days.compareTo(HOD_LIMIT) <= 0 ? 2 : 3;
        }
        List<Step> chosen = new ArrayList<>();
        for (int i = 0; i < level; i++) {
            chosen.add(filled(ladder, i));
        }
        return collapse(chosen);
    }

    /** "With the mentor" and so on; null when nothing is waiting. */
    public static String stepLabel(String roleCode) {
        if (roleCode == null) return null;
        return switch (roleCode.toUpperCase(java.util.Locale.ROOT)) {
            case MENTOR -> "With the mentor";
            case HOD -> "With the HOD";
            case CLASS_TEACHER -> "With the class teacher";
            case COLLEGE_PRINCIPAL, SCHOOL_PRINCIPAL -> "With the Principal";
            default -> "Waiting for approval";
        };
    }

    /** The approval action of a step of a student leave request (Action Register 120-123). */
    public static String actionFor(String roleCode) {
        if (roleCode == null) return null;
        return switch (roleCode.toUpperCase(java.util.Locale.ROOT)) {
            case MENTOR -> "STUDENT_LEAVE_APPROVE_MENTOR";
            case HOD -> "STUDENT_LEAVE_APPROVE_HOD";
            case CLASS_TEACHER -> "STUDENT_LEAVE_APPROVE_CT";
            case COLLEGE_PRINCIPAL, SCHOOL_PRINCIPAL -> "STUDENT_LEAVE_APPROVE_PRINCIPAL";
            default -> null;
        };
    }

    private static UUID usable(UUID post, UUID requester) {
        return post != null && !post.equals(requester) ? post : null;
    }

    private static boolean isNamedRung(Step s) {
        return !COLLEGE_PRINCIPAL.equals(s.roleCode()) && !SCHOOL_PRINCIPAL.equals(s.roleCode());
    }

    /** The rung itself, or the first rung above it whose post is held (the Principal rung always is). */
    private static Step filled(List<Step> ladder, int index) {
        for (int i = index; i < ladder.size(); i++) {
            Step s = ladder.get(i);
            if (!isNamedRung(s) || s.userId() != null) {
                return s;
            }
        }
        return ladder.get(ladder.size() - 1);
    }

    /** Consecutive steps for the same person (or the same unnamed role) become one, at the higher rung. */
    private static List<Step> collapse(List<Step> steps) {
        List<Step> out = new ArrayList<>();
        for (Step s : steps) {
            if (!out.isEmpty() && samePerson(out.get(out.size() - 1), s)) {
                out.set(out.size() - 1, s);
            } else {
                out.add(s);
            }
        }
        return out;
    }

    private static boolean samePerson(Step a, Step b) {
        if (a.userId() != null || b.userId() != null) {
            return Objects.equals(a.userId(), b.userId());
        }
        return a.roleCode().equals(b.roleCode());
    }
}
