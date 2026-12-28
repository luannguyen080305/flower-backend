package flower_backend.service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class OtpService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String fromEmail;

    private static final SecureRandom RANDOM = new SecureRandom();
    private final Map<String, OtpEntry> otpStorage = new ConcurrentHashMap<>();

    private record OtpEntry(String code, LocalDateTime expiresAt, LocalDateTime canResendAt) {}

    public void generateAndSendOtp(String email) {
        String normalizedEmail = email.trim().toLowerCase();
        OtpEntry existing = otpStorage.get(normalizedEmail);

        if (existing != null && LocalDateTime.now().isBefore(existing.canResendAt())) {
            throw new IllegalArgumentException("Vui lòng đợi 60 giây trước khi yêu cầu gửi lại mã OTP.");
        }

        String otpCode = String.format("%06d", RANDOM.nextInt(1_000_000));
        LocalDateTime now = LocalDateTime.now();
        otpStorage.put(normalizedEmail, new OtpEntry(otpCode, now.plusMinutes(5), now.plusSeconds(60)));

        // Luôn in log ra Console IntelliJ để tiện kiểm thử nhanh trên môi trường dev
        log.info("====================================================");
        log.info("[DO FLORIST OTP] Email: {} | Mã xác thực: {}", normalizedEmail, otpCode);
        log.info("====================================================");

        if (fromEmail == null || fromEmail.isBlank() || fromEmail.contains("email_cua_ban")) {
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail, "Do Florist");
            helper.setTo(normalizedEmail);
            helper.setSubject("[Do Florist] Mã xác thực đăng ký tài khoản: " + otpCode);

            String htmlContent = """
                <div style="font-family: Arial, sans-serif; background-color: #efe7da; padding: 32px 16px;">
                  <div style="max-width: 460px; margin: 0 auto; background: #f8f3eb; border: 1px solid #e3dacb; border-radius: 20px; padding: 32px; text-align: center;">
                    <h2 style="color: #585535; margin: 0 0 8px 0; font-size: 24px;">Do Florist</h2>
                    <p style="color: #6e6b4b; font-size: 13px; margin: 0 0 24px 0;">Xác thực địa chỉ Gmail để hoàn tất đăng ký tài khoản</p>
                    <div style="background: #fcfaf6; border: 1px dashed #585535; border-radius: 14px; padding: 18px; margin-bottom: 20px;">
                      <span style="font-size: 32px; font-weight: bold; letter-spacing: 8px; color: #47452a;">%s</span>
                    </div>
                    <p style="color: #605d42; font-size: 12.5px; line-height: 1.5; margin: 0;">
                      Mã xác thực có hiệu lực trong vòng <strong>5 phút</strong>.<br/>
                      Vui lòng không chia sẻ mã này cho bất kỳ ai.
                    </p>
                  </div>
                </div>
                """.formatted(otpCode);

            helper.setText(htmlContent, true);
            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Không thể gửi email SMTP tới {} (kiểm tra lại App Password): {}", normalizedEmail, e.getMessage());
        }
    }

    public boolean verifyOtp(String email, String inputOtp) {
        if (email == null || inputOtp == null) return false;
        String normalizedEmail = email.trim().toLowerCase();
        OtpEntry entry = otpStorage.get(normalizedEmail);

        if (entry == null) return false;
        if (LocalDateTime.now().isAfter(entry.expiresAt())) {
            otpStorage.remove(normalizedEmail);
            return false;
        }

        boolean matched = entry.code().equals(inputOtp.trim());
        if (matched) {
            otpStorage.remove(normalizedEmail);
        }
        return matched;
    }
}