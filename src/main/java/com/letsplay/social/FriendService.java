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

    @Transactional(readOnly = true)
    public FriendDtos.MyFriendCodeView getMyCode(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        Account acc = accounts.findById(me.accountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
        return new FriendDtos.MyFriendCodeView(acc.getId(), acc.getUserCode(), acc.getDisplayName());
    }

    @Transactional(readOnly = true)
    public FriendDtos.UserLookupView lookupByUserCode(String token, String rawUserCode) {
        UserIdentity me = authService.resolveIdentity(token);
        String code = normalizeUserCode(rawUserCode);
        Account target = accounts.findByUserCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng với mã này."));

        String relationshipStatus;
        if (target.getId().equals(me.accountId())) {
            relationshipStatus = "SELF";
        } else if (blocks.isBlockedEitherWay(me.accountId(), target.getId())) {
            relationshipStatus = "BLOCKED";
        } else {
            relationshipStatus = friendships.findBetween(me.accountId(), target.getId())
                    .map(f -> {
                        if ("ACCEPTED".equals(f.getStatus())) return "FRIEND";
                        if ("PENDING".equals(f.getStatus())) {
                            return f.getRequesterAccountId().equals(me.accountId())
                                    ? "PENDING_OUTGOING"
                                    : "PENDING_INCOMING";
                        }
                        return "NONE";
                    })
                    .orElse("NONE");
        }

        return new FriendDtos.UserLookupView(
                target.getId(),
                target.getUserCode(),
                target.getDisplayName(),
                null,
                relationshipStatus
        );
    }

    @Transactional
    public FriendDtos.FriendRequestView sendRequest(String token, FriendDtos.FriendRequestCreate req) {
        if (req.targetAccountId() != null && !req.targetAccountId().isBlank()) {
            return sendRequest(token, req.targetAccountId().trim());
        }
        if (req.userCode() != null && !req.userCode().isBlank()) {
            return sendRequestByCode(token, req.userCode());
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập targetAccountId hoặc userCode.");
    }

    @Transactional
    public FriendDtos.FriendRequestView sendRequestByCode(String token, String rawUserCode) {
        String code = normalizeUserCode(rawUserCode);
        Account target = accounts.findByUserCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng với mã này."));
        return sendRequest(token, target.getId());
    }

    @Transactional
    public FriendDtos.FriendRequestView sendRequest(String token, String targetAccountId) {
        UserIdentity me = authService.resolveIdentity(token);
        if (me.accountId().equals(targetAccountId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tự kết bạn với chính mình.");
        }
        Account sender = accounts.findById(me.accountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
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
                sender.getUserCode(),
                me.displayName(),
                target.getId(),
                target.getUserCode(),
                target.getDisplayName(),
                friendship.getStatus(),
                friendship.getCreatedAt()
        );
    }

    private static String normalizeUserCode(String rawUserCode) {
        if (rawUserCode == null || rawUserCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập mã người dùng 6 chữ số.");
        }
        String code = rawUserCode.trim();
        if (!code.matches("\\d{6}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã người dùng phải gồm đúng 6 chữ số.");
        }
        return code;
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

    @Transactional
    public void cancelRequest(String token, String requestId) {
        UserIdentity me = authService.resolveIdentity(token);
        Friendship friendship = friendships.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu kết bạn."));

        if (!friendship.getRequesterAccountId().equals(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ người gửi mới có quyền hủy yêu cầu kết bạn này.");
        }
        if (!"PENDING".equals(friendship.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể hủy yêu cầu đang chờ xác nhận.");
        }
        friendships.delete(friendship);
    }

    @Transactional
    public void unfriend(String token, String targetAccountId) {
        UserIdentity me = authService.resolveIdentity(token);
        if (me.accountId().equals(targetAccountId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không hợp lệ.");
        }
        Friendship friendship = friendships.findBetween(me.accountId(), targetAccountId)
                .filter(f -> "ACCEPTED".equals(f.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hai bạn chưa là bạn bè."));
        friendships.delete(friendship);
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
                    acc.getUserCode(),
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
        Account self = accounts.findById(me.accountId()).orElse(null);
        String myUserCode = self != null ? self.getUserCode() : null;
        List<Friendship> incoming = friendships.findAllByAddresseeAccountIdAndStatus(me.accountId(), "PENDING");
        List<Friendship> outgoing = friendships.findAllByRequesterAccountIdAndStatus(me.accountId(), "PENDING");

        var incomingViews = incoming.stream().map(f -> {
            Account sender = accounts.findById(f.getRequesterAccountId()).orElse(null);
            return new FriendDtos.FriendRequestView(
                    f.getId(),
                    f.getRequesterAccountId(),
                    sender != null ? sender.getUserCode() : null,
                    sender != null ? sender.getDisplayName() : "Ẩn danh",
                    me.accountId(),
                    myUserCode,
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
                    myUserCode,
                    me.displayName(),
                    f.getAddresseeAccountId(),
                    receiver != null ? receiver.getUserCode() : null,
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
