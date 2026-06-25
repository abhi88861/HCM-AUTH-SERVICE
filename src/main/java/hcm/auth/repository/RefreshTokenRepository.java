package hcm.auth.repository;

import hcm.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE RefreshToken r SET r.revoked = true WHERE r.user.id = :userId AND r.revoked = false")
    void revokeAllByUserId(@Param("userId") UUID userId);

    /** Active (non-revoked, not yet expired) sessions for the user, most recent first. */
    @Query("""
        SELECT r FROM RefreshToken r
        WHERE r.user.id = :userId
          AND r.revoked = false
          AND r.expiresAt > CURRENT_TIMESTAMP
        ORDER BY r.createdAt DESC
    """)
    List<RefreshToken> findActiveByUserId(@Param("userId") UUID userId);

    Optional<RefreshToken> findByIdAndUser_Id(UUID id, UUID userId);

    @Modifying
    @Query("""
        UPDATE RefreshToken r SET r.revoked = true
        WHERE r.user.id = :userId AND r.id <> :keepId AND r.revoked = false
    """)
    int revokeAllByUserIdExcept(@Param("userId") UUID userId, @Param("keepId") UUID keepId);
}
