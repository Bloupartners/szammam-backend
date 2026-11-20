package com.szammam.identity.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.szammam.identity.domain.RefreshToken;

import jakarta.persistence.LockModeType;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Locked ({@code FOR UPDATE}) until the transaction ends: parallel refreshes of one token run one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<RefreshToken> findForUpdateByTokenHash(String tokenHash);

    Optional<RefreshToken> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select t from RefreshToken t
            where t.userId = :userId and t.revokedAt is null and t.expiresAt > :now
            order by t.createdAt desc, t.id desc""")
    List<RefreshToken> findActiveByUserId(UUID userId, Instant now);

    /** Unlinks other users' sessions from a device that changed hands. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update RefreshToken t set t.deviceId = null where t.deviceId = :deviceId and t.userId <> :userId")
    int detachDeviceFromOtherUsers(UUID deviceId, UUID userId);

    /** Rotation keeps revoked rows (for reuse detection); a sign-out of everything deletes the sessions. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RefreshToken t where t.userId = :userId")
    int deleteAllForUser(UUID userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RefreshToken t where t.userId = :userId and t.id <> :keepId")
    int deleteAllForUserExcept(UUID userId, UUID keepId);
}
