package com.letsplay.social;

import com.letsplay.auth.Account;
import com.letsplay.auth.AccountRepository;
import com.letsplay.media.PhotoAuthService;
import com.letsplay.media.UserIdentity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class FriendService {

    private final FriendshipRepository friendships;
    private final UserBlockRepository blocks;
    private final AccountRepository accounts;
    private final PhotoAuthService authService;

    public FriendService(
            FriendshipRepository friendships,
            UserBlockRepository blocks,
            AccountRepository accounts,
            PhotoAuthService authService
    ) {
        this.friendships = friendships;
        this.blocks = blocks;
        this.accounts = accounts;
        this.authService = authService;
    }

    @Transactional
    public FriendDtos.FriendRequestView sendRequest(String token, String targetAccountId) {
        UserIdentity me = authService.resolveIdentity(token);
        if (me.accountId().equals(targetAccountId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tự kết bạn với chính mình.");
        }
        Account target = accounts.findById(targetAccountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng."));

        if (blocks.isBlockedEitherWay(me.accountId(), targetAccountId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể gửi yêu cầu kết bạn do thiết lập chặn.");
        }

        Optional<Friendship> existing = friendships.findBetween(me.accountId(), targetAccountId);
        if (existing.isPresent()) {
            Friendship f = existing.get();
            if ("ACCEPTED".equals(f.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Hai bạn đã là bạn bè.");
            }
            if ("PENDING".equals(f.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Yêu cầu kết bạn đã tồn tại.");
            }
            friendships.delete(f);
        }

        Friendship friendship = friendships.save(new Friendship(UUID.randomUUID().toString(), me.accountId(), targetAccountId));
        return new FriendDtos.FriendRequestView(
                friendship.getId(),
                me.accountId(),
                me.displayName(),
                target.getId(),
                target.getDisplayName(),
                friendship.getStatus(),
                friendship.getCreatedAt()
        );
    }

    @Transactional
    public void acceptRequest(String token, String requestId) {
        UserIdentity me = authService.resolveIdentity(token);
        Friendship friendship = friendships.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu kết bạn."));

        if (!friendship.getAddresseeAccountId().equals(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải người nhận yêu cầu này.");
        }

        if (blocks.isBlockedEitherWay(friendship.getRequesterAccountId(), friendship.getAddresseeAccountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể kết bạn do thiết lập chặn.");
        }

        friendship.accept();
        friendships.save(friendship);
    }

    @Transactional
    public void rejectRequest(String token, String requestId) {
        UserIdentity me = authService.resolveIdentity(token);
        Friendship friendship = friendships.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu kết bạn."));

        if (!friendship.getAddresseeAccountId().equals(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải người nhận yêu cầu này.");
        }
        friendship.reject();
        friendships.save(friendship);
    }

    @Transactional(readOnly = true)
    public List<FriendDtos.FriendView> getFriends(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<Friendship> list = friendships.findAllAcceptedFriends(me.accountId());
        List<FriendDtos.FriendView> res = new ArrayList<>();
        for (Friendship f : list) {
            String friendId = f.getRequesterAccountId().equals(me.accountId())
                    ? f.getAddresseeAccountId()
                    : f.getRequesterAccountId();

            if (blocks.isBlockedEitherWay(me.accountId(), friendId)) continue;

            accounts.findById(friendId).ifPresent(acc -> res.add(new FriendDtos.FriendView(
                    f.getId(),
                    acc.getId(),
                    acc.getEmail(),
                    acc.getDisplayName(),
                    null,
                    f.getRelationshipStartedAt()
            )));
        }
        return res;
    }

    @Transactional(readOnly = true)
    public Map<String, List<FriendDtos.FriendRequestView>> getRequests(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<Friendship> incoming = friendships.findAllByAddresseeAccountIdAndStatus(me.accountId(), "PENDING");
        List<Friendship> outgoing = friendships.findAllByRequesterAccountIdAndStatus(me.accountId(), "PENDING");

        var incomingViews = incoming.stream().map(f -> {
            Account sender = accounts.findById(f.getRequesterAccountId()).orElse(null);
            return new FriendDtos.FriendRequestView(
                    f.getId(),
                    f.getRequesterAccountId(),
                    sender != null ? sender.getDisplayName() : "Ẩn danh",
                    me.accountId(),
                    me.displayName(),
                    f.getStatus(),
                    f.getCreatedAt()
            );
        }).toList();

        var outgoingViews = outgoing.stream().map(f -> {
            Account receiver = accounts.findById(f.getAddresseeAccountId()).orElse(null);
            return new FriendDtos.FriendRequestView(
                    f.getId(),
                    me.accountId(),
                    me.displayName(),
                    f.getAddresseeAccountId(),
                    receiver != null ? receiver.getDisplayName() : "Ẩn danh",
                    f.getStatus(),
                    f.getCreatedAt()
            );
        }).toList();

        return Map.of("incoming", incomingViews, "outgoing", outgoingViews);
    }

    @Transactional
    public void blockUser(String token, String targetAccountId) {
        UserIdentity me = authService.resolveIdentity(token);
        if (me.accountId().equals(targetAccountId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể chặn chính mình.");
        }
        accounts.findById(targetAccountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng."));

        if (blocks.findByBlockerAccountIdAndBlockedAccountId(me.accountId(), targetAccountId).isEmpty()) {
            blocks.save(new UserBlock(UUID.randomUUID().toString(), me.accountId(), targetAccountId));
        }
    }

    @Transactional
    public void unblockUser(String token, String targetAccountId) {
        UserIdentity me = authService.resolveIdentity(token);
        blocks.findByBlockerAccountIdAndBlockedAccountId(me.accountId(), targetAccountId)
                .ifPresent(blocks::delete);
    }

    @Transactional(readOnly = true)
    public List<FriendDtos.BlockView> getBlockedUsers(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        return blocks.findAllByBlockerAccountId(me.accountId()).stream().map(b -> {
            Account acc = accounts.findById(b.getBlockedAccountId()).orElse(null);
            return new FriendDtos.BlockView(
                    b.getId(),
                    b.getBlockedAccountId(),
                    acc != null ? acc.getDisplayName() : "Ẩn danh",
                    b.getCreatedAt()
            );
        }).toList();
    }
}
