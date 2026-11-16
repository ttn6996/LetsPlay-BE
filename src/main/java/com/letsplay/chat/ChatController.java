package com.letsplay.chat;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "12. Nhắn tin riêng · Direct Messaging (DM)", description = "Hội thoại trực tiếp giữa bạn bè hoặc cùng chuyến đi, gửi ảnh khoảnh khắc và quản lý đã đọc.")
public class ChatController {

    private final ChatService service;

    public ChatController(ChatService service) {
        this.service = service;
    }

    @PostMapping("/conversations/direct")
    @Operation(summary = "Mở hoặc tạo cuộc trò chuyện trực tiếp 1-1")
    @SecurityRequirement(name = "GuestSession")
    public ChatDtos.ConversationView directConversation(
            @Valid @RequestBody ChatDtos.DirectConversationRequest req,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getOrCreateDirectConversation(bearer(authorization), req.peerUserId());
    }

    @GetMapping("/conversations")
    @Operation(summary = "Danh sách cuộc trò chuyện của tôi")
    @SecurityRequirement(name = "GuestSession")
    public List<ChatDtos.ConversationView> getMyConversations(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getMyConversations(bearer(authorization));
    }

    @PostMapping("/conversations/{conversationId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Gửi tin nhắn (có thể đính kèm ảnh khoảnh khắc)")
    @SecurityRequirement(name = "GuestSession")
    public ChatDtos.MessageView sendMessage(
            @PathVariable String conversationId,
            @Valid @RequestBody ChatDtos.SendMessageRequest req,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.sendMessage(bearer(authorization), conversationId, req);
    }

    @GetMapping("/conversations/{conversationId}/messages")
    @Operation(summary = "Lịch sử tin nhắn trong cuộc trò chuyện")
    @SecurityRequirement(name = "GuestSession")
    public List<ChatDtos.MessageView> getMessages(
            @PathVariable String conversationId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getMessages(bearer(authorization), conversationId);
    }

    @PutMapping("/conversations/{conversationId}/read-watermark")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Cập nhật mốc tin nhắn đã đọc")
    @SecurityRequirement(name = "GuestSession")
    public void updateReadWatermark(
            @PathVariable String conversationId,
            @RequestBody ChatDtos.ReadWatermarkRequest req,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.updateReadWatermark(bearer(authorization), conversationId, req.lastReadSequence());
    }

    @PostMapping("/messages/{messageId}/recall")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Thu hồi tin nhắn đã gửi")
    @SecurityRequirement(name = "GuestSession")
    public void recallMessage(
            @PathVariable String messageId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.recallMessage(bearer(authorization), messageId);
    }

    @GetMapping("/me/unread-summary")
    @Operation(summary = "Tổng số tin nhắn chưa đọc của tôi")
    @SecurityRequirement(name = "GuestSession")
    public ChatDtos.UnreadSummary getUnreadSummary(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getUnreadSummary(bearer(authorization));
    }

    private static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7) : null;
    }
}
