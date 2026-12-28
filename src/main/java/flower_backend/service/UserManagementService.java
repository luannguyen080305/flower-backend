package flower_backend.service;

import flower_backend.dto.UserManagementDtos.*;
import flower_backend.entity.User;
import flower_backend.entity.User.Role;
import flower_backend.entity.UserActivityLog;
import flower_backend.entity.UserLoginLog;
import flower_backend.entity.UserLoginLog.LoginStatus;
import flower_backend.repository.UserActivityLogRepository;
import flower_backend.repository.UserLoginLogRepository;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserManagementService {

    private final UserRepository userRepository;
    private final UserActivityLogRepository activityLogRepository;
    private final UserLoginLogRepository loginLogRepository;
    private final PasswordEncoder passwordEncoder;

    private static final Set<Role> INTERNAL_ROLES = Set.of(
            Role.ADMIN, Role.MANAGER, Role.STAFF, Role.FLORIST, Role.SHIPPER
    );

    // ==================== 1. DANH SÁCH & QUẢN LÝ TÀI KHOẢN NHÂN VIÊN ====================

    public List<UserAccountDto> getInternalUsers(String keyword, String roleFilter, String statusFilter) {
        User currentUser = getAuthenticatedUser();
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";

        return userRepository.findByRoleInOrderByIdDesc(INTERNAL_ROLES).stream()
                .filter(u -> roleFilter == null || roleFilter.isBlank() || "ALL".equalsIgnoreCase(roleFilter)
                        || u.getRole().name().equalsIgnoreCase(roleFilter))
                .filter(u -> {
                    if (statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)) {
                        return true;
                    }
                    boolean active = Boolean.TRUE.equals(u.getIsActive());
                    return "ACTIVE".equalsIgnoreCase(statusFilter) == active;
                })
                .filter(u -> kw.isEmpty()
                        || (u.getFullName() != null && u.getFullName().toLowerCase().contains(kw))
                        || (u.getEmail() != null && u.getEmail().toLowerCase().contains(kw))
                        || (u.getPhone() != null && u.getPhone().toLowerCase().contains(kw)))
                .map(u -> toAccountDto(u, currentUser.getId()))
                .toList();
    }

    @Transactional
    public UserAccountDto createStaffUser(CreateStaffUserRequest req, String ipAddress) {
        User actor = getAuthenticatedUser();

        if (req.getFullName() == null || req.getFullName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập họ tên nhân viên.");
        }
        if (req.getEmail() == null || req.getEmail().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập email đăng nhập.");
        }
        String normalizedEmail = req.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email này đã tồn tại trong hệ thống.");
        }
        if (req.getInitialPassword() == null || req.getInitialPassword().length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu khởi tạo phải có ít nhất 6 ký tự.");
        }

        Role targetRole = parseInternalRole(req.getRole());
        boolean active = req.getIsActive() == null || req.getIsActive();

        User created = userRepository.save(User.builder()
                .fullName(req.getFullName().trim())
                .email(normalizedEmail)
                .phone(req.getPhone() != null ? req.getPhone().trim() : null)
                .passwordHash(passwordEncoder.encode(req.getInitialPassword()))
                .role(targetRole)
                .isActive(active)
                .createdAt(LocalDateTime.now())
                .build());

        writeActivityLog(
                actor,
                created,
                "CREATE_USER",
                "Tạo tài khoản nhân viên " + created.getFullName() + " (" + created.getEmail() + ") với vai trò " + getRoleLabel(targetRole),
                ipAddress
        );

        return toAccountDto(created, actor.getId());
    }

    @Transactional
    public UserAccountDto updateStaffUser(Long id, UpdateStaffUserRequest req, String ipAddress) {
        User actor = getAuthenticatedUser();
        User target = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản #" + id));

        boolean isSelf = actor.getId().equals(target.getId());
        Role oldRole = target.getRole();
        boolean oldActive = Boolean.TRUE.equals(target.getIsActive());

        // Kiểm soát bảo mật: Chống tự nâng/hạ quyền hoặc tự khóa chính mình
        if (req.getRole() != null && !req.getRole().isBlank()) {
            Role newRole = parseInternalRole(req.getRole());
            if (isSelf && newRole != oldRole) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Không được phép tự thay đổi vai trò của chính tài khoản đang đăng nhập.");
            }
            if (oldRole == Role.ADMIN && newRole != Role.ADMIN
                    && userRepository.countByRoleAndIsActiveTrue(Role.ADMIN) <= 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Phải duy trì ít nhất 1 tài khoản ADMIN đang hoạt động trong hệ thống.");
            }
            target.setRole(newRole);
        }

        if (req.getIsActive() != null) {
            if (isSelf && !req.getIsActive()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Không thể tự khóa tài khoản đang đăng nhập.");
            }
            if (!req.getIsActive() && target.getRole() == Role.ADMIN
                    && userRepository.countByRoleAndIsActiveTrue(Role.ADMIN) <= 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Không thể khóa tài khoản ADMIN hoạt động cuối cùng.");
            }
            target.setIsActive(req.getIsActive());
        }

        if (req.getFullName() != null && !req.getFullName().isBlank()) {
            target.setFullName(req.getFullName().trim());
        }
        if (req.getPhone() != null) {
            target.setPhone(req.getPhone().trim());
        }

        boolean passwordReset = false;
        if (req.getResetPassword() != null && !req.getResetPassword().isBlank()) {
            if (req.getResetPassword().length() < 6) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu đặt lại phải từ 6 ký tự trở lên.");
            }
            target.setPassword(passwordEncoder.encode(req.getResetPassword()));
            passwordReset = true;
        }

        User saved = userRepository.save(target);

        StringBuilder logDesc = new StringBuilder("Cập nhật tài khoản " + saved.getEmail());
        if (oldRole != saved.getRole()) {
            logDesc.append(" | Đổi vai trò: ").append(oldRole.name()).append(" → ").append(saved.getRole().name());
        }
        if (oldActive != Boolean.TRUE.equals(saved.getIsActive())) {
            logDesc.append(Boolean.TRUE.equals(saved.getIsActive()) ? " | Mở khóa tài khoản" : " | Khóa tài khoản");
        }
        if (passwordReset) {
            logDesc.append(" | Đặt lại mật khẩu mới");
        }

        writeActivityLog(actor, saved, "UPDATE_USER", logDesc.toString(), ipAddress);
        return toAccountDto(saved, actor.getId());
    }

    @Transactional
    public UserAccountDto toggleUserLock(Long id, String ipAddress) {
        User actor = getAuthenticatedUser();
        User target = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản #" + id));

        if (actor.getId().equals(target.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể tự khóa tài khoản đang đăng nhập.");
        }

        boolean nextActive = !Boolean.TRUE.equals(target.getIsActive());
        if (!nextActive && target.getRole() == Role.ADMIN
                && userRepository.countByRoleAndIsActiveTrue(Role.ADMIN) <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Không thể khóa tài khoản ADMIN hoạt động cuối cùng.");
        }

        target.setIsActive(nextActive);
        User saved = userRepository.save(target);

        writeActivityLog(
                actor,
                saved,
                nextActive ? "UNLOCK_USER" : "LOCK_USER",
                (nextActive ? "Mở khóa tài khoản " : "Khóa tài khoản ") + saved.getFullName() + " (" + saved.getEmail() + ")",
                ipAddress
        );

        return toAccountDto(saved, actor.getId());
    }

    // ==================== 2. HỒ SƠ CÁ NHÂN & ĐỔI MẬT KHẨU ====================

    public UserAccountDto getOwnProfile() {
        User me = getAuthenticatedUser();
        return toAccountDto(me, me.getId());
    }

    @Transactional
    public UserAccountDto updateOwnProfile(UpdateOwnProfileRequest req, String ipAddress) {
        User me = getAuthenticatedUser();
        if (req.getFullName() == null || req.getFullName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Họ tên không được để trống.");
        }
        me.setFullName(req.getFullName().trim());
        me.setPhone(req.getPhone() != null ? req.getPhone().trim() : null);

        User saved = userRepository.save(me);
        writeActivityLog(saved, saved, "UPDATE_PROFILE",
                "Cập nhật thông tin hồ sơ cá nhân (" + saved.getFullName() + ")", ipAddress);

        return toAccountDto(saved, saved.getId());
    }

    @Transactional
    public void changeOwnPassword(ChangeOwnPasswordRequest req, String ipAddress) {
        User me = getAuthenticatedUser();

        if (req.getCurrentPassword() == null || !passwordEncoder.matches(req.getCurrentPassword(), me.getPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không chính xác.");
        }
        if (req.getNewPassword() == null || req.getNewPassword().length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải có ít nhất 6 ký tự.");
        }
        if (!req.getNewPassword().equals(req.getConfirmPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Xác nhận mật khẩu mới không khớp.");
        }
        if (passwordEncoder.matches(req.getNewPassword(), me.getPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        me.setPassword(passwordEncoder.encode(req.getNewPassword()));
        userRepository.save(me);

        writeActivityLog(me, me, "CHANGE_PASSWORD",
                "Đổi mật khẩu đăng nhập cá nhân thành công", ipAddress);
    }

    // ==================== 3. NHẬT KÝ HOẠT ĐỘNG & LỊCH SỬ ĐĂNG NHẬP ====================

    public AuditLogsBundleResponse getAuditAndLoginLogs() {
        List<ActivityLogDto> activities = activityLogRepository.findTop100ByOrderByCreatedAtDescIdDesc().stream()
                .map(a -> ActivityLogDto.builder()
                        .id(a.getId())
                        .actorName(a.getActorName())
                        .actorEmail(a.getActorEmail())
                        .targetEmail(a.getTargetEmail())
                        .actionCode(a.getActionCode())
                        .description(a.getDescription())
                        .ipAddress(a.getIpAddress())
                        .createdAt(a.getCreatedAt())
                        .build())
                .toList();

        List<LoginLogDto> logins = loginLogRepository.findTop100ByOrderByLoginAtDescIdDesc().stream()
                .map(l -> LoginLogDto.builder()
                        .id(l.getId())
                        .email(l.getEmail())
                        .fullName(l.getFullName())
                        .roleName(l.getRoleName())
                        .status(l.getStatus().name())
                        .ipAddress(l.getIpAddress())
                        .userAgent(l.getUserAgent())
                        .note(l.getNote())
                        .loginAt(l.getLoginAt())
                        .build())
                .toList();

        return AuditLogsBundleResponse.builder()
                .activityLogs(activities)
                .loginLogs(logins)
                .build();
    }

    @Transactional
    public void recordLoginAttempt(User user, String email, LoginStatus status, String ip, String userAgent, String note) {
        if (user != null && status == LoginStatus.SUCCESS) {
            user.setLastLoginAt(LocalDateTime.now());
            userRepository.save(user);
        }
        loginLogRepository.save(UserLoginLog.builder()
                .userId(user != null ? user.getId() : null)
                .email(email != null ? email : (user != null ? user.getEmail() : "unknown"))
                .fullName(user != null ? user.getFullName() : null)
                .roleName(user != null && user.getRole() != null ? user.getRole().name() : null)
                .status(status)
                .ipAddress(ip)
                .userAgent(userAgent != null && userAgent.length() > 280 ? userAgent.substring(0, 280) : userAgent)
                .note(note)
                .loginAt(LocalDateTime.now())
                .build());
    }

    // ==================== HELPERS ====================

    private User getAuthenticatedUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ.");
        }
        if (auth.getPrincipal() instanceof User u && u.getId() != null) {
            return userRepository.findById(u.getId()).orElse(u);
        }
        String identity = auth.getName();
        return userRepository.findByPhoneOrEmail(identity, identity)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản cho phiên: " + identity));
    }

    private Role parseInternalRole(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn vai trò cho nhân viên.");
        }
        try {
            Role role = Role.valueOf(raw.trim().toUpperCase());
            if (!INTERNAL_ROLES.contains(role)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vai trò nhân viên không hợp lệ.");
            }
            return role;
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vai trò không hợp lệ: " + raw);
        }
    }

    private String getRoleLabel(Role role) {
        return switch (role) {
            case ADMIN -> "Admin (Quản trị viên)";
            case MANAGER -> "Quản lý cửa hàng";
            case STAFF -> "Nhân viên";
            case FLORIST -> "Florist (Thợ hoa)";
            case SHIPPER -> "Shipper (Giao hàng)";
            default -> "Khách hàng";
        };
    }

    private UserAccountDto toAccountDto(User u, Long currentUserId) {
        return UserAccountDto.builder()
                .id(u.getId())
                .fullName(u.getFullName())
                .email(u.getEmail())
                .phone(u.getPhone())
                .role(u.getRole().name())
                .roleLabel(getRoleLabel(u.getRole()))
                .isActive(Boolean.TRUE.equals(u.getIsActive()))
                .lastLoginAt(u.getLastLoginAt())
                .createdAt(u.getCreatedAt())
                .isCurrentUser(u.getId() != null && u.getId().equals(currentUserId))
                .build();
    }

    private void writeActivityLog(User actor, User target, String actionCode, String description, String ipAddress) {
        activityLogRepository.save(UserActivityLog.builder()
                .actorId(actor != null ? actor.getId() : null)
                .actorName(actor != null ? actor.getFullName() : "Hệ thống")
                .actorEmail(actor != null ? actor.getEmail() : null)
                .targetUserId(target != null ? target.getId() : null)
                .targetEmail(target != null ? target.getEmail() : null)
                .actionCode(actionCode)
                .description(description)
                .ipAddress(ipAddress)
                .createdAt(LocalDateTime.now())
                .build());
    }
}