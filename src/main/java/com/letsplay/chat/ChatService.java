package com.letsplay.chat;

import com.letsplay.auth.Account;
import com.letsplay.auth.AccountRepository;
import com.letsplay.media.PhotoAuthService;
import com.letsplay.media.UserIdentity;
import com.letsplay.room.MembershipRepository;
import com.letsplay.social.FriendshipRepository;
import com.letsplay.social.UserBlockRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class ChatService {

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final ConversationWatermarkRepository watermarks;
    private final UserBlockRepository blocks;
    private final FriendshipRepository friendships;
    private final MembershipRepository memberships;
    private final AccountRepository accounts;
    private final PhotoAuthService authService;

    public ChatService(
            ConversationRepository conversations,
            ConversationMessageRepository messages,
            ConversationWatermarkRepository watermarks,
            UserBlockRepository blocks,
            FriendshipRepository friendships,
            MembershipRepository memberships,
            AccountRepository accounts,
            PhotoAuthService authService
    ) {
        this.conversations = conversations;
        this.messages = messages;
        this.watermarks = watermarks;
        this.blocks = blocks;
        this.friendships = friendships;
        this.memberships = memberships;
        this.accounts = accounts;
        this.authService = authService;
    }

    @Transactional
    public ChatDtos.ConversationView getOrCreateDirectConversation(String token, String peerUserId) {
        UserIdentity me = authService.resolveIdentity(token);
        if (me.accountId().equals(peerUserId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "SELF_CONVERSATION_NOT_ALLOWED: Không thể tự trò chuyện với chính mình.");
        }

        Account peer = accounts.findById(peerUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng."));

        if (blocks.isBlockedEitherWay(me.accountId(), peerUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "MESSAGING_NOT_ALLOWED: Không thể nhắn tin do thiết lập chặn.");
        }

        // Verify relationship: friends OR sharing active room membership (PC-08)
        boolean areFriends = friendships.findBetween(me.accountId(), peerUserId)
                .filter(f -> "ACCEPTED".equals(f.getStatus())).isPresent();
        boolean sharingRoom = false;
        if (!areFriends) {
            var myRooms = memberships.findAllByAccountIdOrderByCreatedAtDesc(me.accountId()).stream().map(m -> m.getRoomId()).toList();
            var peerRooms = memberships.findAllByAccountIdOrderByCreatedAtDesc(peerUserId).stream().map(m -> m.getRoomId()).toList();
            sharingRoom = myRooms.stream().anyMatch(peerRooms::contains);
        }

        if (!areFriends && !sharingRoom) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "MESSAGING_NOT_ALLOWED: Chỉ có thể nhắn tin riêng với bạn bè hoặc thành viên cùng phòng.");
        }

        Conversation conv = conversations.findBetween(me.accountId(), peerUserId).orElseGet(() ->
                conversations.save(new Conversation(UUID.randomUUID().toString(), me.accountId(), peerUserId))
        );

        long maxSeq = messages.findMaxSequence(conv.getId());
        long lastRead = watermarks.findByConversationIdAndAccountId(conv.getId(), me.accountId())
                .map(ConversationWatermark::getLastReadSequence).orElse(0L);

        ChatDtos.UserRef peerRef = new ChatDtos.UserRef(peer.getId(), peer.getDisplayName(), null);
        return new ChatDtos.ConversationView(
                conv.getId(),
                peerRef,
                conv.getLastMessageText(),
                conv.getLastMessageAt(),
                Math.max(0, maxSeq - lastRead),
                conv.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<ChatDtos.ConversationView> getMyConversations(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<Conversation> list = conversations.findAllForAccount(me.accountId());
        List<ChatDtos.ConversationView> views = new ArrayList<>();

        for (Conversation conv : list) {
            String peerId = conv.getOtherParticipant(me.accountId());
            Account peer = accounts.findById(peerId).orElse(null);
            if (peer == null) continue;

            long maxSeq = messages.findMaxSequence(conv.getId());
            long lastRead = watermarks.findByConversationIdAndAccountId(conv.getId(), me.accountId())
                    .map(ConversationWatermark::getLastReadSequence).orElse(0L);

            views.add(new ChatDtos.ConversationView(
                    conv.getId(),
                    new ChatDtos.UserRef(peer.getId(), peer.getDisplayName(), null),
                    conv.getLastMessageText(),
                    conv.getLastMessageAt(),
                    Math.max(0, maxSeq - lastRead),
                    conv.getUpdatedAt()
            ));
        }
        return views;
    }

    @Transactional
    public ChatDtos.MessageView sendMessage(String token, String conversationId, ChatDtos.SendMessageRequest req) {
        UserIdentity me = authService.resolveIdentity(token);
        Conversation conv = conversations.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy cuộc hội thoại."));

        if (!conv.isParticipant(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không thuộc cuộc trò chuyện này.");
        }

        String peerId = conv.getOtherParticipant(me.accountId());
        if (blocks.isBlockedEitherWay(me.accountId(), peerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "MESSAGING_NOT_ALLOWED: Không thể gửi tin nhắn do thiết lập chặn.");
        }

        // Check idempotency if clientMutationId provided
        if (req.clientMutationId() != null && !req.clientMutationId().isBlank()) {
            var existing = messages.findByClientMutationId(req.clientMutationId());
            if (existing.isPresent()) {
                var m = existing.get();
                return new ChatDtos.MessageView(
                        m.getId(), m.getConversationId(), m.getSenderAccountId(), me.displayName(),
                        m.getText(), m.getReferencePlacementId(), m.getSequence(), m.getState(), m.getCreatedAt()
                );
            }
        }

        long nextSeq = messages.findMaxSequence(conversationId) + 1;
        ConversationMessage msg = messages.save(new ConversationMessage(
                UUID.randomUUID().toString(),
                conversationId,
                me.accountId(),
                req.text().trim(),
                req.referencePlacementId(),
                nextSeq,
                req.clientMutationId()
        ));

        conv.updateLastMessage(req.text().trim());
        conversations.save(conv);

        // Update sender watermark
        ConversationWatermark wm = watermarks.findByConversationIdAndAccountId(conversationId, me.accountId())
                .orElseGet(() -> new ConversationWatermark(conversationId, me.accountId(), nextSeq));
        wm.updateRead(nextSeq);
        watermarks.save(wm);

        return new ChatDtos.MessageView(
                msg.getId(),
                msg.getConversationId(),
                me.accountId(),
                me.displayName(),
                msg.getText(),
                msg.getReferencePlacementId(),
                msg.getSequence(),
                msg.getState(),
                msg.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<ChatDtos.MessageView> getMessages(String token, String conversationId) {
        UserIdentity me = authService.resolveIdentity(token);
        Conversation conv = conversations.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy cuộc hội thoại."));

        if (!conv.isParticipant(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không thuộc cuộc trò chuyện này.");
        }

        List<ConversationMessage> list = messages.findAllByConversationIdOrderBySequenceAsc(conversationId);
        Map<String, String> nameCache = new HashMap<>();

        return list.stream().map(m -> {
            String senderName = nameCache.computeIfAbsent(m.getSenderAccountId(), id ->
                    accounts.findById(id).map(Account::getDisplayName).orElse("Ẩn danh")
            );
            return new ChatDtos.MessageView(
                    m.getId(),
                    m.getConversationId(),
                    m.getSenderAccountId(),
                    senderName,
                    m.getText(),
                    m.getReferencePlacementId(),
                    m.getSequence(),
                    m.getState(),
                    m.getCreatedAt()
            );
        }).toList();
    }

    @Transactional
    public void updateReadWatermark(String token, String conversationId, long lastReadSequence) {
        UserIdentity me = authService.resolveIdentity(token);
        Conversation conv = conversations.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy cuộc hội thoại."));

        if (!conv.isParticipant(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không thuộc cuộc trò chuyện này.");
        }

        ConversationWatermark wm = watermarks.findByConversationIdAndAccountId(conversationId, me.accountId())
                .orElseGet(() -> new ConversationWatermark(conversationId, me.accountId(), 0L));
        wm.updateRead(lastReadSequence);
        watermarks.save(wm);
    }

    @Transactional
    public void recallMessage(String token, String messageId) {
        UserIdentity me = authService.resolveIdentity(token);
        ConversationMessage msg = messages.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tin nhắn."));

        if (!msg.getSenderAccountId().equals(me.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ người gửi mới có quyền thu hồi tin nhắn.");
        }

        msg.recall();
        messages.save(msg);
    }

    @Transactional(readOnly = true)
    public ChatDtos.UnreadSummary getUnreadSummary(String token) {
        UserIdentity me = authService.resolveIdentity(token);
        List<Conversation> list = conversations.findAllForAccount(me.accountId());
        long totalUnread = 0;

        for (Conversation conv : list) {
            long maxSeq = messages.findMaxSequence(conv.getId());
            long lastRead = watermarks.findByConversationIdAndAccountId(conv.getId(), me.accountId())
                    .map(ConversationWatermark::getLastReadSequence).orElse(0L);
            totalUnread += Math.max(0, maxSeq - lastRead);
        }

        return new ChatDtos.UnreadSummary(totalUnread, 0);
    }
}
