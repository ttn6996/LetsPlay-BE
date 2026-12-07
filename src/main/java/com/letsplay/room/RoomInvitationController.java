package com.letsplay.room;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "13. Lời mời vào kèo · Trực tiếp", description = "Mời bạn bè trực tiếp vào nhóm kèo, xem lời mời đến và chấp nhận/từ chối tham gia.")
public class RoomInvitationController {

    private final RoomInvitationService service;

    public RoomInvitationController(RoomInvitationService service) {
        this.service = service;
    }

    @PostMapping("/rooms/{roomId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Mời bạn bè trực tiếp vào kèo", description = "Thành viên trong phòng chọn 1 hoặc nhiều tài khoản bạn bè để gửi lời mời trực tiếp vào phòng kèo.")
    @SecurityRequirement(name = "GuestSession")
    public List<RoomInvitationDtos.RoomInvitationView> inviteToRoom(
            @PathVariable String roomId,
            @RequestBody RoomInvitationDtos.CreateInvitationsRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.inviteToRoom(roomId, bearer(authorization), request);
    }

    @GetMapping("/me/room-invitations")
    @Operation(summary = "Danh sách lời mời vào kèo đang chờ", description = "Lấy tất cả lời mời vào kèo đang ở trạng thái PENDING gửi tới bạn.")
    @SecurityRequirement(name = "GuestSession")
    public List<RoomInvitationDtos.RoomInvitationView> getMyInvitations(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.getMyInvitations(bearer(authorization));
    }

    @PutMapping("/room-invitations/{invitationId}/accept")
    @Operation(summary = "Chấp nhận lời mời vào kèo", description = "Đồng ý lời mời và tự động thêm vào danh sách thành viên của phòng.")
    @SecurityRequirement(name = "GuestSession")
    public RoomResponse acceptInvitation(
            @PathVariable String invitationId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return service.acceptInvitation(invitationId, bearer(authorization));
    }

    @PutMapping("/room-invitations/{invitationId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Từ chối lời mời vào kèo")
    @SecurityRequirement(name = "GuestSession")
    public void rejectInvitation(
            @PathVariable String invitationId,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        service.rejectInvitation(invitationId, bearer(authorization));
    }

    private static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7) : null;
    }
}
