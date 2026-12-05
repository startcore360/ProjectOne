package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/** The Messages screen sends no "urgent" flag; the server must read that as "not urgent", not refuse the body. */
class DispatchRequestJsonTest {
    @Test
    void aMessageWithoutTheUrgentFlagIsReadAsNotUrgent() throws Exception {
        UUID institution = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        String json = "{\"institutionId\":\"" + institution + "\",\"recipientUserId\":\"" + recipient
                + "\",\"body\":\"hi\",\"channels\":[\"IN_APP\"]}";

        CommunicationDispatchController.DispatchRequest request =
                JsonMapper.builder().build().readValue(json, CommunicationDispatchController.DispatchRequest.class);

        assertThat(request.recipientUserId()).isEqualTo(recipient);
        assertThat(request.urgent()).isNotEqualTo(Boolean.TRUE);
    }
}
