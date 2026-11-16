package com.letsplay.chat;

import com.letsplay.social.Friendship;
import com.letsplay.social.UserBlock;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChatAndFriendshipTest {

    @Test
    void testFriendshipLifecycle() {
        Friendship friendship = new Friendship("f1", "acc1", "acc2");
        assertThat(friendship.getStatus()).isEqualTo("PENDING");
        assertThat(friendship.getRelationshipStartedAt()).isNull();

        friendship.accept();
        assertThat(friendship.getStatus()).isEqualTo("ACCEPTED");
        assertThat(friendship.getRelationshipStartedAt()).isNotNull();

        friendship.reject();
        assertThat(friendship.getStatus()).isEqualTo("REJECTED");
    }

    @Test
    void testConversationDeterminismAndWatermark() {
        // Participants are ordered alphabetically to ensure pair uniqueness
        Conversation conv1 = new Conversation("c1", "user_b", "user_a");
        assertThat(conv1.getParticipant1AccountId()).isEqualTo("user_a");
        assertThat(conv1.getParticipant2AccountId()).isEqualTo("user_b");

        assertThat(conv1.isParticipant("user_a")).isTrue();
        assertThat(conv1.isParticipant("user_b")).isTrue();
        assertThat(conv1.isParticipant("user_c")).isFalse();
        assertThat(conv1.getOtherParticipant("user_a")).isEqualTo("user_b");

        // Watermark read sequence test
        ConversationWatermark watermark = new ConversationWatermark("c1", "user_a", 5);
        assertThat(watermark.getLastReadSequence()).isEqualTo(5);

        watermark.updateRead(10);
        assertThat(watermark.getLastReadSequence()).isEqualTo(10);

        // Stale watermark should not decrease
        watermark.updateRead(8);
        assertThat(watermark.getLastReadSequence()).isEqualTo(10);
    }

    @Test
    void testMessageRecall() {
        ConversationMessage msg = new ConversationMessage(
                "m1", "c1", "user_a", "Chào bạn nhé!", null, 1L, UUID.randomUUID().toString()
        );

        assertThat(msg.getState()).isEqualTo("SENT");
        assertThat(msg.getText()).isEqualTo("Chào bạn nhé!");

        msg.recall();
        assertThat(msg.getState()).isEqualTo("RECALLED");
        assertThat(msg.getText()).isEqualTo("Tin nhắn đã được thu hồi");
        assertThat(msg.getRawText()).isEqualTo("Chào bạn nhé!");
    }

    @Test
    void testUserBlock() {
        UserBlock block = new UserBlock("b1", "user_a", "user_b");
        assertThat(block.getBlockerAccountId()).isEqualTo("user_a");
        assertThat(block.getBlockedAccountId()).isEqualTo("user_b");
    }
}
