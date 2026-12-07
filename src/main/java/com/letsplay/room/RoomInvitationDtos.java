package com.letsplay.room;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public class RoomInvitationDtos {

    public record CreateInvitationsRequest(
            String targetAccountId,
            List<String> targetAccountIds
    ) {}

    public record RoomInvitationView(
            String id,
            String roomId,
            String roomName,
            String inviteCode,
            LocalDate eventDate,
            LocalTime eventTime,
            String region,
            String inviterAccountId,
            String inviterDisplayName,
            String inviteeAccountId,
            String inviteeDisplayName,
            String status,
            Instant createdAt
    ) {}
}
