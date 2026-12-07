package com.letsplay.room;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "room_invitations")
public class RoomInvitation {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "room_id", nullable = false, length = 36)
    private String roomId;

    @Column(name = "inviter_account_id", nullable = false, length = 36)
    private String inviterAccountId;

    @Column(name = "invitee_account_id", nullable = false, length = 36)
    private String inviteeAccountId;

    @Column(nullable = false, length = 32)
    private String status = "PENDING";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    protected RoomInvitation() {}

    public RoomInvitation(String roomId, String inviterAccountId, String inviteeAccountId) {
        this.id = UUID.randomUUID().toString();
        this.roomId = roomId;
        this.inviterAccountId = inviterAccountId;
        this.inviteeAccountId = inviteeAccountId;
        this.status = "PENDING";
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public String getRoomId() { return roomId; }
    public String getInviterAccountId() { return inviterAccountId; }
    public String getInviteeAccountId() { return inviteeAccountId; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRespondedAt() { return respondedAt; }

    public void accept() {
        this.status = "ACCEPTED";
        this.respondedAt = Instant.now();
    }

    public void reject() {
        this.status = "REJECTED";
        this.respondedAt = Instant.now();
    }
}
