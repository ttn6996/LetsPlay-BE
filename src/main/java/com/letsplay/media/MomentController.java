package com.letsplay.media;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "09. Khoảnh khắc · Moments", description = "Đăng ảnh vào nhóm kèo, chia sẻ cho tất cả bạn bè, từng người hoặc công khai cho mọi người; lọc bảng tin ảnh.")
public class MomentController {

    private final MomentService momentService;

    public MomentController(MomentService momentService) {
        this.momentService = momentService;
    }

    @PostMapping("/moments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Đăng khoảnh khắc mới",
            description = "Xuất bản ảnh lên một hoặc nhiều nhóm kèo (roomIds), chọn chia sẻ công khai (PUBLIC), tất cả bạn bè (ALL_FRIENDS), từng bạn (SELECTED_FRIENDS) hoặc chỉ mình tôi (ONLY_ME)."
    )
    @SecurityRequirement(name = "GuestSession")
    public MomentDtos.MomentReceipt createMoment(
            @RequestBody MomentDtos.CreateMomentRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.publishMoment(request, bearer(authorization));
    }

    @PostMapping("/moments/{id}/placements")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Thêm nơi chia sẻ cho khoảnh khắc",
            description = "Gắn thêm ảnh đã đăng vào các nhóm kèo mới hoặc mở chia sẻ cá nhân/công khai."
    )
    @SecurityRequirement(name = "GuestSession")
    public MomentDtos.MomentReceipt addPlacements(
            @PathVariable String id,
            @RequestBody MomentDtos.AddPlacementRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.addPlacements(id, request, bearer(authorization));
    }

    @PatchMapping("/moments/{id}/audience")
    @Operation(
            summary = "Cập nhật đối tượng xem & nhóm kèo cho khoảnh khắc",
            description = "Chuyển đổi quyền xem (ONLY_ME, SELECTED_FRIENDS, ALL_FRIENDS, PUBLIC), thay danh sách bạn được xem hoặc gắn thêm nhóm kèo."
    )
    @SecurityRequirement(name = "GuestSession")
    public MomentDtos.MomentReceipt updateAudience(
            @PathVariable String id,
            @RequestBody MomentDtos.UpdateAudienceRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.updateAudience(id, request, bearer(authorization));
    }

    @GetMapping("/moments/share-targets")
    @Operation(
            summary = "Lấy danh sách bạn bè & nhóm kèo để chọn khi đăng ảnh",
            description = "Trả về danh sách bạn bè hiện tại và các nhóm kèo còn mở album để người dùng tick chọn trước khi đăng."
    )
    @SecurityRequirement(name = "GuestSession")
    public MomentDtos.ShareTargetsResponse getShareTargets(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.getShareTargets(bearer(authorization));
    }

    @GetMapping("/me/moments")
    @Operation(summary = "Thư viện ảnh của tôi", description = "Danh sách tất cả khoảnh khắc do tôi chụp và nơi đang chia sẻ.")
    @SecurityRequirement(name = "GuestSession")
    public List<MomentDtos.MomentDetail> getMyMoments(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.getMyMoments(bearer(authorization));
    }

    @GetMapping("/moments/{id}")
    @Operation(summary = "Chi tiết một khoảnh khắc")
    @SecurityRequirement(name = "GuestSession")
    public MomentDtos.MomentDetail getMoment(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.getMoment(id, bearer(authorization));
    }

    @DeleteMapping("/moments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Xóa khoảnh khắc", description = "Gỡ khỏi mọi nơi đăng (nhóm kèo, bạn bè và công khai).")
    @SecurityRequirement(name = "GuestSession")
    public void deleteMoment(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        momentService.deleteMoment(id, bearer(authorization));
    }

    @GetMapping("/photo-feed")
    @Operation(
            summary = "Bảng tin ảnh tổng hợp (có lọc)",
            description = "Xem ảnh theo phạm vi scope=ALL|FRIENDS|ROOMS|PUBLIC|MINE, có thể lọc theo friendId, roomId hoặc month (YYYY-MM)."
    )
    @SecurityRequirement(name = "GuestSession")
    public List<MomentDtos.PhotoPlacementView> getPhotoFeed(
            @RequestParam(value = "scope", defaultValue = "ALL") String scope,
            @RequestParam(value = "friendId", required = false) String friendId,
            @RequestParam(value = "roomId", required = false) String roomId,
            @RequestParam(value = "month", required = false) String month,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return momentService.getPhotoFeed(bearer(authorization), scope, friendId, roomId, month);
    }

    @GetMapping("/public/photos")
    @Operation(
            summary = "Bảng tin ảnh công khai cho tất cả mọi người",
            description = "Endpoint công khai (không bắt buộc đăng nhập) trả về toàn bộ khoảnh khắc được chia sẻ ở chế độ PUBLIC."
    )
    public List<MomentDtos.PhotoPlacementView> getPublicPhotos(
            @RequestParam(value = "month", required = false) String month
    ) {
        return momentService.getPublicPhotos(month);
    }

    private static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7) : null;
    }
}
