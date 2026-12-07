package com.letsplay.room;

import com.letsplay.storage.CloudinaryStorageProvider;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RoomInviteQrAndCloudinaryFolderTest {

    @Test
    void cloudinaryFolderFollowsConfiguredBaseAndRule() {
        CloudinaryStorageProvider provider = new CloudinaryStorageProvider(
                "demo", "key", "secret", "letsplay/moments/"
        );

        String currentMonth = YearMonth.now(ZoneOffset.UTC).toString();
        assertThat(provider.resolveFolder(null)).isEqualTo("letsplay/moments/" + currentMonth);
        assertThat(provider.resolveFolder("rooms/room-123/2026-12"))
                .isEqualTo("letsplay/moments/rooms/room-123/2026-12");
        assertThat(provider.resolveFolder("../avatars/../../2026-12"))
                .isEqualTo("letsplay/moments/avatars/2026-12");
    }

    @Test
    void qrCodeServiceGeneratesValidPngBytes() {
        QrCodeService qrCodeService = new QrCodeService();
        byte[] png = qrCodeService.generatePng("https://letsplay.app/join/K7M9P2", 320);

        assertThat(png).isNotEmpty();
        // PNG magic header: 0x89 'P' 'N' 'G'
        assertThat(png[0]).isEqualTo((byte) 0x89);
        assertThat(png[1]).isEqualTo((byte) 'P');
        assertThat(png[2]).isEqualTo((byte) 'N');
        assertThat(png[3]).isEqualTo((byte) 'G');
    }
}
