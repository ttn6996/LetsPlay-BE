package com.letsplay.room;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContinuousPlanningAndFinanceTest {

    @Test
    void testProposalCompletionAndSkipLifecycle() {
        RoomProposal proposal = new RoomProposal(
                "p1", "r1", "m1", "Đi ăn lẩu bò", "Quán gần hồ Xuân Hương",
                LocalDateTime.now(), "Đà Lạt", 150000L, 11.94, 108.45
        );

        assertThat(proposal.isCompleted()).isFalse();
        assertThat(proposal.isSkipped()).isFalse();

        // 1. Member completes stage
        proposal.setCompleted(true);
        assertThat(proposal.isCompleted()).isTrue();

        // 2. Host skips stage
        proposal.setSkipped(true);
        assertThat(proposal.isSkipped()).isTrue();

        // 3. Unskip stage
        proposal.setSkipped(false);
        assertThat(proposal.isSkipped()).isFalse();
    }

    @Test
    void testItineraryLockRule() {
        Room room = new Room("r1", "Du lịch Đà Lạt", "DL123", "req1", null, null, "Lâm Đồng");
        room.setSelectedProposalIds("prop1,prop2,prop3");

        List<String> lockedProposals = Arrays.asList(room.getSelectedProposalIds().split(","));

        // Prop1 is in itinerary -> cannot be edited directly (PC-04)
        assertThat(lockedProposals.contains("prop1")).isTrue();
        assertThat(lockedProposals.contains("prop2")).isTrue();

        // Prop4 is outside itinerary -> can still be edited/voted (CP-07)
        assertThat(lockedProposals.contains("prop4")).isFalse();
    }

    @Test
    void testVoteInvalidationConceptOnContentEdit() {
        // When proposal content is updated, old votes must be reset (PC-03, CP-07)
        RoomVote vote1 = new RoomVote("v1", "prop1", "mem1", 2);
        RoomVote vote2 = new RoomVote("v2", "prop1", "mem2", 1);
        List<RoomVote> currentVotes = new java.util.ArrayList<>(List.of(vote1, vote2));

        assertThat(currentVotes).hasSize(2);

        // Simulation of votes.deleteAllByProposalId("prop1")
        currentVotes.removeIf(v -> "prop1".equals(v.getProposalId()));
        assertThat(currentVotes).isEmpty();
    }
}
