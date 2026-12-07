package com.letsplay.media;

import com.letsplay.auth.Account;
import com.letsplay.auth.AccountRepository;
import com.letsplay.room.*;
import com.letsplay.social.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MomentSharingAndPrototypeGapsTest {

    @Mock private MomentRepository momentRepo;
    @Mock private MediaAssetRepository mediaAssetRepo;
    @Mock private MomentPlacementRepository placementRepo;
    @Mock private PersonalGrantRepository grantRepo;
    @Mock private RoomAlbumRepository albumRepo;
    @Mock private RoomRepository roomRepo;
    @Mock private MembershipRepository membershipRepo;
    @Mock private FriendshipRepository friendshipRepo;
    @Mock private UserBlockRepository blockRepo;
    @Mock private AccountRepository accountRepo;
    @Mock private PlacementReactionRepository reactionRepo;
    @Mock private PlacementCommentRepository commentRepo;
    @Mock private PhotoAuthService photoAuth;

    private MomentService momentService;
    private FriendService friendService;

    @BeforeEach
    void setUp() {
        momentService = new MomentService(
                momentRepo, mediaAssetRepo, placementRepo, grantRepo, albumRepo,
                roomRepo, membershipRepo, friendshipRepo, blockRepo, accountRepo,
                reactionRepo, commentRepo, photoAuth
        );
        friendService = new FriendService(friendshipRepo, blockRepo, accountRepo, photoAuth);
    }

    @Test
    void publishMomentSupportsAllFriendsAndMultipleRooms() {
        when(photoAuth.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-a", "Alice", "USER"));
        MediaAsset asset = new MediaAsset("acc-a", "CLOUDINARY", "f1", "https://cld/1.jpg", "https://cld/t1.jpg", "image/jpeg", 100L, 100, 100, "sha");
        when(mediaAssetRepo.findById(asset.getId())).thenReturn(Optional.of(asset));
        when(momentRepo.findByMediaAssetId(asset.getId())).thenReturn(Optional.empty());
        when(momentRepo.save(any(Moment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(placementRepo.save(any(MomentPlacement.class))).thenAnswer(inv -> inv.getArgument(0));

        Room r1 = new Room("room-1", "Kèo 1", "CODE11", "req-1", null, null, null);
        Room r2 = new Room("room-2", "Kèo 2", "CODE22", "req-2", null, null, null);
        when(roomRepo.findById("room-1")).thenReturn(Optional.of(r1));
        when(roomRepo.findById("room-2")).thenReturn(Optional.of(r2));
        when(albumRepo.findByRoomId("room-1")).thenReturn(Optional.of(new RoomAlbum("room-1")));
        when(albumRepo.findByRoomId("room-2")).thenReturn(Optional.of(new RoomAlbum("room-2")));

        Friendship f = new Friendship("fr-1", "acc-a", "acc-b");
        f.accept();
        when(friendshipRepo.findAllAcceptedFriends("acc-a")).thenReturn(List.of(f));
        when(blockRepo.isBlockedEitherWay("acc-a", "acc-b")).thenReturn(false);

        MomentDtos.CreateMomentRequest req = new MomentDtos.CreateMomentRequest(
                null,
                asset.getId(),
                "Đi chơi cuối tuần",
                new MomentDtos.Destinations(
                        new MomentDtos.PersonalDestination("ALL_FRIENDS", null),
                        null,
                        List.of("room-1", "room-2")
                )
        );

        MomentDtos.MomentReceipt receipt = momentService.publishMoment(req, "tok-a");
        assertThat(receipt.placements()).hasSize(3);
        assertThat(receipt.placements().stream().filter(p -> "ROOM".equals(p.kind())).count()).isEqualTo(2);
        assertThat(receipt.placements().stream().filter(p -> "PERSONAL".equals(p.kind()) && "ALL_FRIENDS".equals(p.audienceMode())).count()).isEqualTo(1);
        verify(grantRepo, times(1)).save(any(PersonalGrant.class));
    }

    @Test
    void publishMomentSupportsPublicAudienceWithoutGrants() {
        when(photoAuth.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-a", "Alice", "USER"));
        MediaAsset asset = new MediaAsset("acc-a", "CLOUDINARY", "f2", "https://cld/2.jpg", "https://cld/t2.jpg", "image/jpeg", 100L, 100, 100, "sha");
        when(mediaAssetRepo.findById(asset.getId())).thenReturn(Optional.of(asset));
        when(momentRepo.findByMediaAssetId(asset.getId())).thenReturn(Optional.empty());
        when(momentRepo.save(any(Moment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(placementRepo.save(any(MomentPlacement.class))).thenAnswer(inv -> inv.getArgument(0));

        MomentDtos.CreateMomentRequest req = new MomentDtos.CreateMomentRequest(
                null,
                asset.getId(),
                "Công khai cho mọi người",
                new MomentDtos.Destinations(
                        new MomentDtos.PersonalDestination("PUBLIC", null),
                        null,
                        null
                )
        );

        MomentDtos.MomentReceipt receipt = momentService.publishMoment(req, "tok-a");
        assertThat(receipt.placements()).hasSize(1);
        assertThat(receipt.placements().get(0).audienceMode()).isEqualTo("PUBLIC");
        verify(grantRepo, never()).save(any());
    }

    @Test
    void unfriendDeletesAcceptedFriendship() {
        Friendship accepted = new Friendship("fr-1", "acc-a", "acc-b");
        accepted.accept();
        when(photoAuth.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-a", "Alice", "USER"));
        when(friendshipRepo.findBetween("acc-a", "acc-b")).thenReturn(Optional.of(accepted));

        friendService.unfriend("tok-a", "acc-b");
        verify(friendshipRepo).delete(accepted);
    }

    @Test
    void roomInvitationLifecycleAndMembership() {
        RoomInvitation inv = new RoomInvitation("room-1", "acc-a", "acc-b");
        assertThat(inv.getStatus()).isEqualTo("PENDING");
        inv.accept();
        assertThat(inv.getStatus()).isEqualTo("ACCEPTED");
        assertThat(inv.getRespondedAt()).isNotNull();

        Membership m = new Membership("m-1", "room-1", "acc-b", "Bob", "MEMBER", true);
        m.promoteToHost();
        assertThat(m.getRole()).isEqualTo("HOST");
        m.demoteToMember();
        assertThat(m.getRole()).isEqualTo("MEMBER");
    }
}
