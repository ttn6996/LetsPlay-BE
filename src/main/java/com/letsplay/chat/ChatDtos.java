package com.letsplay.chat;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public class ChatDtos {

    public record DirectConversationRequest(@NotBlank String peerUserId) {}

    public record SendMessageRequest(
            @NotBlank String text,
            String referencePlacementId,
            String clientMutationId
    ) {}

    public record ReadWatermarkRequest(long lastReadSequence) {}

    public record UserRef(String id, String displayName, String avatarUrl) {}

    public record ConversationView(
            String id,
            UserRef peer,
            String lastMessage,
            Instant lastMessageAt,
            long unreadCount,
            Instant updatedAt
    ) {}

    public record MessageView(
            String id,
            String conversationId,
            String senderId,
            String senderDisplayName,
            String text,
            String referencePlacementId,
            long sequence,
            String state,
            Instant createdAt
    ) {}

    public record UnreadSummary(long conversationUnreadTotal, long notificationUnreadTotal) {}
}
