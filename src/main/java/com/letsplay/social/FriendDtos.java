package com.letsplay.social;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public class FriendDtos {

    public record FriendRequestCreate(@NotBlank String targetAccountId) {}

    public record FriendView(
            String friendshipId,
            String accountId,
            String email,
            String displayName,
            String avatarUrl,
            Instant friendsSince
    ) {}

    public record FriendRequestView(
            String id,
            String senderAccountId,
            String senderDisplayName,
            String receiverAccountId,
            String receiverDisplayName,
            String status,
            Instant createdAt
    ) {}

    public record BlockView(
            String blockId,
            String blockedAccountId,
            String blockedDisplayName,
            Instant createdAt
    ) {}
}
