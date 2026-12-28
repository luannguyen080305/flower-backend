package flower_backend.service;

import flower_backend.dto.CheckoutDtos.SendOtpResponse;
import flower_backend.dto.CheckoutDtos.VerifyOtpResponse;
import flower_backend.entity.CheckoutOtpVerification;
import flower_backend.exception.CheckoutException;
import flower_backend.repository.CheckoutOtpRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class CheckoutOtpService {
    private static final Logger log = LoggerFactory.getLogger(CheckoutOtpService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final CheckoutOtpRepository otpRepo;

    @Value("${app.checkout.otp.ttl-seconds:300}")
    private int ttlSeconds;
    @Value("${app.checkout.otp.cooldown-seconds:60}")
    private int cooldownSeconds;
    @Value("${app.checkout.otp.max-send-per-hour-phone:5}")
    private int maxSendPerHourPhone;
    @Value("${app.checkout.otp.max-send-per-hour-ip:15}")
    private int maxSendPerHourIp;
    @Value("${app.checkout.otp.max-attempts:5}")
    private int maxAttempts;
    @Value("${app.checkout.otp.token-ttl-minutes:15}")
    private int tokenTtlMinutes;
    @Value("${app.checkout.otp.dev-mode:false}")
    private boolean devMode;

    public CheckoutOtpService(CheckoutOtpRepository otpRepo) {
        this.otpRepo = otpRepo;
    }

    public static String normalizeVnPhone(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("[\\s.\\-()]", "");
        if (cleaned.startsWith("+84")) return "0" + cleaned.substring(3);
        return cleaned;
    }

    @Transactional
    public SendOtpResponse sendOtp(String rawPhone, String ipAddress) {
        String phone = normalizeVnPhone(rawPhone);
        if (!phone.matches("^0(3|5|7|8|9)[0-9]{8}$")) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Số điện thoại Việt Nam không hợp lệ.");
        }

        LocalDateTime now = LocalDateTime.now(VN_ZONE);
        LocalDateTime oneHourAgo = now.minusHours(1);

        otpRepo.findTopByPhoneOrderByCreatedAtDesc(phone).ifPresent(last -> {
            long elapsed = Duration.between(last.getCreatedAt(), now).getSeconds();
            if (elapsed >= 0 && elapsed < cooldownSeconds) {
                long wait = cooldownSeconds - elapsed;
                throw new CheckoutException(HttpStatus.TOO_MANY_REQUESTS,
                        "Vui lòng đợi " + wait + " giây trước khi gửi lại mã OTP.");
            }
        });

        long sentByPhone = otpRepo.countByPhoneAndCreatedAtAfter(phone, oneHourAgo);
        if (sentByPhone >= maxSendPerHourPhone) {
            throw new CheckoutException(HttpStatus.TOO_MANY_REQUESTS,
                    "Số điện thoại này đã đạt giới hạn gửi OTP trong 1 giờ. Vui lòng thử lại sau.");
        }

        String safeIp = (ipAddress == null || ipAddress.isBlank()) ? "unknown" : ipAddress.trim();
        long sentByIp = otpRepo.countByIpAddressAndCreatedAtAfter(safeIp, oneHourAgo);
        if (sentByIp >= maxSendPerHourIp) {
            throw new CheckoutException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã gửi quá nhiều yêu cầu OTP từ thiết bị này. Vui lòng thử lại sau.");
        }

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        byte[] saltBytes = new byte[16];
        SECURE_RANDOM.nextBytes(saltBytes);
        String salt = HexFormat.of().formatHex(saltBytes);

        CheckoutOtpVerification record = new CheckoutOtpVerification();
        record.setPhone(phone);
        record.setIpAddress(safeIp);
        record.setOtpSalt(salt);
        record.setOtpHash(sha256Hex(salt + ":" + otpCode));
        record.setMaxAttempts(maxAttempts);
        record.setExpiresAt(now.plusSeconds(ttlSeconds));
        record.setCreatedAt(now);
        otpRepo.save(record);

        // TODO: Tích hợp cổng SMS thật (eSMS, SpeedSMS, Twilio...) tại đây khi lên production
        if (devMode) {
            log.info("====================================================");
            log.info("[DO FLORIST CHECKOUT OTP] SĐT: {} | Mã OTP: {} (hết hạn {}s)", phone, otpCode, ttlSeconds);
            log.info("====================================================");
        }

        int remaining = Math.max(0, maxSendPerHourPhone - (int) sentByPhone - 1);
        return new SendOtpResponse(
                phone,
                ttlSeconds,
                cooldownSeconds,
                remaining,
                "Đã gửi mã xác thực OTP tới số " + maskPhone(phone) + ".",
                devMode ? otpCode : null
        );
    }

    @Transactional(noRollbackFor = CheckoutException.class)
    public VerifyOtpResponse verifyOtp(String rawPhone, String otpCode) {
        String phone = normalizeVnPhone(rawPhone);
        LocalDateTime now = LocalDateTime.now(VN_ZONE);

        CheckoutOtpVerification record = otpRepo.findTopByPhoneOrderByCreatedAtDesc(phone)
                .orElseThrow(() -> new CheckoutException(HttpStatus.BAD_REQUEST,
                        "Chưa có mã OTP nào được gửi cho số điện thoại này."));

        if (record.isLocked()) {
            throw new CheckoutException(HttpStatus.TOO_MANY_REQUESTS,
                    "Mã OTP đã bị khóa do nhập sai quá số lần quy định. Vui lòng gửi mã mới.");
        }
        if (record.isVerified() && record.getVerificationToken() != null
                && !record.isTokenUsed() && record.getTokenExpiresAt().isAfter(now)) {
            long ttlLeft = Duration.between(now, record.getTokenExpiresAt()).getSeconds();
            return new VerifyOtpResponse(true, record.getVerificationToken(), (int) ttlLeft,
                    "Số điện thoại đã được xác thực.");
        }
        if (record.getExpiresAt().isBefore(now)) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Mã OTP đã hết hạn. Vui lòng gửi lại mã mới.");
        }

        String candidateHash = sha256Hex(record.getOtpSalt() + ":" + otpCode.trim());
        boolean match = MessageDigest.isEqual(
                record.getOtpHash().getBytes(StandardCharsets.UTF_8),
                candidateHash.getBytes(StandardCharsets.UTF_8)
        );

        if (!match) {
            int nextAttempts = record.getAttemptCount() + 1;
            record.setAttemptCount(nextAttempts);
            if (nextAttempts >= record.getMaxAttempts()) {
                record.setLocked(true);
                otpRepo.save(record);
                throw new CheckoutException(HttpStatus.TOO_MANY_REQUESTS,
                        "Bạn đã nhập sai OTP " + record.getMaxAttempts() + " lần. Vui lòng yêu cầu mã mới.");
            }
            otpRepo.save(record);
            int left = record.getMaxAttempts() - nextAttempts;
            throw new CheckoutException(HttpStatus.BAD_REQUEST,
                    "Mã OTP không chính xác. Bạn còn " + left + " lần thử.");
        }

        String token = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime tokenExpiry = now.plusMinutes(tokenTtlMinutes);
        record.setVerified(true);
        record.setVerificationToken(token);
        record.setTokenExpiresAt(tokenExpiry);
        otpRepo.save(record);

        return new VerifyOtpResponse(true, token, tokenTtlMinutes * 60, "Xác thực số điện thoại thành công.");
    }

    @Transactional
    public void consumeVerifiedToken(String rawPhone, String token) {
        if (token == null || token.isBlank()) {
            throw new CheckoutException(HttpStatus.FORBIDDEN,
                    "Vui lòng xác thực mã OTP số điện thoại trước khi đặt hàng.");
        }
        String phone = normalizeVnPhone(rawPhone);
        CheckoutOtpVerification record = otpRepo.findForConsume(token.trim(), phone)
                .orElseThrow(() -> new CheckoutException(HttpStatus.FORBIDDEN,
                        "Phiên xác thực OTP không hợp lệ hoặc không khớp số điện thoại."));

        LocalDateTime now = LocalDateTime.now(VN_ZONE);
        if (!record.isVerified() || record.isTokenUsed()
                || record.getTokenExpiresAt() == null
                || record.getTokenExpiresAt().isBefore(now)) {
            throw new CheckoutException(HttpStatus.FORBIDDEN,
                    "Phiên xác thực OTP đã hết hạn hoặc đã sử dụng. Vui lòng xác thực lại.");
        }
        record.setTokenUsed(true);
        otpRepo.save(record);
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return "***";
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 3);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Không thể băm mã OTP", e);
        }
    }
}