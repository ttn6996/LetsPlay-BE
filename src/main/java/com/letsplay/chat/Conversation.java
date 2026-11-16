package com.letsplay.chat;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "conversations", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"participant1_account_id", "participant2_account_id"})
})
public class Conversation {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "participant1_account_id", nullable = false, length = 36)
    private String participant1AccountId;

    @Column(name = "participant2_account_id", nullable = false, length = 36)
    private String participant2AccountId;

    @Column(name = "last_message_text", length = 500)
    private String lastMessageText;

    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Conversation() {}

    public Conversation(String id, String p1, String p2) {
        this.id = id;
        // Keep order deterministic
        if (p1.compareTo(p2) < 0) {
            this.participant1AccountId = p1;
            this.participant2AccountId = p2;
        } else {
            this.participant1AccountId = p2;
            this.participant2AccountId = p1;
        }
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getParticipant1AccountId() { return participant1AccountId; }
    public String getParticipant2AccountId() { return participant2AccountId; }
    public String getLastMessageText() { return lastMessageText; }
    public Instant getLastMessageAt() { return lastMessageAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateLastMessage(String text) {
        this.lastMessageText = text != null && text.length() > 500 ? text.substring(0, 500) : text;
        this.lastMessageAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public boolean isParticipant(String accountId) {
        return participant1AccountId.equals(accountId) || participant2AccountId.equals(accountId);
    }

    public String getOtherParticipant(String accountId) {
        return participant1AccountId.equals(accountId) ? participant2AccountId : participant1AccountId;
    }
}
