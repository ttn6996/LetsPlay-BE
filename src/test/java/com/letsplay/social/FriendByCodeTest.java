package com.letsplay.social;

import com.letsplay.auth.Account;
import com.letsplay.auth.AccountRepository;
import com.letsplay.auth.UserCodeGenerator;
import com.letsplay.media.PhotoAuthService;
import com.letsplay.media.UserIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FriendByCodeTest {

    @Mock
    private FriendshipRepository friendships;
    @Mock
    private UserBlockRepository blocks;
    @Mock
    private AccountRepository accounts;
    @Mock
    private PhotoAuthService authService;

    private FriendService friendService;

    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        friendService = new FriendService(friendships, blocks, accounts, authService);

        alice = new Account("acc-alice", "alice@example.com", null, "Alice");
        alice.setUserCode("123456");

        bob = new Account("acc-bob", "bob@example.com", null, "Bob");
        bob.setUserCode("654321");
    }

    @Test
    void userCodeGeneratorProducesSixDigits() {
        when(accounts.existsByUserCode(anyString())).thenReturn(false);
        UserCodeGenerator generator = new UserCodeGenerator(accounts);
        String code = generator.generateUnique();
        assertThat(code).matches("\\d{6}");
    }

    @Test
    void getMyCodeReturnsCurrentUserCode() {
        when(authService.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-alice", "Alice", "USER"));
        when(accounts.findById("acc-alice")).thenReturn(Optional.of(alice));

        FriendDtos.MyFriendCodeView view = friendService.getMyCode("tok-a");
        assertThat(view.accountId()).isEqualTo("acc-alice");
        assertThat(view.userCode()).isEqualTo("123456");
        assertThat(view.displayName()).isEqualTo("Alice");
    }

    @Test
    void lookupByUserCodeReturnsRelationshipStatus() {
        when(authService.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-alice", "Alice", "USER"));
        when(accounts.findByUserCode("654321")).thenReturn(Optional.of(bob));
        when(blocks.isBlockedEitherWay("acc-alice", "acc-bob")).thenReturn(false);
        when(friendships.findBetween("acc-alice", "acc-bob")).thenReturn(Optional.empty());

        FriendDtos.UserLookupView result = friendService.lookupByUserCode("tok-a", " 654321 ");
        assertThat(result.accountId()).isEqualTo("acc-bob");
        assertThat(result.userCode()).isEqualTo("654321");
        assertThat(result.displayName()).isEqualTo("Bob");
        assertThat(result.relationshipStatus()).isEqualTo("NONE");
    }

    @Test
    void sendRequestByCodeCreatesPendingFriendship() {
        when(authService.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-alice", "Alice", "USER"));
        when(accounts.findByUserCode("654321")).thenReturn(Optional.of(bob));
        when(accounts.findById("acc-alice")).thenReturn(Optional.of(alice));
        when(accounts.findById("acc-bob")).thenReturn(Optional.of(bob));
        when(blocks.isBlockedEitherWay("acc-alice", "acc-bob")).thenReturn(false);
        when(friendships.findBetween("acc-alice", "acc-bob")).thenReturn(Optional.empty());
        when(friendships.save(any(Friendship.class))).thenAnswer(inv -> inv.getArgument(0));

        FriendDtos.FriendRequestView req = friendService.sendRequestByCode("tok-a", "654321");
        assertThat(req.senderAccountId()).isEqualTo("acc-alice");
        assertThat(req.senderUserCode()).isEqualTo("123456");
        assertThat(req.receiverAccountId()).isEqualTo("acc-bob");
        assertThat(req.receiverUserCode()).isEqualTo("654321");
        assertThat(req.status()).isEqualTo("PENDING");
    }

    @Test
    void sendRequestRejectsInvalidUserCodeFormat() {
        assertThatThrownBy(() -> friendService.sendRequestByCode("tok-a", "12ab"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void sendRequestRejectsSelfUserCode() {
        when(authService.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-alice", "Alice", "USER"));
        when(accounts.findByUserCode("123456")).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> friendService.sendRequestByCode("tok-a", "123456"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void cancelRequestDeletesPendingOutgoingRequest() {
        Friendship pending = new Friendship("req-1", "acc-alice", "acc-bob");
        when(authService.resolveIdentity("tok-a")).thenReturn(new UserIdentity("acc-alice", "Alice", "USER"));
        when(friendships.findById("req-1")).thenReturn(Optional.of(pending));

        friendService.cancelRequest("tok-a", "req-1");
        org.mockito.Mockito.verify(friendships).delete(pending);
    }

    @Test
    void cancelRequestRejectsNonSender() {
        Friendship pending = new Friendship("req-1", "acc-alice", "acc-bob");
        when(authService.resolveIdentity("tok-b")).thenReturn(new UserIdentity("acc-bob", "Bob", "USER"));
        when(friendships.findById("req-1")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> friendService.cancelRequest("tok-b", "req-1"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
