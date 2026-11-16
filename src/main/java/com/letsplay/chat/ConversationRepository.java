package com.letsplay.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends JpaRepository<Conversation, String> {

    @Query("SELECT c FROM Conversation c WHERE (c.participant1AccountId = :a AND c.participant2AccountId = :b) OR (c.participant1AccountId = :b AND c.participant2AccountId = :a)")
    Optional<Conversation> findBetween(@Param("a") String a, @Param("b") String b);

    @Query("SELECT c FROM Conversation c WHERE c.participant1AccountId = :accountId OR c.participant2AccountId = :accountId ORDER BY c.updatedAt DESC")
    List<Conversation> findAllForAccount(@Param("accountId") String accountId);
}
