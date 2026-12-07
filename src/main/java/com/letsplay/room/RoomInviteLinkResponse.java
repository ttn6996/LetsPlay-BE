package com.letsplay.room;

public record RoomInviteLinkResponse(
        String roomId,
        String roomName,
        String inviteCode,
        String status,
        boolean joinable,
        String publicUrl,
        String deepLink,
        String qrPayload,
        String qrImageUrl
) {}
