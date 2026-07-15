package hcm.auth.commons;

import hcm.auth.entity.OtpToken;
import hcm.auth.entity.User;
import hcm.auth.exception.InvalidOtpException;
import hcm.auth.exception.OtpExpiredException;
import hcm.auth.notification.EmailRequest;
import hcm.auth.notification.EmailTemplate;
import hcm.auth.notification.NotificationService;
import hcm.auth.repository.OtpTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class OtpService {

    private final OtpTokenRepository  otpTokenRepository;
    private final NotificationService notificationService;

    @Value("${otp.expiry-minutes:5}")
    private int otpExpiryMinutes;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Generate 6-digit OTP, store SHA-256 hash, enqueue branded HTML email.
     */
    public void generateAndSendOtp(User user, OtpToken.OtpPurpose purpose) {

        otpTokenRepository.invalidateAllForUser(user.getId(), purpose);

        String otpCode = generateSixDigitOtp();

        OtpToken otpToken = OtpToken.builder()
                .userId(user.getId())
                .user(user)
                .codeHash(HashUtil.sha256Hex(otpCode))
                .purpose(purpose)
                .expiresAt(LocalDateTime.now().plusMinutes(otpExpiryMinutes))
                .used(false)
                .attempts(0)
                .build();
        otpTokenRepository.save(otpToken);

        EmailTemplate template = switch (purpose) {
            case LOGIN              -> EmailTemplate.OTP_LOGIN;
            case MFA                -> EmailTemplate.OTP_MFA;
            case RESET_PASSWORD     -> EmailTemplate.OTP_RESET_PASSWORD;
            case EMAIL_VERIFICATION -> EmailTemplate.OTP_EMAIL_VERIFICATION;
        };

        notificationService.enqueue(EmailRequest.builder()
                .template(template)
                .to(user.getEmail())
                .tenant(user.getTenant())
                .variables(Map.of(
                        "greeting",       "Hi " + user.getFirstName(),
                        "intro",          introFor(purpose),
                        "otpCode",        otpCode,
                        "expiryMinutes",  otpExpiryMinutes
                ))
                .build());

        log.debug("OTP queued for user {} | purpose {}", user.getEmail(), purpose);
    }

    /**
     * Verify a submitted OTP. Throws on invalid/expired/exhausted.
     */
    public OtpToken verifyOtp(User user, String submittedCode, OtpToken.OtpPurpose purpose) {

        OtpToken otp = otpTokenRepository
                .findLatestValidOtp(user.getId(), purpose)
                .orElseThrow(() -> new InvalidOtpException("OTP not found. Request a new one."));

        if (otp.isExpired()) {
            throw new OtpExpiredException("OTP has expired. Request a new one.");
        }
        if (otp.isExhausted()) {
            otp.setUsed(true);
            otpTokenRepository.save(otp);
            throw new InvalidOtpException("Too many attempts. Request a new OTP.");
        }
        if (!HashUtil.matches(submittedCode, otp.getCodeHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            if (otp.isExhausted()) otp.setUsed(true);
            otpTokenRepository.save(otp);
            throw new InvalidOtpException("Incorrect OTP. Please try again.");
        }

        otp.setUsed(true);
        otpTokenRepository.save(otp);
        return otp;
    }

    private String generateSixDigitOtp() {
        return String.valueOf(100000 + RANDOM.nextInt(900000));
    }

    private String introFor(OtpToken.OtpPurpose purpose) {
        return switch (purpose) {
            case LOGIN              -> "Use the code below to sign in to your account.";
            case MFA                -> "Enter this verification code to complete your sign-in.";
            case RESET_PASSWORD     -> "Use this code to set a new password.";
            case EMAIL_VERIFICATION -> "Confirm this is your email address with the code below.";
        };
    }
}
