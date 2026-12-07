package com.letsplay.room;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface RoomInvitationRepository extends JpaRepository<RoomInvitation, String> {
    List<RoomInvitation> findAllByInviteeAccountIdAndStatusOrderByCreatedAtDesc(String inviteeAccountId, String status);
    Optional<RoomInvitation> findByRoomIdAndInviteeAccountIdAndStatus(String roomId, String inviteeAccountId, String status);
    long countByInviteeAccountIdAndStatus(String inviteeAccountId, String status);
}
