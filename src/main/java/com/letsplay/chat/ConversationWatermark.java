package com.letsplay.chat;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "conversation_watermarks")
@IdClass(ConversationWatermark.WatermarkId.class)
public class ConversationWatermark {

    @Id
    @Column(name = "conversation_id", length = 36)
    private String conversationId;

    @Id
    @Column(name = "account_id", length = 36)
    private String accountId;

    @Column(name = "last_read_sequence", nullable = false)
    private long lastReadSequence;

    @Column(name = "last_delivered_sequence", nullable = false)
    private long lastDeliveredSequence;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ConversationWatermark() {}

    public ConversationWatermark(String conversationId, String accountId, long lastReadSequence) {
        this.conversationId = conversationId;
        this.accountId = accountId;
        this.lastReadSequence = lastReadSequence;
        this.lastDeliveredSequence = lastReadSequence;
        this.updatedAt = Instant.now();
    }

    public String getConversationId() { return conversationId; }
    public String getAccountId() { return accountId; }
    public long getLastReadSequence() { return lastReadSequence; }
    public long getLastDeliveredSequence() { return lastDeliveredSequence; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateRead(long seq) {
        if (seq > this.lastReadSequence) {
            this.lastReadSequence = seq;
            this.updatedAt = Instant.now();
        }
    }

    public static class WatermarkId implements Serializable {
        private String conversationId;
        private String accountId;

        public WatermarkId() {}
        public WatermarkId(String conversationId, String accountId) {
            this.conversationId = conversationId;
            this.accountId = accountId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            WatermarkId that = (WatermarkId) o;
            return Objects.equals(conversationId, that.conversationId) && Objects.equals(accountId, that.accountId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(conversationId, accountId);
        }
    }
}
