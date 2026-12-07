package com.letsplay.room;

import com.letsplay.auth.AuthService;
import com.letsplay.media.RoomAlbumRepository;
import com.letsplay.realtime.RoomRealtimeHub;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.JdbcTemplate;

@Service
public class RoomService {
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private final RoomRepository rooms;
    private final MembershipRepository memberships;
    private final AuthService auth;
    private final RoomProposalRepository proposals;
    private final RoomVoteRepository votes;
    private final RoomRealtimeHub realtime;
    private final RoomPushService push;
    private final RoomAvailabilitySlotRepository availabilitySlots;
    private final RoomAvailabilityVoteRepository availabilityVotes;
    private final RoomCommentRepository comments;
    private final JdbcTemplate jdbc;
    private final RoomAlbumRepository roomAlbums;
    private final QrCodeService qrCodeService;
    private final String publicWebUrl;
    private final String deepLinkScheme;
    private final String apiBaseUrl;
    private final SecureRandom random = new SecureRandom();

    public RoomService(
            RoomRepository rooms,
            MembershipRepository memberships,
            AuthService auth,
            RoomProposalRepository proposals,
            RoomVoteRepository votes,
            RoomRealtimeHub realtime,
            RoomPushService push,
            RoomAvailabilitySlotRepository availabilitySlots,
            RoomAvailabilityVoteRepository availabilityVotes,
            RoomCommentRepository comments,
            JdbcTemplate jdbc,
            RoomAlbumRepository roomAlbums,
            QrCodeService qrCodeService,
            @Value("${app.public-web-url:https://letsplay-eta.vercel.app}") String publicWebUrl,
            @Value("${app.deep-link-scheme:letsplay}") String deepLinkScheme,
            @Value("${app.storage.base-url:http://localhost:8082}") String apiBaseUrl
    ) {
        this.rooms = rooms;
        this.memberships = memberships;
        this.auth = auth;
        this.proposals=proposals; this.votes=votes; this.realtime=realtime; this.push=push;
        this.availabilitySlots=availabilitySlots; this.availabilityVotes=availabilityVotes;
        this.comments=comments;
        this.jdbc=jdbc;
        this.roomAlbums=roomAlbums;
        this.qrCodeService = qrCodeService;
        this.publicWebUrl = trimTrailingSlash(publicWebUrl, "https://letsplay-eta.vercel.app");
        this.deepLinkScheme = (deepLinkScheme == null || deepLinkScheme.isBlank()) ? "letsplay" : deepLinkScheme.trim();
        this.apiBaseUrl = trimTrailingSlash(apiBaseUrl, "http://localhost:8082");
    }

    private static String trimTrailingSlash(String raw, String fallback) {
        String val = (raw == null || raw.isBlank()) ? fallback : raw.trim();
        while (val.endsWith("/")) {
            val = val.substring(0, val.length() - 1);
        }
        return val;
    }

    @Transactional
    public RoomResponse create(RoomRequests.CreateRoom request) {
        String requestId = request.requestId().toString();
        Room room = rooms.findByCreationRequestId(requestId).orElseGet(() -> {
            String code = newInviteCode();
            return rooms.save(new Room(UUID.randomUUID().toString(), request.roomName().trim(), code,
                    requestId, request.eventDate(), request.eventTime(), clean(request.region())));
        });
        return issueMembership(room, request.guestId(), request.displayName(), "HOST");
    }

    @Transactional
    public RoomResponse createForAccount(RoomRequests.CreateRoom request, String token) {
        String accountId=auth.accountId(token);
        String requestId=request.requestId().toString();
        Room room=rooms.findByCreationRequestId(requestId).orElseGet(() -> rooms.save(new Room(UUID.randomUUID().toString(),request.roomName().trim(),newInviteCode(),requestId,request.eventDate(),request.eventTime(),clean(request.region()))));
        return issueAccountMembership(room,accountId,request.displayName(),"HOST");
    }

