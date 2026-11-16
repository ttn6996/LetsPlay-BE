package com.letsplay.social;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "user_blocks", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"blocker_account_id", "blocked_account_id"})
})
public class UserBlock {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "blocker_account_id", nullable = false, length = 36)
    private String blockerAccountId;

    @Column(name = "blocked_account_id", nullable = false, length = 36)
    private String blockedAccountId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected UserBlock() {}

    public UserBlock(String id, String blockerAccountId, String blockedAccountId) {
        this.id = id;
        this.blockerAccountId = blockerAccountId;
        this.blockedAccountId = blockedAccountId;
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public String getBlockerAccountId() { return blockerAccountId; }
    public String getBlockedAccountId() { return blockedAccountId; }
    public Instant getCreatedAt() { return createdAt; }
}
