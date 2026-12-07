package com.letsplay.room;

import com.letsplay.auth.Account;
import com.letsplay.auth.AccountRepository;
import com.letsplay.media.PhotoAuthService;
import com.letsplay.media.UserIdentity;
import com.letsplay.social.UserBlockRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class RoomInvitationService {

    private final RoomInvitationRepository invitations;
    private final RoomRepository rooms;
    private final MembershipRepository memberships;
    private final AccountRepository accounts;
    private final UserBlockRepository blocks;
    private final RoomService roomService;
    private final PhotoAuthService authService;

    public RoomInvitationService(
            RoomInvitationRepository invitations,
            RoomRepository rooms,
            MembershipRepository memberships,
            AccountRepository accounts,
            UserBlockRepository blocks,
            RoomService roomService,
            PhotoAuthService authService
    ) {
        this.invitations = invitations;
        this.rooms = rooms;
        this.memberships = memberships;
        this.accounts = accounts;
        this.blocks = blocks;
        this.roomService = roomService;
        this.authService = authService;
    }

    @Transactional
    public List<RoomInvitationDtos.RoomInvitationView> inviteToRoom(
            String roomId,
            String token,
            RoomInvitationDtos.CreateInvitationsRequest request
    ) {
        RoomAccess access = roomService.authorize(roomId, token);
        Room room = access.room();
        if (!"OPEN".equals(room.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Phòng hiện không nhận thành viên mới.");
        }

        UserIdentity inviter = authService.resolveIdentity(token);
        LinkedHashSet<String> targets = new LinkedHashSet<>();
        if (request != null && request.targetAccountId() != null && !request.targetAccountId().isBlank()) {
            targets.add(request.targetAccountId().trim());
        }
        if (request != null && request.targetAccountIds() != null) {
            for (String id : request.targetAccountIds()) {
                if (id != null && !id.isBlank()) {
                    targets.add(id.trim());
                }
            }
        }
        if (targets.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất một người bạn để mời vào kèo.");
        }

        List<RoomInvitationDtos.RoomInvitationView> created = new ArrayList<>();
        for (String targetId : targets) {
            if (targetId.equals(inviter.accountId())) {
                continue;
            }
            Account invitee = accounts.findById(targetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng: " + targetId));

            if (blocks.isBlockedEitherWay(inviter.accountId(), targetId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể mời người dùng do thiết lập chặn.");
            }
            if (memberships.findByRoomIdAndAccountId(roomId, targetId).isPresent()) {
                continue; // Already in the room
            }
            Optional<RoomInvitation> existingPending = invitations.findByRoomIdAndInviteeAccountIdAndStatus(roomId, targetId, "PENDING");
            RoomInvitation inv = existingPending.orElseGet(() -> invitations.save(new RoomInvitation(roomId, inviter.accountId(), targetId)));
            created.add(toView(inv, room, inviter.displayName(), invitee.getDisplayName()));
        }
        return created;
    }

    @Transactional(readOnly = true)
    public List<RoomInvitationDtos.RoomInvitationView> getMyInvitations(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<RoomInvitation> pending = invitations.findAllByInviteeAccountIdAndStatusOrderByCreatedAtDesc(me.accountId(), "PENDING");
        if (pending.isEmpty()) return List.of();

        Map<String, Room> roomMap = rooms.findAllById(pending.stream().map(RoomInvitation::getRoomId).distinct().toList())
                .stream().collect(Collectors.toMap(Room::getId, r -> r));
        Map<String, Account> inviterMap = accounts.findAllById(pending.stream().map(RoomInvitation::getInviterAccountId).distinct().toList())
                .stream().collect(Collectors.toMap(Account::getId, a -> a));

        return pending.stream().map(inv -> {
            Room room = roomMap.get(inv.getRoomId());
            if (room == null) return null;
            Account inviter = inviterMap.get(inv.getInviterAccountId());
            return toView(inv, room, inviter != null ? inviter.getDisplayName() : "Thành viên", me.displayName());
        }).filter(Objects::nonNull).toList();
    }

    @Transactional
    public RoomResponse acceptInvitation(String invitationId, String token) {
        UserIdentity me = authService.resolveIdentity(token);
        RoomInvitation inv = invitations.findById(invitationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lời mời vào kèo."));
        if (!inv.getInviteeAccountId().equals(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải người nhận lời mời này.");
        }
        if (!"PENDING".equals(inv.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lời mời này đã được xử lý trước đó.");
        }
        Room room = rooms.findById(inv.getRoomId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phòng."));
        if (!"OPEN".equals(room.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Phòng hiện không nhận thành viên mới.");
        }
        inv.accept();
        invitations.save(inv);
        return roomService.joinByInvitation(room, me.accountId(), me.displayName());
    }

    @Transactional
    public void rejectInvitation(String invitationId, String token) {
        UserIdentity me = authService.resolveIdentity(token);
        RoomInvitation inv = invitations.findById(invitationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lời mời vào kèo."));
        if (!inv.getInviteeAccountId().equals(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải người nhận lời mời này.");
        }
        if (!"PENDING".equals(inv.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lời mời này đã được xử lý trước đó.");
        }
        inv.reject();
        invitations.save(inv);
    }

    private RoomInvitationDtos.RoomInvitationView toView(
            RoomInvitation inv, Room room, String inviterName, String inviteeName
    ) {
        return new RoomInvitationDtos.RoomInvitationView(
                inv.getId(),
                room.getId(),
                room.getName(),
                room.getInviteCode(),
                room.getEventDate(),
                room.getEventTime(),
                room.getRegion(),
                inv.getInviterAccountId(),
                inviterName,
                inv.getInviteeAccountId(),
                inviteeName,
                inv.getStatus(),
                inv.getCreatedAt()
        );
    }
}
