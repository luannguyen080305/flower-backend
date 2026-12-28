package flower_backend.controller;

import flower_backend.config.JwtUtil;
import flower_backend.entity.User;
import flower_backend.entity.UserLoginLog.LoginStatus;
import flower_backend.repository.UserRepository;
import flower_backend.service.OtpService;
import flower_backend.service.UserManagementService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final OtpService otpService;
    private final UserManagementService userManagementService;

    @PostMapping("/send-otp")
    public ResponseEntity<?> sendOtp(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        String phone = body.get("phone");

        if (email == null || email.isBlank() || !email.contains("@")) {
            return ResponseEntity.badRequest().body(Map.of("message", "Vui lòng nhập địa chỉ Gmail hợp lệ."));
        }

        if (userRepository.existsByEmail(email.trim())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Địa chỉ Gmail này đã được đăng ký tài khoản."));
        }

        if (phone != null && !phone.isBlank() && userRepository.existsByPhone(phone.trim())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Số điện thoại này đã được đăng ký."));
        }

        try {
            otpService.generateAndSendOtp(email.trim());
            return ResponseEntity.ok(Map.of("message", "Đã gửi mã OTP 6 số tới Gmail của bạn."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest req) {
        if (req.getFullName() == null || req.getPhone() == null || req.getEmail() == null || req.getPassword() == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Vui lòng nhập đầy đủ họ tên, SĐT, Gmail và mật khẩu."));
        }

        if (userRepository.existsByPhone(req.getPhone().trim())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Số điện thoại này đã được đăng ký."));
        }

        if (userRepository.existsByEmail(req.getEmail().trim())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Địa chỉ Gmail này đã được sử dụng."));
        }

        if (!otpService.verifyOtp(req.getEmail(), req.getOtp())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Mã OTP không chính xác hoặc đã hết hạn."));
        }

        // Chỉ khởi tạo tài khoản Khách hàng (CUSTOMER)
        User newUser = User.builder()
                .fullName(req.getFullName().trim())
                .phone(req.getPhone().trim())
                .email(req.getEmail().trim().toLowerCase())
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .role(User.Role.CUSTOMER)
                .membershipTier(User.MembershipTier.STANDARD)
                .totalSpent(BigDecimal.ZERO)
                .isActive(true)
                .createdAt(LocalDateTime.now())
                .build();

        User saved = userRepository.save(newUser);
        String token = jwtUtil.generateToken(saved);

        return ResponseEntity.ok(Map.of(
                "token", token,
                "user", saved
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest httpReq) {
        String ip = extractClientIp(httpReq);
        String ua = httpReq.getHeader("User-Agent");

        if (req.getIdentifier() == null || req.getPassword() == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Vui lòng nhập SĐT/Email và mật khẩu."));
        }

        String id = req.getIdentifier().trim();
        Optional<User> userOpt = userRepository.findByPhoneOrEmail(id, id);

        if (userOpt.isEmpty() || !passwordEncoder.matches(req.getPassword(), userOpt.get().getPasswordHash())) {
            userManagementService.recordLoginAttempt(
                    userOpt.orElse(null),
                    id,
                    LoginStatus.FAILED,
                    ip,
                    ua,
                    "Sai thông tin đăng nhập hoặc mật khẩu"
            );
            return ResponseEntity.status(401).body(Map.of("message", "Tài khoản hoặc mật khẩu không chính xác."));
        }

        User user = userOpt.get();

        if (Boolean.FALSE.equals(user.getIsActive())) {
            userManagementService.recordLoginAttempt(
                    user,
                    user.getEmail(),
                    LoginStatus.LOCKED_BLOCKED,
                    ip,
                    ua,
                    "Tài khoản đang bị khóa bởi quản trị viên"
            );
            return ResponseEntity.status(403).body(Map.of("message", "Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên."));
        }

        userManagementService.recordLoginAttempt(
                user,
                user.getEmail(),
                LoginStatus.SUCCESS,
                ip,
                ua,
                "Đăng nhập thành công"
        );

        String token = jwtUtil.generateToken(user);

        return ResponseEntity.ok(Map.of(
                "token", token,
                "user", user
        ));
    }

    // ==================== QUÊN MẬT KHẨU (GỬI OTP & ĐẶT LẠI MẬT KHẨU) ====================

    @PostMapping("/forgot-password/send-otp")
    public ResponseEntity<?> sendForgotPasswordOtp(@RequestBody Map<String, String> body) {
        String rawEmail = body.get("email");
        if (rawEmail == null || rawEmail.isBlank() || !rawEmail.contains("@")) {
            return ResponseEntity.badRequest().body(Map.of("message", "Vui lòng nhập địa chỉ Gmail đã đăng ký."));
        }

        String normalizedEmail = rawEmail.trim().toLowerCase();
        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);

        if (userOpt.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Không tìm thấy tài khoản nào gắn với Gmail này."));
        }

        User user = userOpt.get();
        if (Boolean.FALSE.equals(user.getIsActive())) {
            return ResponseEntity.status(403).body(Map.of("message", "Tài khoản này đang bị khóa. Vui lòng liên hệ quản trị viên."));
        }

        try {
            otpService.generateAndSendOtp(user.getEmail());
            return ResponseEntity.ok(Map.of("message", "Đã gửi mã xác thực OTP 6 số tới " + user.getEmail() + "."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/forgot-password/reset")
    public ResponseEntity<?> resetPassword(@RequestBody ResetPasswordRequest req) {
        if (req.getEmail() == null || req.getEmail().isBlank()
                || req.getOtp() == null || req.getOtp().isBlank()
                || req.getNewPassword() == null || req.getNewPassword().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Vui lòng nhập đầy đủ Gmail, mã OTP và mật khẩu mới."));
        }

        if (req.getNewPassword().length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("message", "Mật khẩu mới phải có ít nhất 6 ký tự."));
        }

        if (req.getConfirmPassword() != null && !req.getNewPassword().equals(req.getConfirmPassword())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Xác nhận mật khẩu mới không khớp."));
        }

        String normalizedEmail = req.getEmail().trim().toLowerCase();
        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);
        if (userOpt.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Tài khoản không tồn tại."));
        }

        User user = userOpt.get();
        if (Boolean.FALSE.equals(user.getIsActive())) {
            return ResponseEntity.status(403).body(Map.of("message", "Tài khoản đang bị khóa, không thể đặt lại mật khẩu."));
        }

        if (!otpService.verifyOtp(user.getEmail(), req.getOtp().trim())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Mã OTP không chính xác hoặc đã hết hạn."));
        }

        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        userRepository.save(user);

        return ResponseEntity.ok(Map.of(
                "message", "Đặt lại mật khẩu thành công! Bạn có thể đăng nhập bằng mật khẩu mới."
        ));
    }

    private String extractClientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }

    @Data
    public static class RegisterRequest {
        private String fullName;
        private String phone;
        private String email;
        private String password;
        private String otp;
    }

    @Data
    public static class LoginRequest {
        private String identifier;
        private String password;
    }

    @Data
    public static class ResetPasswordRequest {
        private String email;
        private String otp;
        private String newPassword;
        private String confirmPassword;
    }
}