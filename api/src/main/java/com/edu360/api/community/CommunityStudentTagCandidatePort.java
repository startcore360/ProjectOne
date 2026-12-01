package com.edu360.api.community;

import java.util.List;
import java.util.UUID;

import com.edu360.api.rbac.RbacPrincipal;

/**
 * Contract for the C18 student-photo tag picker. Implementations must return only students
 * inside the selected post audience, first name/class only, with current photo-consent state.
 */
public interface CommunityStudentTagCandidatePort {
    List<Candidate> findCandidates(RbacPrincipal principal, UUID institutionId,
            String audienceKind, UUID audienceTargetId);

    record Candidate(UUID studentProfileId, String firstName, String classLabel,
            boolean photoConsentGranted) { }
}
