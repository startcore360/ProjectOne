package com.edu360.api.selfservice.dto;

import java.time.Instant;
import java.util.UUID;

public record NoticeDto(
        UUID noticeId,
        String noticeLevel,
        String noticeKind,
        String title,
        String body,
        String authoredActiveRole,
        Instant publishedAt,
        UUID institutionId,
        boolean requiresAcknowledgment,
        boolean acknowledged,
        /** Who the notice was written for (CT-16): INSTITUTION, SECTION, ... and the group's name, such as "Grade 2 B". */
        String audienceKind,
        String audienceLabel
) {
    public NoticeDto(UUID noticeId,String noticeLevel,String noticeKind,String title,String body,String authoredActiveRole,Instant publishedAt) {
        this(noticeId,noticeLevel,noticeKind,title,body,authoredActiveRole,publishedAt,null,false,false,null,null);
    }
}
