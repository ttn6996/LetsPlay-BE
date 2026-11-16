package com.letsplay.chat;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "conversation_messages")
public class ConversationMessage {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "conversation_id", nullable = false, length = 36)
    private String conversationId;

    @Column(name = "sender_account_id", nullable = false, length = 36)
    private String senderAccountId;

    @Column(nullable = false, length = 2000)
    private String text;

    @Column(name = "reference_placement_id", length = 36)
    private String referencePlacementId;

    @Column(nullable = false)
    private long sequence;

    @Column(nullable = false, length = 20)
    private String state; // SENT, RECALLED

    @Column(name = "client_mutation_id", length = 64)
    private String clientMutationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ConversationMessage() {}

    public ConversationMessage(String id, String conversationId, String senderAccountId, String text, String referencePlacementId, long sequence, String clientMutationId) {
        this.id = id;
        this.conversationId = conversationId;
        this.senderAccountId = senderAccountId;
        this.text = text;
        this.referencePlacementId = referencePlacementId;
        this.sequence = sequence;
        this.state = "SENT";
        this.clientMutationId = clientMutationId;
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public String getConversationId() { return conversationId; }
    public String getSenderAccountId() { return senderAccountId; }
    public String getText() { return "RECALLED".equals(state) ? "Tin nhắn đã được thu hồi" : text; }
    public String getRawText() { return text; }
    public String getReferencePlacementId() { return referencePlacementId; }
    public long getSequence() { return sequence; }
    public String getState() { return state; }
    public String getClientMutationId() { return clientMutationId; }
    public Instant getCreatedAt() { return createdAt; }

    public void recall() {
        this.state = "RECALLED";
    }
}
