package hcm.auth.commons;



import hcm.auth.repository.OtpTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Automatically deletes expired OTP tokens from DB.
 *
 * Runs every 5 minutes.
 * Keeps the otp_tokens table clean — no manual intervention needed.
 *
 * Requires @EnableScheduling in main application class.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OtpCleanupService {

    private final OtpTokenRepository otpTokenRepository;

    /**
     * Deletes all OTP tokens where expires_at < NOW()
     * Runs every 5 minutes (300,000 ms)
     */
    @Scheduled(fixedRate = 300_000)
    @Transactional
    public void deleteExpiredOtps() {
        int deleted = otpTokenRepository.deleteAllExpiredBefore(LocalDateTime.now());
        if (deleted > 0) {
            log.info("OTP Cleanup: deleted {} expired OTP tokens", deleted);
        }
    }
}
