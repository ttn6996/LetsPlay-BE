package com.letsplay.room;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "07. Thông báo · Push", description = "Đăng ký thông báo đẩy, thông báo trong phòng và bảng tin thông báo cá nhân hợp nhất.")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping("/me/notifications")
    @Operation(summary = "Bảng tin thông báo tổng hợp cá nhân", description = "Gom toàn bộ thông báo từ các phòng kèo của bạn kèm số lượng lời mời kết bạn và lời mời vào kèo đang chờ.")
    @SecurityRequirement(name = "GuestSession")
    public Map<String, Object> getMyNotifications(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getMyNotifications(bearer(authorization));
    }

    @PostMapping("/me/notifications/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Đánh dấu tất cả thông báo cá nhân đã đọc")
    @SecurityRequirement(name = "GuestSession")
    public void markAllRead(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.markAllRead(bearer(authorization));
    }

    private static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7) : null;
    }
}