    @Transactional
    public RoomResponse join(RoomRequests.JoinRoom request) {
        String inviteCode = request.inviteCode().trim().toUpperCase(Locale.ROOT);
        Room room = rooms.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mã tham gia không hợp lệ."));
        if (!"OPEN".equals(room.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Phòng hiện không nhận thành viên mới.");
        }
        return issueMembership(room, request.guestId(), request.displayName(), "MEMBER");
    }

    @Transactional
    public RoomResponse joinForAccount(RoomRequests.JoinRoom request, String token) {
        String accountId=auth.accountId(token);
        String inviteCode=request.inviteCode().trim().toUpperCase(Locale.ROOT);
        Room room=rooms.findByInviteCode(inviteCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Mã tham gia không hợp lệ."));
        if (!"OPEN".equals(room.getStatus())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Phòng hiện không nhận thành viên mới.");
        return issueAccountMembership(room,accountId,request.displayName(),"MEMBER");
    }

    @Transactional(readOnly = true)
    public RoomPreview preview(RoomRequests.PreviewRoom request) {
        String inviteCode = request.inviteCode().trim().toUpperCase(Locale.ROOT);
        Room room = rooms.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mã tham gia không hợp lệ."));
        if (!"OPEN".equals(room.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Phòng hiện không nhận thành viên mới.");
        }
        return RoomPreview.from(room,memberships.countByRoomId(room.getId()));
    }

    @Transactional(readOnly = true)
    public RoomInviteLinkResponse getInviteLink(String roomId, String accessToken) {
        RoomAccess access = authorize(roomId, accessToken);
        Room room = access.room();
        String code = room.getInviteCode();
        String publicUrl = publicWebUrl + "/?code=" + code;
        String deepLink = deepLinkScheme + "://join/" + code;
        String qrImageUrl = apiBaseUrl + "/api/rooms/invite/" + code + "/qr";
        return new RoomInviteLinkResponse(
                room.getId(),
                room.getName(),
                code,
                room.getStatus(),
                "OPEN".equals(room.getStatus()),
                publicUrl,
                deepLink,
                publicUrl,
                qrImageUrl
        );
    }

    @Transactional(readOnly = true)
    public RoomPublicInvitePreview previewPublicInvite(String rawInviteCode) {
        String inviteCode = normalizeInviteCode(rawInviteCode);
        Room room = rooms.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mã tham gia không hợp lệ."));
        return RoomPublicInvitePreview.from(room, memberships.countByRoomId(room.getId()));
    }

    @Transactional(readOnly = true)
    public byte[] generateInviteQrPng(String rawInviteCode, int size) {
        String inviteCode = normalizeInviteCode(rawInviteCode);
        Room room = rooms.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mã tham gia không hợp lệ."));
        String publicUrl = publicWebUrl + "/?code=" + room.getInviteCode();
        return qrCodeService.generatePng(publicUrl, size);
    }

    private static String normalizeInviteCode(String rawInviteCode) {
        if (rawInviteCode == null || rawInviteCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã tham gia không hợp lệ.");
        }
        return rawInviteCode.trim().toUpperCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public RoomResponse get(String roomId, String accessToken) {
        RoomAccess access = authorize(roomId, accessToken);
        return response(access.room(),access.member(),null);
    }

    @Transactional(readOnly = true)
    public RoomAccess authorize(String roomId, String accessToken) {
        Room room = rooms.findById(roomId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phòng."));
        if (accessToken == null || accessToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Phiên truy cập không hợp lệ.");
        }
        Membership member = memberships.findByRoomIdAndAccessTokenHash(roomId, sha256(accessToken)).orElse(null);
        if(member==null) {
            try { member=memberships.findByRoomIdAndAccountId(roomId,auth.accountId(accessToken)).orElse(null); }
            catch(ResponseStatusException ignored) { }
        }
        if(member==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Phiên đã hết hạn hoặc không hợp lệ.");
        return new RoomAccess(room, member);
    }

    @Transactional
    public void claim(String roomId,String accountToken,String guestToken) {
        String accountId=auth.accountId(accountToken);
        RoomAccess old=authorize(roomId,guestToken);
        if(old.member().getAccountId()!=null) return;
        if(memberships.findByRoomIdAndAccountId(roomId,accountId).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Tài khoản đã có quyền vào phòng này.");
        old.member().claim(accountId);
        changed(old.room());
    }

    @Transactional
    public RoomResponse addProposal(String roomId,String token,RoomRequests.CreateProposal request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        RoomProposal proposal=proposals.save(new RoomProposal(UUID.randomUUID().toString(),roomId,access.member().getId(),request.title().trim(),clean(request.description()),request.scheduledTime(),clean(request.location()),request.estimatedCostPerPerson(),request.latitude(),request.longitude()));
        changed(access.room());
        String title=proposal.getTitle();
        notifyMembers(roomId,access.member().getId(),"PROPOSAL_CREATED","Đề xuất mới",title);
        afterCommit(()->push.notifyProposal(roomId,proposal.getId(),title));
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse addAvailabilitySlots(String roomId,String token,AddAvailabilitySlotsRequest request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        if("FINALIZED".equals(access.room().getPhase()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Không thể thêm khung giờ sau khi đã chốt lịch.");
        var existing=availabilitySlots.findAllByRoomIdOrderByStartsAtAsc(roomId);
        var existingTimes=existing.stream().map(RoomAvailabilitySlot::getStartsAt).collect(java.util.stream.Collectors.toSet());
        var additions=request.startsAt().stream().distinct().filter(time->!existingTimes.contains(time)).toList();
        if(additions.size()!=request.startsAt().size())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Danh sách có khung giờ trùng hoặc đã tồn tại.");
        availabilitySlots.saveAll(additions.stream().map(time->new RoomAvailabilitySlot(UUID.randomUUID().toString(),roomId,time)).toList());
        changed(access.room());
        notifyMembers(roomId,access.member().getId(),"AVAILABILITY_ADDED","Khung giờ mới",additions.size()+" khung giờ vừa được đề xuất.");
        afterCommit(()->push.notifyRoom(roomId,"Khung giờ mới",additions.size()+" khung giờ vừa được đề xuất."));
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse commentOnProposal(String roomId,String proposalId,String token,RoomCommentRequest request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        proposalInRoom(roomId,proposalId);
        comments.save(new RoomComment(UUID.randomUUID().toString(),roomId,access.member().getId(),proposalId,null,request.content().trim()));
        changed(access.room());
        notifyMembers(roomId,access.member().getId(),"DISCUSSION","Có bình luận mới","Một thành viên vừa bình luận về đề xuất.");
        afterCommit(()->push.notifyRoom(roomId,"Có bình luận mới","Một thành viên vừa bình luận về đề xuất."));
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse commentOnAvailabilitySlot(String roomId,String slotId,String token,RoomCommentRequest request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        availabilitySlots.findById(slotId).filter(slot->slot.getRoomId().equals(roomId)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy khung giờ."));
        comments.save(new RoomComment(UUID.randomUUID().toString(),roomId,access.member().getId(),null,slotId,request.content().trim()));
        changed(access.room());
        notifyMembers(roomId,access.member().getId(),"DISCUSSION","Có bình luận mới","Một thành viên vừa bình luận về khung giờ.");
        afterCommit(()->push.notifyRoom(roomId,"Có bình luận mới","Một thành viên vừa bình luận về khung giờ."));
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse toggleVote(String roomId,String proposalId,String token) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        if(!"VOTING".equals(access.room().getPhase())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Phòng chưa ở giai đoạn bình chọn.");
        RoomProposal proposal=proposals.findById(proposalId).filter(p -> p.getRoomId().equals(roomId)).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy đề xuất."));
        votes.findByProposalIdAndMembershipId(proposal.getId(),access.member().getId()).ifPresentOrElse(
                vote -> votes.delete(vote),
                () -> votes.save(new RoomVote(UUID.randomUUID().toString(),proposal.getId(),access.member().getId())));
        changed(access.room());
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse setVote(String roomId, String proposalId, String token, int value) {
        if (value < 0 || value > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá trị bình chọn phải từ 0 đến 2 (0: Bỏ qua, 1: Ủng hộ, 2: Rất muốn).");
        }
        RoomAccess access = authorize(roomId, token);
        ensureRoomOpen(access.room());
        RoomProposal proposal = proposals.findById(proposalId).filter(p -> p.getRoomId().equals(roomId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đề xuất."));

        votes.findByProposalIdAndMembershipId(proposal.getId(), access.member().getId()).ifPresentOrElse(
                vote -> {
                    vote.setVoteValue(value);
                    votes.save(vote);
                },
                () -> votes.save(new RoomVote(UUID.randomUUID().toString(), proposal.getId(), access.member().getId(), value))
        );
        changed(access.room());
        return response(access.room(), access.member(), null);
    }

    @Transactional
    public RoomResponse updateItinerary(String roomId, String token, java.util.List<String> proposalIds) {
        RoomAccess access = authorize(roomId, token);
        ensureRoomOpen(access.room());
        if (!"HOST".equals(access.member().getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ phòng mới được thiết lập lịch trình.");
        }
        if (proposalIds != null && !proposalIds.isEmpty()) {
            access.room().setSelectedProposalIds(String.join(",", proposalIds));
            access.room().changePhase(access.room().getPhase(), proposalIds.get(0));
        } else {
            access.room().setSelectedProposalIds(null);
        }
        changed(access.room());
        return response(access.room(), access.member(), null);
    }

    @Transactional
    public RoomResponse endRoom(String roomId, String token) {
        RoomAccess access = authorize(roomId, token);
        if (!"HOST".equals(access.member().getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ phòng mới có quyền kết thúc chuyến đi.");
        }
        access.room().setStatus("ENDED");
        java.time.Instant now = java.time.Instant.now();
        access.room().setEndedAt(now);
        roomAlbums.findByRoomId(roomId).ifPresent(a -> {
            a.onRoomEnded(now);
            roomAlbums.save(a);
        });
        changed(access.room());
        return response(access.room(), access.member(), null);
    }

    @Transactional
    public RoomResponse reopenRoom(String roomId, String token) {
        RoomAccess access = authorize(roomId, token);
        if (!"HOST".equals(access.member().getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ phòng mới có quyền mở lại kèo.");
        }
        access.room().setStatus("OPEN");
        access.room().setEndedAt(null);
        roomAlbums.findByRoomId(roomId).ifPresent(a -> {
            a.onRoomReopened();
            roomAlbums.save(a);
        });
        changed(access.room());
        return response(access.room(), access.member(), null);
    }

    @Transactional
    public RoomResponse updateAvailabilityOptions(String roomId,String token,AvailabilityOptionsRequest request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        if(!"HOST".equals(access.member().getRole()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Chỉ chủ phòng mới được thiết lập các khung giờ.");
        if("FINALIZED".equals(access.room().getPhase()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Không thể đổi khung giờ sau khi đã chốt lịch.");
        var distinct=request.startsAt().stream().distinct().toList();
        if(distinct.size()!=request.startsAt().size())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Không thể thêm trùng khung giờ.");
        String title=request.title().trim();
        if(title.isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Vui lòng nhập tiêu đề bình chọn.");
        var existing=availabilitySlots.findAllByRoomIdOrderByStartsAtAsc(roomId);
        var currentTimes=existing.stream().map(RoomAvailabilitySlot::getStartsAt).sorted().toList();
        var nextTimes=distinct.stream().sorted().toList();
        if(!currentTimes.equals(nextTimes)) {
            availabilitySlots.deleteAllByRoomId(roomId);
            availabilitySlots.saveAll(distinct.stream().map(start->new RoomAvailabilitySlot(UUID.randomUUID().toString(),roomId,start)).toList());
        }
        access.room().setAvailabilityTitle(title);
        changed(access.room());
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse updateAvailabilityVotes(String roomId,String token,AvailabilityVotesRequest request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        if("FINALIZED".equals(access.room().getPhase()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Không thể đổi lựa chọn giờ sau khi đã chốt lịch.");
        var roomSlots=availabilitySlots.findAllByRoomIdOrderByStartsAtAsc(roomId);
        var validIds=roomSlots.stream().map(RoomAvailabilitySlot::getId).collect(java.util.stream.Collectors.toSet());
        var selected=request.slotIds().stream().collect(java.util.stream.Collectors.toSet());
        if(selected.size()!=request.slotIds().size()||!validIds.containsAll(selected))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Danh sách khung giờ không hợp lệ.");
        var ids=roomSlots.stream().map(RoomAvailabilitySlot::getId).toList();
        if(!ids.isEmpty())availabilityVotes.deleteAllBySlotIdInAndMembershipId(ids,access.member().getId());
        availabilityVotes.saveAll(selected.stream().map(id->new RoomAvailabilityVote(UUID.randomUUID().toString(),id,access.member().getId())).toList());
        changed(access.room());
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse selectAvailabilitySlot(String roomId,String slotId,String token) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        if(!"HOST".equals(access.member().getRole()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Chỉ chủ phòng mới được chốt giờ.");
        if("FINALIZED".equals(access.room().getPhase()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Lịch đã được chốt.");
        RoomAvailabilitySlot slot=availabilitySlots.findById(slotId).filter(item->item.getRoomId().equals(roomId)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy khung giờ."));
        access.room().setEventDateTime(slot.getStartsAt());
        changed(access.room());
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public RoomResponse changePhase(String roomId,String token,RoomRequests.ChangePhase request) {
        RoomAccess access=authorize(roomId,token);
        ensureRoomOpen(access.room());
        if(!"HOST".equals(access.member().getRole())) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Chỉ chủ phòng mới được đổi giai đoạn.");
        String phase=request.phase().trim().toUpperCase(Locale.ROOT);
        if(!java.util.Set.of("COLLECTING","VOTING","FINALIZED").contains(phase)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Giai đoạn không hợp lệ.");
        String selected=null;
        if(request.selectedProposalId()!=null&&!request.selectedProposalId().isBlank()) selected=proposals.findById(request.selectedProposalId()).filter(p -> p.getRoomId().equals(roomId)).map(RoomProposal::getId).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,"Đề xuất được chọn không thuộc phòng này."));
        if("FINALIZED".equals(phase)&&selected==null) selected=proposals.findAllByRoomIdOrderByCreatedAtAsc(roomId).stream().max(java.util.Comparator.comparingLong(p->votes.countByProposalId(p.getId()))).map(RoomProposal::getId).orElse(null);
        String currentPhase=access.room().getPhase().trim().toUpperCase(Locale.ROOT);
        boolean allowed=switch(currentPhase) {
            case "IDEAS","COLLECTING" -> "COLLECTING".equals(phase)||"VOTING".equals(phase);
            case "VOTING" -> "COLLECTING".equals(phase)||"VOTING".equals(phase)||"FINALIZED".equals(phase);
            case "FINALIZED" -> "FINALIZED".equals(phase);
            default -> false;
        };
        if(!allowed) throw new ResponseStatusException(HttpStatus.CONFLICT,"Không thể chuyển sang giai đoạn đã chọn.");
        // Keep existing votes when reopening contributions. Members can add proposals during voting,
        // so returning to collect more ideas must not erase any group's work.
        access.room().changePhase(phase,selected); changed(access.room());
        if(!phase.equals(currentPhase)){String message=phase.equals("FINALIZED")?"Nhóm đã chốt phương án.":phase.equals("VOTING")?"Bình chọn đã bắt đầu.":"Phòng quay lại giai đoạn góp ý.";notifyMembers(roomId,access.member().getId(),"PLAN_PHASE","Cập nhật tiến độ phòng",message);afterCommit(()->push.notifyRoom(roomId,"Cập nhật tiến độ phòng",message));}
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public void leave(String roomId,String token) {
        RoomAccess access=authorize(roomId,token);
        Membership leaving=access.member(); Room room=access.room();
        if("HOST".equals(leaving.getRole())) {
            Membership next=memberships.findAllByRoomIdAndIdNotOrderByCreatedAtAsc(roomId,leaving.getId()).stream().findFirst().orElse(null);
            if(next==null){rooms.delete(room);afterCommit(()->realtime.closeRoom(roomId));return;}
            next.promoteToHost();
        }
        memberships.delete(leaving); changed(room); afterCommit(()->realtime.disconnectMembership(roomId,leaving.getId()));
    }

    @Transactional
    public RoomResponse updateProposal(String roomId,String proposalId,String token,RoomRequests.CreateProposal request){
        RoomAccess access=authorize(roomId,token); Room room=access.room();ensureRoomOpen(room);
        RoomProposal proposal=proposalInRoom(roomId,proposalId);
        ensureProposalEditable(room, proposal);
        ensureCanManageProposal(access.member(),proposal);
        proposal.update(request.title().trim(),clean(request.description()),request.scheduledTime(),clean(request.location()),request.estimatedCostPerPerson(),request.latitude(),request.longitude());
        // PC-03 & CP-07: Sửa nội dung vô hiệu hóa phiếu riêng ý để bình chọn lại
        votes.deleteAllByProposalId(proposalId);
        changed(room);return response(room,access.member(),null);
    }

    @Transactional
    public RoomResponse deleteProposal(String roomId,String proposalId,String token){
        RoomAccess access=authorize(roomId,token); Room room=access.room();ensureRoomOpen(room);
        RoomProposal proposal=proposalInRoom(roomId,proposalId);
        ensureProposalEditable(room, proposal);ensureCanManageProposal(access.member(),proposal);
        votes.deleteAllByProposalId(proposalId);proposals.delete(proposal);
        if(proposalId.equals(room.getSelectedProposalId()))room.changePhase(room.getPhase(),null);
        changed(room);return response(room,access.member(),null);
    }

    @Transactional
    public RoomResponse setProposalCompleted(String roomId,String proposalId,String token,ProposalCompletionRequest request){
        RoomAccess access=authorize(roomId,token);ensureRoomOpen(access.room()); RoomProposal proposal=proposalInRoom(roomId,proposalId);
        if (request.skipped() != null) {
            if (!"HOST".equals(access.member().getRole())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ phòng mới có quyền bỏ qua hoặc phục hồi chặng.");
            }
            proposal.setSkipped(request.skipped());
        }
        if (request.completed() != null) {
            proposal.setCompleted(request.completed());
        }
        changed(access.room());
        return response(access.room(),access.member(),null);
    }

    @Transactional
    public void kickMember(String roomId,String membershipId,String token){
        RoomAccess access=authorize(roomId,token);
        if(!"HOST".equals(access.member().getRole()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Chỉ chủ phòng mới được mời thành viên ra khỏi phòng.");
        if(access.member().getId().equals(membershipId))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Chủ phòng không thể tự mời mình ra khỏi phòng.");
        Membership target=memberships.findById(membershipId).filter(m->m.getRoomId().equals(roomId)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy thành viên."));
        votes.deleteAllByMembershipId(membershipId);
        memberships.delete(target);changed(access.room());afterCommit(()->realtime.disconnectMembership(roomId,membershipId));
    }

    @Transactional
    public RoomResponse transferHost(String roomId, String targetMembershipId, String token) {
        RoomAccess access = authorize(roomId, token);
        if (!"HOST".equals(access.member().getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ phòng mới có quyền chuyển quyền chủ phòng.");
        }
        if (access.member().getId().equals(targetMembershipId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bạn đang là chủ phòng hiện tại.");
        }
        Membership target = memberships.findById(targetMembershipId)
                .filter(m -> m.getRoomId().equals(roomId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy thành viên nhận quyền."));
        access.member().demoteToMember();
        target.promoteToHost();
        memberships.save(access.member());
        memberships.save(target);
        changed(access.room());
        return response(access.room(), access.member(), null);
    }

    @Transactional
    public RoomResponse joinByInvitation(Room room, String accountId, String displayName) {
        return issueAccountMembership(room, accountId, displayName, "MEMBER");
    }

    @Transactional(readOnly=true)
    public java.util.List<MyRoomSummary> myRooms(String accountToken,java.util.List<String> guestTokens){
        var found=new java.util.LinkedHashMap<String,Membership>();
        if(accountToken!=null&&!accountToken.isBlank()){
            String accountId=auth.accountId(accountToken);
            memberships.findAllByAccountIdOrderByCreatedAtDesc(accountId).forEach(m->found.put(m.getId(),m));
        }
        if(guestTokens!=null)for(String token:guestTokens)if(token!=null&&!token.isBlank())memberships.findByAccessTokenHash(sha256(token)).ifPresent(m->found.put(m.getId(),m));
        return found.values().stream().map(m->rooms.findById(m.getRoomId()).map(r->new MyRoomSummary(r.getId(),r.getName(),r.getInviteCode(),r.getPhase(),m.getRole(),(int)memberships.countByRoomId(r.getId()),r.getRevision(),r.getUpdatedAt())).orElse(null)).filter(java.util.Objects::nonNull).sorted(java.util.Comparator.comparing(MyRoomSummary::updatedAt).reversed()).toList();
    }

    private RoomProposal proposalInRoom(String roomId,String proposalId){return proposals.findById(proposalId).filter(p->p.getRoomId().equals(roomId)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy đề xuất."));}
    private static void ensureProposalEditable(Room room, RoomProposal proposal){
        if (room.getSelectedProposalIds() != null && !room.getSelectedProposalIds().isBlank()) {
            java.util.List<String> selected = java.util.Arrays.asList(room.getSelectedProposalIds().split(","));
            if (selected.contains(proposal.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Không thể sửa hoặc xóa đề xuất đã thuộc lịch trình chốt. Vui lòng tạo đề xuất thay thế.");
            }
        }
    }
    private static void ensureCanManageProposal(Membership member,RoomProposal proposal){if(!"HOST".equals(member.getRole())&&!member.getId().equals(proposal.getCreatedByMembershipId()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Chỉ người tạo đề xuất hoặc chủ phòng mới được chỉnh sửa.");}
    private void afterCommit(Runnable callback){if(TransactionSynchronizationManager.isSynchronizationActive())TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void afterCommit(){callback.run();}});else callback.run();}
    public record MyRoomSummary(String roomId,String name,String inviteCode,String phase,String viewerRole,int memberCount,long revision,java.time.Instant updatedAt){}

    private RoomResponse issueAccountMembership(Room room,String accountId,String displayName,String role) {
        Membership member=memberships.findByRoomIdAndAccountId(room.getId(),accountId).orElse(null);
        if(member==null) { member=memberships.save(new Membership(UUID.randomUUID().toString(),room.getId(),accountId,displayName.trim(),role,true)); if("MEMBER".equals(role)) changed(room); }
        return response(room,member,null);
    }

    private RoomResponse issueMembership(Room room, UUID guestId, String displayName, String role) {
        String token = randomToken();
        String guestIdHash = sha256(guestId.toString());
        Membership member = memberships.findByRoomIdAndGuestIdHash(room.getId(), guestIdHash).orElse(null);
        if (member == null) {
            member = memberships.save(new Membership(UUID.randomUUID().toString(), room.getId(),
                    guestIdHash, sha256(token), displayName.trim(), role));
            if ("MEMBER".equals(role)) changed(room);
        } else {
            boolean displayNameChanged=!member.getDisplayName().equals(displayName.trim());
            member.refreshSession(sha256(token), displayName.trim());
            if(displayNameChanged)changed(room);
        }
        return response(room,member,token);
    }

    private RoomResponse response(Room room,Membership member,String token) {
        var items=proposals.findAllByRoomIdOrderByCreatedAtAsc(room.getId());
        var itemIds=items.stream().map(RoomProposal::getId).toList();
        var allVotes=itemIds.isEmpty()?java.util.List.<RoomVote>of():votes.findAllByProposalIdIn(itemIds);
        var voterIds=allVotes.stream().map(RoomVote::getMembershipId).distinct().toList();
        var members=memberships.findAllById(voterIds).stream().collect(java.util.stream.Collectors.toMap(Membership::getId,m -> m));
        var votesByProposal=allVotes.stream().collect(java.util.stream.Collectors.groupingBy(RoomVote::getProposalId));
        var proposalComments=itemIds.isEmpty()?java.util.List.<RoomComment>of():comments.findAllByProposalIdInOrderByCreatedAtAsc(itemIds);
        var commentsByProposal=proposalComments.stream().collect(java.util.stream.Collectors.groupingBy(RoomComment::getProposalId));
        var views=items.stream().map(p -> {
            var proposalVotes=votesByProposal.getOrDefault(p.getId(),java.util.List.of());
            var voters=proposalVotes.stream().map(v -> new RoomResponse.Voter(v.getMembershipId().equals(member.getId())?"Bạn":"Ẩn danh")).toList();
            var proposalDiscussion=commentsByProposal.getOrDefault(p.getId(),java.util.List.of()).stream().map(c->new RoomResponse.Comment(c.getId(),c.getMembershipId().equals(member.getId())?"Bạn":"Ẩn danh",c.getContent(),c.getCreatedAt(),c.getMembershipId().equals(member.getId()))).toList();
            long bordaScore = proposalVotes.stream().mapToLong(RoomVote::getVoteValue).sum();
            Integer myVoteValue = proposalVotes.stream().filter(v -> v.getMembershipId().equals(member.getId())).map(RoomVote::getVoteValue).findFirst().orElse(null);
            return new RoomResponse.Proposal(p.getId(),member.getId().equals(p.getCreatedByMembershipId()),p.getTitle(),p.getDescription(),p.getScheduledTime(),p.getCreatedAt(),proposalVotes.size(),voters,myVoteValue!=null,p.isCompleted(),proposalDiscussion,p.getLocation(),p.getEstimatedCostPerPerson(),p.getLatitude(),p.getLongitude(),bordaScore,myVoteValue,p.isSkipped());
        }).toList();
        var onlineIds=realtime.onlineMembershipIds(room.getId());
        var allMembers=memberships.findAllByRoomIdOrderByCreatedAtAsc(room.getId());
        var roomMembers=java.util.stream.IntStream.range(0,allMembers.size()).mapToObj(index -> {
            Membership listed=allMembers.get(index);
            return new RoomResponse.Member(listed.getId(),listed.getDisplayName(),listed.getRole(),onlineIds.contains(listed.getId()));
        }).toList();
        var viewer=roomMembers.stream().filter(m -> m.id().equals(member.getId())).findFirst().orElse(new RoomResponse.Member(member.getId(),member.getDisplayName(),member.getRole(),onlineIds.contains(member.getId())));
        var slots=availabilitySlots.findAllByRoomIdOrderByStartsAtAsc(room.getId());
        var slotIds=slots.stream().map(RoomAvailabilitySlot::getId).toList();
        var slotVotes=slotIds.isEmpty()?java.util.List.<RoomAvailabilityVote>of():availabilityVotes.findAllBySlotIdIn(slotIds);
        var voteCounts=slotVotes.stream().collect(java.util.stream.Collectors.groupingBy(RoomAvailabilityVote::getSlotId,java.util.stream.Collectors.counting()));
        var slotComments=slotIds.isEmpty()?java.util.List.<RoomComment>of():comments.findAllByAvailabilitySlotIdInOrderByCreatedAtAsc(slotIds);
        var commentsBySlot=slotComments.stream().collect(java.util.stream.Collectors.groupingBy(RoomComment::getAvailabilitySlotId));
        var slotsView=slots.stream().map(slot->{var discussion=commentsBySlot.getOrDefault(slot.getId(),java.util.List.of()).stream().map(c->new RoomResponse.Comment(c.getId(),c.getMembershipId().equals(member.getId())?"Bạn":"Ẩn danh",c.getContent(),c.getCreatedAt(),c.getMembershipId().equals(member.getId()))).toList();return new RoomResponse.AvailabilitySlot(slot.getId(),slot.getStartsAt(),voteCounts.getOrDefault(slot.getId(),0L),slotVotes.stream().anyMatch(v->v.getSlotId().equals(slot.getId())&&v.getMembershipId().equals(member.getId())),room.getEventDate()!=null&&room.getEventTime()!=null&&room.getEventDate().atTime(room.getEventTime()).equals(slot.getStartsAt()),discussion);}).toList();
        var selectedProposalIds = room.getSelectedProposalIds() != null && !room.getSelectedProposalIds().isBlank()
                ? java.util.Arrays.asList(room.getSelectedProposalIds().split(","))
                : java.util.List.<String>of();
        return new RoomResponse(room.getId(),room.getName(),room.getInviteCode(),room.getPhase(),room.getStatus(),room.getEventDate(),room.getEventTime(),room.getRegion(),room.getCreatedAt(),room.getRevision(),memberships.countByRoomId(room.getId()),viewer,roomMembers,token,room.getSelectedProposalId(),views,slotsView,room.getAvailabilityTitle(),room.getPlanNotes(),room.getEventLatitude(),room.getEventLongitude(),room.getMeetupLatitude(),room.getMeetupLongitude(),room.getWeatherFallback(),selectedProposalIds,room.getEndedAt());
    }

    private void changed(Room room) {
        room.bumpRevision();
        String roomId=room.getId(); long revision=room.getRevision();
        if(TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit(){realtime.publishRevision(roomId,revision);}
        });
        else realtime.publishRevision(roomId,revision);
    }
    public void markRoomChanged(Room room){changed(room);}

    private void notifyMembers(String roomId,String actorId,String type,String title,String body) {
        memberships.findAllByRoomIdAndIdNotOrderByCreatedAtAsc(roomId,actorId).forEach(member -> jdbc.update(
                "INSERT INTO room_notifications(id,room_id,membership_id,notification_type,title,body) VALUES (?,?,?,?,?,?)",
                UUID.randomUUID().toString(),roomId,member.getId(),type,title,body));
    }

    private static void ensureRoomOpen(Room room){if(!"OPEN".equals(room.getStatus()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Kế hoạch đã bị hủy. Chủ phòng cần mở lại trước khi tiếp tục.");}

    private String newInviteCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder code = new StringBuilder(6);
            for (int i = 0; i < 6; i++) code.append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]);
            String candidate = code.toString();
            if (!rooms.existsByInviteCode(candidate)) return candidate;
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể tạo mã tham gia lúc này.");
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
