package flower_backend.dto;

import lombok.*;
import java.time.LocalDateTime;
import java.util.List;

public class UserManagementDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class UserAccountDto {
        private Long id;
        private String fullName;
        private String email;
        private String phone;
        private String role;        // ADMIN | MANAGER | STAFF | FLORIST | SHIPPER
        private String roleLabel;
        private boolean isActive;
        private LocalDateTime lastLoginAt;
        private LocalDateTime createdAt;
        private boolean isCurrentUser;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateStaffUserRequest {
        private String fullName;
        private String email;
        private String phone;
        private String role;
        private String initialPassword;
        private Boolean isActive;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpdateStaffUserRequest {
        private String fullName;
        private String phone;
        private String role;
        private Boolean isActive;
        private String resetPassword; // Tùy chọn: chỉ đặt lại nếu Admin nhập mới
    }

    // DTO cập nhật hồ sơ cá nhân: KHÔNG chứa trường role hay isActive để chống tự nâng quyền
    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpdateOwnProfileRequest {
        private String fullName;
        private String phone;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ChangeOwnPasswordRequest {
        private String currentPassword;
        private String newPassword;
        private String confirmPassword;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ActivityLogDto {
        private Long id;
        private String actorName;
        private String actorEmail;
        private String targetEmail;
        private String actionCode;
        private String description;
        private String ipAddress;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LoginLogDto {
        private Long id;
        private String email;
        private String fullName;
        private String roleName;
        private String status;
        private String ipAddress;
        private String userAgent;
        private String note;
        private LocalDateTime loginAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AuditLogsBundleResponse {
        private List<ActivityLogDto> activityLogs;
        private List<LoginLogDto> loginLogs;
    }
}