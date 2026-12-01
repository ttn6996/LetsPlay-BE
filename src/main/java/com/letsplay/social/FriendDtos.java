package com.letsplay.social;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public class FriendDtos {

    public record FriendRequestCreate(String targetAccountId, String userCode) {}

    public record FriendRequestByCodeCreate(@NotBlank String userCode) {}

    public record MyFriendCodeView(
            String accountId,
            String userCode,
            String displayName
    ) {}

    public record UserLookupView(
            String accountId,
            String userCode,
            String displayName,
            String avatarUrl,
            String relationshipStatus
    ) {}

    public record FriendView(
            String friendshipId,
            String accountId,
            String userCode,
            String email,
            String displayName,
            String avatarUrl,
            Instant friendsSince
    ) {}

    public record FriendRequestView(
            String id,
            String senderAccountId,
            String senderUserCode,
            String senderDisplayName,
            String receiverAccountId,
            String receiverUserCode,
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
