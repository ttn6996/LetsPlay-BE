package com.letsplay.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ConversationWatermarkRepository extends JpaRepository<ConversationWatermark, ConversationWatermark.WatermarkId> {
    Optional<ConversationWatermark> findByConversationIdAndAccountId(String conversationId, String accountId);
}
