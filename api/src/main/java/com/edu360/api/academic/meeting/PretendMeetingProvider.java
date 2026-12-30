package com.edu360.api.academic.meeting;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * A pretend meeting app for testing the screens (UD-45). Off unless app.meetings.provider=pretend, and never in
 * production. Its links end in ".invalid", an address that by standard never opens.
 */
@Component
@Profile("!prod")
@ConditionalOnProperty(name = "app.meetings.provider", havingValue = "pretend")
public class PretendMeetingProvider implements MeetingProvider {
    @Override
    public Meeting create(OnlineClass onlineClass) {
        String id = UUID.randomUUID().toString();
        return new Meeting("ZOOM", "https://pretend-meeting.invalid/" + id, "pretend-" + id);
    }
}
