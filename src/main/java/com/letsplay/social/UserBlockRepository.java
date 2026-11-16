package com.letsplay.social;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserBlockRepository extends JpaRepository<UserBlock, String> {

    Optional<UserBlock> findByBlockerAccountIdAndBlockedAccountId(String blockerAccountId, String blockedAccountId);

    @Query("SELECT COUNT(b) > 0 FROM UserBlock b WHERE (b.blockerAccountId = :a AND b.blockedAccountId = :b) OR (b.blockerAccountId = :b AND b.blockedAccountId = :a)")
    boolean isBlockedEitherWay(@Param("a") String a, @Param("b") String b);

    List<UserBlock> findAllByBlockerAccountId(String blockerAccountId);
}
