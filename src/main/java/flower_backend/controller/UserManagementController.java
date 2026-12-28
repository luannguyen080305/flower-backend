package flower_backend.controller;

import flower_backend.dto.UserManagementDtos.*;
import flower_backend.service.UserManagementService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class UserManagementController {

    private final UserManagementService userManagementService;

    // ==================== QUẢN LÝ TÀI KHOẢN & PHÂN QUYỀN (CHỈ ADMIN) ====================

    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<List<UserAccountDto>> getUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(userManagementService.getInternalUsers(keyword, role, status));
    }

    @PostMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserAccountDto> createUser(
            @RequestBody CreateStaffUserRequest request,
            HttpServletRequest httpReq
    ) {
        return ResponseEntity.ok(userManagementService.createStaffUser(request, extractClientIp(httpReq)));
    }

    @PutMapping("/users/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserAccountDto> updateUser(
            @PathVariable Long id,
            @RequestBody UpdateStaffUserRequest request,
            HttpServletRequest httpReq
    ) {
        return ResponseEntity.ok(userManagementService.updateStaffUser(id, request, extractClientIp(httpReq)));
    }

    @PatchMapping("/users/{id}/toggle-lock")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserAccountDto> toggleUserLock(
            @PathVariable Long id,
            HttpServletRequest httpReq
    ) {
        return ResponseEntity.ok(userManagementService.toggleUserLock(id, extractClientIp(httpReq)));
    }

    @GetMapping("/users/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AuditLogsBundleResponse> getAuditAndLoginLogs() {
        return ResponseEntity.ok(userManagementService.getAuditAndLoginLogs());
    }

    // ==================== HỒ SƠ CÁ NHÂN & ĐỔI MẬT KHẨU (MỌI TÀI KHOẢN NỘI BỘ) ====================

    @GetMapping("/profile")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF', 'FLORIST', 'SHIPPER')")
    public ResponseEntity<UserAccountDto> getOwnProfile() {
        return ResponseEntity.ok(userManagementService.getOwnProfile());
    }

    @PutMapping("/profile")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF', 'FLORIST', 'SHIPPER')")
    public ResponseEntity<UserAccountDto> updateOwnProfile(
            @RequestBody UpdateOwnProfileRequest request,
            HttpServletRequest httpReq
    ) {
        return ResponseEntity.ok(userManagementService.updateOwnProfile(request, extractClientIp(httpReq)));
    }

    @PostMapping("/profile/change-password")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'STAFF', 'FLORIST', 'SHIPPER')")
    public ResponseEntity<Object> changeOwnPassword(
            @RequestBody ChangeOwnPasswordRequest request,
            HttpServletRequest httpReq
    ) {
        userManagementService.changeOwnPassword(request, extractClientIp(httpReq));
        return ResponseEntity.ok(Map.of("message", "Đổi mật khẩu thành công."));
    }

    private String extractClientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}