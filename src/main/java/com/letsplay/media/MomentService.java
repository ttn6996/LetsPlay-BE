package com.letsplay.media;

import com.letsplay.auth.Account;
import com.letsplay.auth.AccountRepository;
import com.letsplay.room.Membership;
import com.letsplay.room.MembershipRepository;
import com.letsplay.room.Room;
import com.letsplay.room.RoomRepository;
import com.letsplay.social.Friendship;
import com.letsplay.social.FriendshipRepository;
import com.letsplay.social.UserBlockRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MomentService {

    private static final Set<String> VALID_AUDIENCE_MODES = Set.of(
            "ONLY_ME",
            "SELECTED_FRIENDS",
            "ALL_FRIENDS",
            "ALL_FRIENDS_SNAPSHOT",
            "PUBLIC"
    );

    private final MomentRepository momentRepo;
    private final MediaAssetRepository mediaAssetRepo;
    private final MomentPlacementRepository placementRepo;
    private final PersonalGrantRepository grantRepo;
    private final RoomAlbumRepository albumRepo;
    private final RoomRepository roomRepo;
    private final MembershipRepository membershipRepo;
    private final FriendshipRepository friendshipRepo;
    private final UserBlockRepository blockRepo;
    private final AccountRepository accountRepo;
    private final PlacementReactionRepository reactionRepo;
    private final PlacementCommentRepository commentRepo;
    private final PhotoAuthService photoAuth;

    public MomentService(
            MomentRepository momentRepo,
            MediaAssetRepository mediaAssetRepo,
            MomentPlacementRepository placementRepo,
            PersonalGrantRepository grantRepo,
            RoomAlbumRepository albumRepo,
            RoomRepository roomRepo,
            MembershipRepository membershipRepo,
            FriendshipRepository friendshipRepo,
            UserBlockRepository blockRepo,
            AccountRepository accountRepo,
            PlacementReactionRepository reactionRepo,
            PlacementCommentRepository commentRepo,
            PhotoAuthService photoAuth
    ) {
        this.momentRepo = momentRepo;
        this.mediaAssetRepo = mediaAssetRepo;
        this.placementRepo = placementRepo;
        this.grantRepo = grantRepo;
        this.albumRepo = albumRepo;
        this.roomRepo = roomRepo;
        this.membershipRepo = membershipRepo;
        this.friendshipRepo = friendshipRepo;
        this.blockRepo = blockRepo;
        this.accountRepo = accountRepo;
        this.reactionRepo = reactionRepo;
        this.commentRepo = commentRepo;
        this.photoAuth = photoAuth;
    }

    @Transactional
    public MomentDtos.MomentReceipt publishMoment(MomentDtos.CreateMomentRequest request, String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);

        if (request.mediaAssetId() == null || request.mediaAssetId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mediaAssetId.");
        }

        // Idempotency replay check
        if (request.clientMutationId() != null && !request.clientMutationId().isBlank()) {
            Optional<Moment> existing = momentRepo.findByOwnerAccountIdAndClientMutationId(user.accountId(), request.clientMutationId());
            if (existing.isPresent()) {
                Moment m = existing.get();
                List<MomentPlacement> places = placementRepo.findAllByMomentId(m.getId());
                return toReceipt(m, places);
            }
        }

        MediaAsset asset = mediaAssetRepo.findById(request.mediaAssetId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy media asset."));

        if (!asset.getOwnerAccountId().equals(user.accountId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải chủ sở hữu của file ảnh này.");
        }

        if (momentRepo.findByMediaAssetId(asset.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ảnh này đã được đăng thành khoảnh khắc trước đó.");
        }

        List<String> targetRoomIds = collectRoomIds(request.destinations());
        boolean hasPersonalDest = request.destinations() != null && request.destinations().personal() != null;
        if (!hasPersonalDest && targetRoomIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cần chọn ít nhất một nơi chia sẻ (cá nhân/công khai hoặc nhóm kèo).");
        }

        List<RoomAlbum> resolvedAlbums = resolveWritableRoomAlbums(targetRoomIds);

        String caption = request.caption() != null ? request.caption().trim() : "";
        Moment moment = momentRepo.save(new Moment(user.accountId(), asset.getId(), caption, request.clientMutationId()));

        List<MomentPlacement> createdPlacements = new ArrayList<>();
        for (RoomAlbum album : resolvedAlbums) {
            createdPlacements.add(placementRepo.save(MomentPlacement.forRoom(moment.getId(), album.getRoomId(), album.getId())));
        }

        if (hasPersonalDest) {
            MomentDtos.PersonalDestination personal = request.destinations().personal();
            String audienceMode = normalizeAudienceMode(personal.audienceMode(), personal.recipientAccountIds());
            MomentPlacement personalPlacement = placementRepo.save(MomentPlacement.forPersonal(moment.getId(), audienceMode));
            createdPlacements.add(personalPlacement);
            applyPersonalGrants(personalPlacement.getId(), user.accountId(), audienceMode, personal.recipientAccountIds());
        }

        return toReceipt(moment, createdPlacements);
    }

    @Transactional
    public MomentDtos.MomentReceipt addPlacements(String momentId, MomentDtos.AddPlacementRequest request, String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);
        Moment moment = momentRepo.findByIdAndOwnerAccountId(momentId, user.accountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khoảnh khắc của bạn."));

        if ("DELETED".equalsIgnoreCase(moment.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Khoảnh khắc đã bị xóa.");
        }

        List<MomentPlacement> existing = placementRepo.findAllByMomentIdAndStatus(momentId, "ACTIVE");
        Set<String> existingRoomIds = existing.stream()
                .filter(p -> "ROOM".equalsIgnoreCase(p.getKind()) && p.getRoomId() != null)
                .map(MomentPlacement::getRoomId)
                .collect(Collectors.toSet());
        boolean hasPersonal = existing.stream().anyMatch(p -> "PERSONAL".equalsIgnoreCase(p.getKind()));

        List<String> newRoomIds = collectRoomIds(request.destinations()).stream()
                .filter(id -> !existingRoomIds.contains(id))
                .toList();

        for (RoomAlbum album : resolveWritableRoomAlbums(newRoomIds)) {
            placementRepo.save(MomentPlacement.forRoom(moment.getId(), album.getRoomId(), album.getId()));
        }

        if (request.destinations() != null && request.destinations().personal() != null && !hasPersonal) {
            MomentDtos.PersonalDestination personal = request.destinations().personal();
            String audienceMode = normalizeAudienceMode(personal.audienceMode(), personal.recipientAccountIds());
            MomentPlacement personalPlacement = placementRepo.save(MomentPlacement.forPersonal(moment.getId(), audienceMode));
            applyPersonalGrants(personalPlacement.getId(), user.accountId(), audienceMode, personal.recipientAccountIds());
        }

        moment.bumpRevision();
        momentRepo.save(moment);
        return toReceipt(moment, placementRepo.findAllByMomentId(momentId));
    }

    @Transactional
    public MomentDtos.MomentReceipt updateAudience(String momentId, MomentDtos.UpdateAudienceRequest request, String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);
        Moment moment = momentRepo.findByIdAndOwnerAccountId(momentId, user.accountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khoảnh khắc của bạn."));

        if ("DELETED".equalsIgnoreCase(moment.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Khoảnh khắc đã bị xóa.");
        }

        if (request.audienceMode() != null || request.recipientAccountIds() != null) {
            String audienceMode = normalizeAudienceMode(request.audienceMode(), request.recipientAccountIds());
            MomentPlacement personalPlacement = placementRepo.findByMomentIdAndKindAndStatus(momentId, "PERSONAL", "ACTIVE")
                    .orElseGet(() -> MomentPlacement.forPersonal(momentId, audienceMode));
            personalPlacement.setAudienceMode(audienceMode);
            personalPlacement = placementRepo.save(personalPlacement);

            grantRepo.deleteAllByPlacementId(personalPlacement.getId());
            applyPersonalGrants(personalPlacement.getId(), user.accountId(), audienceMode, request.recipientAccountIds());
        }

        if (request.addRoomIds() != null && !request.addRoomIds().isEmpty()) {
            Set<String> existingRooms = placementRepo.findAllByMomentIdAndStatus(momentId, "ACTIVE").stream()
                    .filter(p -> "ROOM".equalsIgnoreCase(p.getKind()) && p.getRoomId() != null)
                    .map(MomentPlacement::getRoomId)
                    .collect(Collectors.toSet());
            List<String> toAdd = request.addRoomIds().stream()
                    .filter(id -> id != null && !id.isBlank() && !existingRooms.contains(id.trim()))
                    .map(String::trim)
                    .distinct()
                    .toList();
            for (RoomAlbum album : resolveWritableRoomAlbums(toAdd)) {
                placementRepo.save(MomentPlacement.forRoom(momentId, album.getRoomId(), album.getId()));
            }
        }

        moment.bumpRevision();
        momentRepo.save(moment);
        return toReceipt(moment, placementRepo.findAllByMomentId(momentId));
    }

    @Transactional(readOnly = true)
    public MomentDtos.ShareTargetsResponse getShareTargets(String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);

        List<String> friendIds = acceptedFriendIds(user.accountId());
        Map<String, Account> friendMap = accountRepo.findAllById(friendIds).stream()
                .collect(Collectors.toMap(Account::getId, a -> a));
        List<MomentDtos.FriendTarget> friends = friendIds.stream()
                .map(friendMap::get)
                .filter(Objects::nonNull)
                .map(a -> new MomentDtos.FriendTarget(a.getId(), a.getUserCode(), a.getDisplayName()))
                .toList();

        List<String> myRoomIds = membershipRepo.findAllByAccountIdOrderByCreatedAtDesc(user.accountId()).stream()
                .map(Membership::getRoomId)
                .distinct()
                .toList();
        Map<String, Room> roomMap = roomRepo.findAllById(myRoomIds).stream()
                .collect(Collectors.toMap(Room::getId, r -> r));

        Instant now = Instant.now();
        List<MomentDtos.RoomTarget> rooms = new ArrayList<>();
        for (String roomId : myRoomIds) {
            Room room = roomMap.get(roomId);
            if (room == null) continue;
            RoomAlbum album = albumRepo.findByRoomId(roomId).orElse(null);
            if (album == null || album.isWritable(now)) {
                rooms.add(new MomentDtos.RoomTarget(
                        room.getId(),
                        room.getName(),
                        album != null ? album.getId() : null,
                        room.getStatus()
                ));
            }
        }

        return new MomentDtos.ShareTargetsResponse(friends, rooms);
    }

    @Transactional(readOnly = true)
    public List<MomentDtos.MomentDetail> getMyMoments(String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);
        List<Moment> moments = momentRepo.findAllByOwnerAccountIdAndStatusOrderByCreatedAtDesc(user.accountId(), "PUBLISHED");
        if (moments.isEmpty()) return List.of();

        List<String> mediaAssetIds = moments.stream().map(Moment::getMediaAssetId).distinct().toList();
        Map<String, MediaAsset> assetMap = mediaAssetRepo.findAllById(mediaAssetIds).stream()
                .collect(Collectors.toMap(MediaAsset::getId, a -> a));

        return moments.stream().map(m -> {
            MediaAsset asset = assetMap.get(m.getMediaAssetId());
            String url = asset != null ? asset.getUrl() : "";
            String thumb = asset != null ? asset.getThumbnailUrl() : "";
            List<MomentPlacement> placements = placementRepo.findAllByMomentId(m.getId());
            List<MomentDtos.PlacementRef> refs = placements.stream()
                    .map(p -> new MomentDtos.PlacementRef(p.getId(), p.getKind(), p.getRoomId(), p.getAlbumId(), p.getAudienceMode(), p.getStatus()))
                    .toList();

            return new MomentDtos.MomentDetail(
                    m.getId(),
                    m.getMediaAssetId(),
                    url,
                    thumb,
                    m.getCaption(),
                    m.getStatus(),
                    m.getRevision(),
                    m.getPublishedAt(),
                    refs
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public MomentDtos.MomentDetail getMoment(String id, String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);
        Moment m = momentRepo.findByIdAndOwnerAccountId(id, user.accountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khoảnh khắc."));

        MediaAsset asset = mediaAssetRepo.findById(m.getMediaAssetId()).orElse(null);
        String url = asset != null ? asset.getUrl() : "";
        String thumb = asset != null ? asset.getThumbnailUrl() : "";
        List<MomentPlacement> placements = placementRepo.findAllByMomentId(m.getId());
        List<MomentDtos.PlacementRef> refs = placements.stream()
                .map(p -> new MomentDtos.PlacementRef(p.getId(), p.getKind(), p.getRoomId(), p.getAlbumId(), p.getAudienceMode(), p.getStatus()))
                .toList();

        return new MomentDtos.MomentDetail(
                m.getId(),
                m.getMediaAssetId(),
                url,
                thumb,
                m.getCaption(),
                m.getStatus(),
                m.getRevision(),
                m.getPublishedAt(),
                refs
        );
    }

    @Transactional
    public void deleteMoment(String momentId, String token) {
        UserIdentity user = photoAuth.resolveIdentity(token);
        Moment moment = momentRepo.findByIdAndOwnerAccountId(momentId, user.accountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khoảnh khắc của bạn."));

        moment.markDeleted();
        momentRepo.save(moment);

        List<MomentPlacement> placements = placementRepo.findAllByMomentId(momentId);
        for (MomentPlacement p : placements) {
            p.remove(user.accountId(), "Xóa khoảnh khắc");
            placementRepo.save(p);
        }
    }

    @Transactional(readOnly = true)
    public List<MomentDtos.PhotoPlacementView> getPhotoFeed(
            String token,
            String scope,
            String friendId,
            String roomId,
            String month
    ) {
        UserIdentity user = photoAuth.resolveIdentity(token);
        String normalizedScope = (scope == null || scope.isBlank()) ? "ALL" : scope.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ALL", "FRIENDS", "ROOMS", "PUBLIC", "MINE").contains(normalizedScope)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số scope phải thuộc: ALL, FRIENDS, ROOMS, PUBLIC, MINE.");
        }

        YearMonth filterMonth = parseMonthOrNull(month);
        Map<String, MomentPlacement> uniquePlacements = new LinkedHashMap<>();

        if ("ALL".equals(normalizedScope) || "MINE".equals(normalizedScope) || "FRIENDS".equals(normalizedScope)) {
            List<Moment> myMoments = momentRepo.findAllByOwnerAccountIdAndStatusOrderByCreatedAtDesc(user.accountId(), "PUBLISHED");
            for (Moment m : myMoments) {
                placementRepo.findByMomentIdAndKindAndStatus(m.getId(), "PERSONAL", "ACTIVE")
                        .ifPresent(p -> uniquePlacements.put(p.getId(), p));
            }
        }

        if ("ALL".equals(normalizedScope) || "FRIENDS".equals(normalizedScope)) {
            List<PersonalGrant> grants = grantRepo.findAllByGranteeAccountIdOrderByCreatedAtDesc(user.accountId());
            List<String> grantedPlacementIds = grants.stream().map(PersonalGrant::getPlacementId).distinct().toList();
            for (MomentPlacement p : placementRepo.findAllById(grantedPlacementIds)) {
                if ("ACTIVE".equalsIgnoreCase(p.getStatus())) {
                    uniquePlacements.putIfAbsent(p.getId(), p);
                }
            }
        }

        if ("ALL".equals(normalizedScope) || "ROOMS".equals(normalizedScope)) {
            List<String> memberRoomIds = membershipRepo.findAllByAccountIdOrderByCreatedAtDesc(user.accountId()).stream()
                    .map(Membership::getRoomId)
                    .distinct()
                    .toList();
            if (!memberRoomIds.isEmpty()) {
                List<String> targetRooms = (roomId != null && !roomId.isBlank())
                        ? memberRoomIds.stream().filter(id -> id.equals(roomId.trim())).toList()
                        : memberRoomIds;
                if (!targetRooms.isEmpty()) {
                    for (MomentPlacement p : placementRepo.findAllByRoomIdInAndKindAndStatusOrderByCreatedAtDesc(targetRooms, "ROOM", "ACTIVE")) {
                        uniquePlacements.putIfAbsent(p.getId(), p);
                    }
                }
            }
        }

        if ("ALL".equals(normalizedScope) || "PUBLIC".equals(normalizedScope)) {
            for (MomentPlacement p : placementRepo.findAllByKindAndAudienceModeAndStatusOrderByCreatedAtDesc("PERSONAL", "PUBLIC", "ACTIVE")) {
                uniquePlacements.putIfAbsent(p.getId(), p);
            }
        }

        List<MomentPlacement> placements = new ArrayList<>(uniquePlacements.values());
        placements.sort(Comparator.comparing(MomentPlacement::getCreatedAt).reversed());

        return hydratePlacements(placements, user.accountId(), friendId, roomId, filterMonth);
    }

    @Transactional(readOnly = true)
    public List<MomentDtos.PhotoPlacementView> getPublicPhotos(String month) {
        YearMonth filterMonth = parseMonthOrNull(month);
        List<MomentPlacement> placements = placementRepo.findAllByKindAndAudienceModeAndStatusOrderByCreatedAtDesc(
                "PERSONAL", "PUBLIC", "ACTIVE"
        );
        return hydratePlacements(placements, null, null, null, filterMonth);
    }

    private List<MomentDtos.PhotoPlacementView> hydratePlacements(
            List<MomentPlacement> placements,
            String viewerAccountId,
            String filterAuthorId,
            String filterRoomId,
            YearMonth filterMonth
    ) {
        if (placements.isEmpty()) return List.of();

        List<String> momentIds = placements.stream().map(MomentPlacement::getMomentId).distinct().toList();
        Map<String, Moment> momentMap = momentRepo.findAllById(momentIds).stream()
                .collect(Collectors.toMap(Moment::getId, m -> m));

        List<String> mediaAssetIds = momentMap.values().stream().map(Moment::getMediaAssetId).distinct().toList();
        Map<String, MediaAsset> assetMap = mediaAssetRepo.findAllById(mediaAssetIds).stream()
                .collect(Collectors.toMap(MediaAsset::getId, a -> a));

        List<String> ownerIds = momentMap.values().stream().map(Moment::getOwnerAccountId).distinct().toList();
        Map<String, Account> accountMap = accountRepo.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(Account::getId, a -> a));

        String cleanAuthor = (filterAuthorId == null || filterAuthorId.isBlank()) ? null : filterAuthorId.trim();
        String cleanRoom = (filterRoomId == null || filterRoomId.isBlank()) ? null : filterRoomId.trim();

        return placements.stream().map(p -> {
            Moment m = momentMap.get(p.getMomentId());
            if (m == null || "DELETED".equalsIgnoreCase(m.getStatus())) return null;
            if (cleanAuthor != null && !cleanAuthor.equals(m.getOwnerAccountId())) return null;
            if (cleanRoom != null && !cleanRoom.equals(p.getRoomId())) return null;
            if (filterMonth != null) {
                YearMonth createdMonth = YearMonth.from(p.getCreatedAt().atOffset(ZoneOffset.UTC));
                if (!filterMonth.equals(createdMonth)) return null;
            }
            if (viewerAccountId != null && !viewerAccountId.equals(m.getOwnerAccountId())
                    && blockRepo.isBlockedEitherWay(viewerAccountId, m.getOwnerAccountId())) {
                return null;
            }

            MediaAsset asset = assetMap.get(m.getMediaAssetId());
            if (asset == null) return null;
            Account author = accountMap.get(m.getOwnerAccountId());
            String authorName = author != null ? author.getDisplayName() : "Thành viên";

            long reactionCount = reactionRepo.countByPlacementId(p.getId());
            String myReaction = viewerAccountId == null ? null : reactionRepo
                    .findByPlacementIdAndAccountId(p.getId(), viewerAccountId)
                    .map(PlacementReaction::getReactionType)
                    .orElse(null);
            long commentCount = commentRepo.countByPlacementIdAndState(p.getId(), "ACTIVE");

            return new MomentDtos.PhotoPlacementView(
                    p.getId(),
                    m.getId(),
                    p.getKind(),
                    p.getRoomId(),
                    p.getAlbumId(),
                    p.getAudienceMode(),
                    asset.getUrl(),
                    asset.getThumbnailUrl(),
                    m.getCaption(),
                    p.getCreatedAt(),
                    new MomentDtos.AuthorRef(m.getOwnerAccountId(), authorName),
                    reactionCount,
                    myReaction,
                    commentCount
            );
        }).filter(Objects::nonNull).toList();
    }

    private List<String> collectRoomIds(MomentDtos.Destinations destinations) {
        if (destinations == null) return List.of();
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        if (destinations.room() != null && destinations.room().roomId() != null && !destinations.room().roomId().isBlank()) {
            ids.add(destinations.room().roomId().trim());
        }
        if (destinations.roomIds() != null) {
            for (String id : destinations.roomIds()) {
                if (id != null && !id.isBlank()) {
                    ids.add(id.trim());
                }
            }
        }
        return new ArrayList<>(ids);
    }

    private List<RoomAlbum> resolveWritableRoomAlbums(List<String> roomIds) {
        Instant now = Instant.now();
        List<RoomAlbum> albums = new ArrayList<>();
        for (String roomId : roomIds) {
            roomRepo.findById(roomId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phòng " + roomId));
            RoomAlbum album = albumRepo.findByRoomId(roomId).orElseGet(() -> albumRepo.save(new RoomAlbum(roomId)));
            if (!album.isWritable(now)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Album của phòng " + roomId + " đã đóng, không thể đăng thêm ảnh.");
            }
            albums.add(album);
        }
        return albums;
    }

    private String normalizeAudienceMode(String rawMode, List<String> recipients) {
        if (rawMode == null || rawMode.isBlank()) {
            return (recipients != null && !recipients.isEmpty()) ? "SELECTED_FRIENDS" : "ONLY_ME";
        }
        String normalized = rawMode.trim().toUpperCase(Locale.ROOT);
        if (!VALID_AUDIENCE_MODES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "audienceMode không hợp lệ. Hỗ trợ: ONLY_ME, SELECTED_FRIENDS, ALL_FRIENDS, ALL_FRIENDS_SNAPSHOT, PUBLIC.");
        }
        return normalized;
    }

    private void applyPersonalGrants(
            String placementId,
            String ownerAccountId,
            String audienceMode,
            List<String> requestedRecipients
    ) {
        if ("ONLY_ME".equals(audienceMode) || "PUBLIC".equals(audienceMode)) {
            return;
        }
        Set<String> targetAccountIds = new LinkedHashSet<>();
        if ("ALL_FRIENDS".equals(audienceMode) || "ALL_FRIENDS_SNAPSHOT".equals(audienceMode)) {
            targetAccountIds.addAll(acceptedFriendIds(ownerAccountId));
        } else if (requestedRecipients != null) {
            for (String id : requestedRecipients) {
                if (id != null && !id.isBlank()) {
                    targetAccountIds.add(id.trim());
                }
            }
        }

        for (String granteeId : targetAccountIds) {
            if (!granteeId.equals(ownerAccountId) && !blockRepo.isBlockedEitherWay(ownerAccountId, granteeId)) {
                grantRepo.save(new PersonalGrant(placementId, granteeId));
            }
        }
    }

    private List<String> acceptedFriendIds(String accountId) {
        return friendshipRepo.findAllAcceptedFriends(accountId).stream()
                .map(f -> f.getRequesterAccountId().equals(accountId) ? f.getAddresseeAccountId() : f.getRequesterAccountId())
                .filter(friendId -> !blockRepo.isBlockedEitherWay(accountId, friendId))
                .distinct()
                .toList();
    }

    private static YearMonth parseMonthOrNull(String rawMonth) {
        if (rawMonth == null || rawMonth.isBlank()) return null;
        try {
            return YearMonth.parse(rawMonth.trim());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số month phải đúng định dạng YYYY-MM (ví dụ: 2026-12).");
        }
    }

    private MomentDtos.MomentReceipt toReceipt(Moment m, List<MomentPlacement> placements) {
        List<MomentDtos.PlacementRef> refs = placements.stream()
                .map(p -> new MomentDtos.PlacementRef(p.getId(), p.getKind(), p.getRoomId(), p.getAlbumId(), p.getAudienceMode(), p.getStatus()))
                .toList();
        return new MomentDtos.MomentReceipt(m.getId(), m.getRevision(), m.getPublishedAt(), refs);
    }
}
