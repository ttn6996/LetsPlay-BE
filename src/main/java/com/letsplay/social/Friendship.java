package com.letsplay.social;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "friendships", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"requester_account_id", "addressee_account_id"})
})
public class Friendship {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "requester_account_id", nullable = false, length = 36)
    private String requesterAccountId;

    @Column(name = "addressee_account_id", nullable = false, length = 36)
    private String addresseeAccountId;

    @Column(nullable = false, length = 20)
    private String status; // PENDING, ACCEPTED, REJECTED

    @Column(name = "relationship_started_at")
    private Instant relationshipStartedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Friendship() {}

    public Friendship(String id, String requesterAccountId, String addresseeAccountId) {
        this.id = id;
        this.requesterAccountId = requesterAccountId;
        this.addresseeAccountId = addresseeAccountId;
        this.status = "PENDING";
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getRequesterAccountId() { return requesterAccountId; }
    public String getAddresseeAccountId() { return addresseeAccountId; }
    public String getStatus() { return status; }
    public Instant getRelationshipStartedAt() { return relationshipStartedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void accept() {
        this.status = "ACCEPTED";
        this.relationshipStartedAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void reject() {
        this.status = "REJECTED";
        this.updatedAt = Instant.now();
    }
}
