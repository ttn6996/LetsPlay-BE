package com.letsplay.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, String> {

    List<ConversationMessage> findAllByConversationIdOrderBySequenceAsc(String conversationId);

    @Query("SELECT COALESCE(MAX(m.sequence), 0) FROM ConversationMessage m WHERE m.conversationId = :conversationId")
    long findMaxSequence(@Param("conversationId") String conversationId);

    Optional<ConversationMessage> findByClientMutationId(String clientMutationId);
}
