package com.edu360.api.academic.meeting;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * WHAT: creates a meeting in an outside meeting app (Zoom, Google Meet, Microsoft Teams) for one online class.
 *
 * <p>WHY an interface: no account exists yet (UD-45), so by default there is no provider at all and people type the
 * link themselves. A real provider only has to implement this and be switched on with {@code app.meetings.provider}.
 * An implementation must use short timeouts and throw any RuntimeException when it fails; nothing is saved then.
 */
public interface MeetingProvider {
    Meeting create(OnlineClass onlineClass);

    record OnlineClass(String title, LocalDate day, LocalTime start, LocalTime end) {}

    /** provider is one of ZOOM, GOOGLE_MEET, MS_TEAMS (the values app.meeting_link accepts). */
    record Meeting(String provider, String joinUrl, String externalId) {}
}
