package hcm.auth.repository;

import hcm.auth.entity.OtpToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface OtpTokenRepository extends JpaRepository<OtpToken, UUID> {

    @Query("""
        SELECT o FROM OtpToken o
        WHERE o.userId  = :userId
          AND o.purpose = :purpose
          AND o.used    = false
        ORDER BY o.createdAt DESC
        LIMIT 1
    """)
    Optional<OtpToken> findLatestValidOtp(
            @Param("userId") UUID userId,
            @Param("purpose") OtpToken.OtpPurpose purpose);

    @Modifying
    @Query("""
        UPDATE OtpToken o SET o.used = true
        WHERE o.userId  = :userId
          AND o.purpose = :purpose
          AND o.used    = false
    """)
    void invalidateAllForUser(
            @Param("userId") UUID userId,
            @Param("purpose") OtpToken.OtpPurpose purpose);

    @Modifying
    @Query("DELETE FROM OtpToken o WHERE o.expiresAt < :now")
    int deleteAllExpiredBefore(@Param("now") LocalDateTime now);
}
