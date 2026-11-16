package com.letsplay.social;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FriendshipRepository extends JpaRepository<Friendship, String> {

    @Query("SELECT f FROM Friendship f WHERE (f.requesterAccountId = :a AND f.addresseeAccountId = :b) OR (f.requesterAccountId = :b AND f.addresseeAccountId = :a)")
    Optional<Friendship> findBetween(@Param("a") String a, @Param("b") String b);

    @Query("SELECT f FROM Friendship f WHERE (f.requesterAccountId = :accountId OR f.addresseeAccountId = :accountId) AND f.status = 'ACCEPTED'")
    List<Friendship> findAllAcceptedFriends(@Param("accountId") String accountId);

    List<Friendship> findAllByAddresseeAccountIdAndStatus(String addresseeAccountId, String status);

    List<Friendship> findAllByRequesterAccountIdAndStatus(String requesterAccountId, String status);
}
