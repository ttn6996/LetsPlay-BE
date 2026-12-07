package com.letsplay.room;

import com.letsplay.media.PhotoAuthService;
import com.letsplay.media.UserIdentity;
import com.letsplay.social.FriendshipRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private final JdbcTemplate db;
    private final PhotoAuthService authService;
    private final MembershipRepository memberships;
    private final FriendshipRepository friendships;
    private final RoomInvitationRepository roomInvitations;

    public NotificationService(
            JdbcTemplate db,
            PhotoAuthService authService,
            MembershipRepository memberships,
            FriendshipRepository friendships,
            RoomInvitationRepository roomInvitations
    ) {
        this.db = db;
        this.authService = authService;
        this.memberships = memberships;
        this.friendships = friendships;
        this.roomInvitations = roomInvitations;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMyNotifications(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<String> myMemberIds = memberships.findAllByAccountIdOrderByCreatedAtDesc(me.accountId()).stream()
                .map(Membership::getId)
                .toList();

        List<Map<String, Object>> items = List.of();
        long unreadNotifications = 0;
        if (!myMemberIds.isEmpty()) {
            String placeholders = String.join(",", java.util.Collections.nCopies(myMemberIds.size(), "?"));
            String sql = "SELECT n.id, n.room_id, r.name, n.notification_type, n.title, n.body, n.created_at, n.read_at " +
                    "FROM room_notifications n JOIN rooms r ON r.id = n.room_id " +
                    "WHERE n.membership_id IN (" + placeholders + ") ORDER BY n.created_at DESC LIMIT 50";
            items = db.query(sql, (rs, n) -> Map.<String, Object>of(
                    "id", rs.getString(1),
                    "roomId", rs.getString(2),
                    "roomName", rs.getString(3),
                    "type", rs.getString(4),
                    "title", rs.getString(5),
                    "body", rs.getString(6),
                    "createdAt", rs.getTimestamp(7).toInstant().toString(),
                    "read", rs.getTimestamp(8) != null
            ), myMemberIds.toArray());
            unreadNotifications = items.stream().filter(i -> Boolean.FALSE.equals(i.get("read"))).count();
        }

        long pendingFriendRequests = friendships.findAllByAddresseeAccountIdAndStatus(me.accountId(), "PENDING").size();
        long pendingRoomInvitations = roomInvitations.countByInviteeAccountIdAndStatus(me.accountId(), "PENDING");

        return Map.of(
                "unreadCount", unreadNotifications,
                "pendingFriendRequests", pendingFriendRequests,
                "pendingRoomInvitations", pendingRoomInvitations,
                "notifications", items
        );
    }

    @Transactional
    public void markAllRead(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<String> myMemberIds = memberships.findAllByAccountIdOrderByCreatedAtDesc(me.accountId()).stream()
                .map(Membership::getId)
                .toList();
        if (myMemberIds.isEmpty()) return;

        String placeholders = String.join(",", java.util.Collections.nCopies(myMemberIds.size(), "?"));
        db.update(
                "UPDATE room_notifications SET read_at = now() WHERE membership_id IN (" + placeholders + ") AND read_at IS NULL",
                myMemberIds.toArray()
        );
    }
}
