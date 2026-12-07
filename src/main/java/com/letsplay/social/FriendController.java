package com.letsplay.social;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "11. Bạn bè & Chặn người dùng", description = "Quản lý kết bạn, danh sách bạn bè và chặn liên lạc.")
public class FriendController {

    private final FriendService service;

    public FriendController(FriendService service) {
        this.service = service;
    }

    @GetMapping("/friends/my-code")
    @Operation(summary = "Lấy mã kết bạn 6 số của tôi")
    @SecurityRequirement(name = "GuestSession")
    public FriendDtos.MyFriendCodeView getMyCode(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getMyCode(bearer(authorization));
    }

    @GetMapping("/friends/lookup")
    @Operation(summary = "Tra cứu người dùng theo mã 6 số")
    @SecurityRequirement(name = "GuestSession")
    public FriendDtos.UserLookupView lookupByUserCode(
            @RequestParam("userCode") String userCode,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.lookupByUserCode(bearer(authorization), userCode);
    }

    @PostMapping("/friends/requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Gửi yêu cầu kết bạn (theo targetAccountId hoặc userCode 6 số)")
    @SecurityRequirement(name = "GuestSession")
    public FriendDtos.FriendRequestView sendRequest(
            @Valid @RequestBody FriendDtos.FriendRequestCreate req,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.sendRequest(bearer(authorization), req);
    }

    @PostMapping("/friends/requests/by-code")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Gửi yêu cầu kết bạn bằng mã 6 số")
    @SecurityRequirement(name = "GuestSession")
    public FriendDtos.FriendRequestView sendRequestByCode(
            @Valid @RequestBody FriendDtos.FriendRequestByCodeCreate req,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.sendRequestByCode(bearer(authorization), req.userCode());
    }

    @PutMapping("/friends/requests/{requestId}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Đồng ý kết bạn")
    @SecurityRequirement(name = "GuestSession")
    public void acceptRequest(
            @PathVariable String requestId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.acceptRequest(bearer(authorization), requestId);
    }

    @PutMapping("/friends/requests/{requestId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Từ chối kết bạn")
    @SecurityRequirement(name = "GuestSession")
    public void rejectRequest(
            @PathVariable String requestId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.rejectRequest(bearer(authorization), requestId);
    }

    @DeleteMapping("/friends/requests/{requestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Hủy lời mời kết bạn đã gửi")
    @SecurityRequirement(name = "GuestSession")
    public void cancelRequest(
            @PathVariable String requestId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.cancelRequest(bearer(authorization), requestId);
    }

    @GetMapping("/friends")
    @Operation(summary = "Danh sách bạn bè")
    @SecurityRequirement(name = "GuestSession")
    public List<FriendDtos.FriendView> getFriends(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getFriends(bearer(authorization));
    }

    @DeleteMapping("/friends/{accountId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Hủy kết bạn", description = "Xóa quan hệ bạn bè hiện tại với tài khoản chỉ định.")
    @SecurityRequirement(name = "GuestSession")
    public void unfriend(
            @PathVariable String accountId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.unfriend(bearer(authorization), accountId);
    }

    @GetMapping("/friends/requests")
    @Operation(summary = "Danh sách yêu cầu kết bạn (đến và đi)")
    @SecurityRequirement(name = "GuestSession")
    public Map<String, List<FriendDtos.FriendRequestView>> getRequests(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getRequests(bearer(authorization));
    }

    @PostMapping("/users/{userId}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Chặn người dùng")
    @SecurityRequirement(name = "GuestSession")
    public void blockUser(
            @PathVariable String userId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.blockUser(bearer(authorization), userId);
    }

    @DeleteMapping("/users/{userId}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Bỏ chặn người dùng")
    @SecurityRequirement(name = "GuestSession")
    public void unblockUser(
            @PathVariable String userId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.unblockUser(bearer(authorization), userId);
    }

    @GetMapping("/users/blocked")
    @Operation(summary = "Danh sách người dùng đã chặn")
    @SecurityRequirement(name = "GuestSession")
    public List<FriendDtos.BlockView> getBlockedUsers(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getBlockedUsers(bearer(authorization));
    }

    private static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7) : null;
    }
}
