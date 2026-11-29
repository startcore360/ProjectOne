package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class StudentCredentialHandoffTest {
    @Test void credentialsAreOneTimeInMemoryAndExpireFromTheHandoffOnConsume() {
        StudentCredentialHandoff handoff = new StudentCredentialHandoff();
        UUID jobId = UUID.randomUUID();
        var credential = new StudentCredentialHandoff.StudentCredential("Student", "ADM-01", "temporary-only");
        handoff.publishCreatedStudentCredentials(jobId, List.of(credential));

        assertThat(handoff.consumeCreatedStudentCredentials(jobId)).containsExactly(credential);
        assertThat(handoff.consumeCreatedStudentCredentials(jobId)).isEmpty();
    }

    @Test void emptyCredentialSetsAreNotStored() {
        StudentCredentialHandoff handoff = new StudentCredentialHandoff();
        UUID jobId = UUID.randomUUID();
        handoff.publishCreatedStudentCredentials(jobId, List.of());
        assertThat(handoff.consumeCreatedStudentCredentials(jobId)).isEmpty();
    }
}
