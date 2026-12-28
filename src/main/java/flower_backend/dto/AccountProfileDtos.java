package flower_backend.dto;

import flower_backend.dto.OrderTrackingDtos.AccountOrderSummaryDto;
import flower_backend.dto.SpecialOccasionDtos.OccasionItemDto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class AccountProfileDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProfileDto {
        private Long id;
        private String fullName;
        private String email;
        private String phone;
        private String role;
        private boolean hasPassword;
        private boolean phoneVerified;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TierRuleDto {
        private String code;
        private String name;
        private BigDecimal minSpent;
        private int discountPercent;
        private BigDecimal freeShipThreshold;
        private String benefitsText;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MemberPerkDto {
        private String source; // TIER | OCCASION
        private String title;
        private String description;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MembershipDto {
        private String tierCode;
        private String tierName;
        private BigDecimal totalSpent;
        private int discountPercent;
        private BigDecimal freeShipThreshold;
        private String benefitsText;
        private String nextTierCode;
        private String nextTierName;
        private BigDecimal nextTierMinSpent;
        private BigDecimal amountToNextTier;
        private int progressPercent;
        private List<MemberPerkDto> activePromos;
        private List<TierRuleDto> allTiers;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddressDto {
        private Long id;
        private String label;
        private String recipientName;
        private String recipientPhone;
        private String province;
        private String district;
        private String ward;
        private String addressLine;
        private String fullAddress;
        private String note;
        private boolean defaultAddress;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccountDashboardDto {
        private ProfileDto profile;
        private MembershipDto membership;
        private List<AddressDto> addresses;
        private int totalOrders;
        private int completedOrders;
        private int waitingApprovalOrders;
        private List<AccountOrderSummaryDto> orders;
        private int totalOccasions;
        private int upcomingOccasionsCount;
        private String activeOccasionPromoLabel;
        private List<OccasionItemDto> occasions;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateProfileRequest {
        @NotBlank(message = "Họ và tên không được để trống.")
        @Size(min = 2, max = 120, message = "Họ và tên phải từ 2 đến 120 ký tự.")
        private String fullName;

        @Size(max = 25, message = "Số điện thoại không hợp lệ.")
        private String phone;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChangePasswordRequest {
        @NotBlank(message = "Vui lòng nhập mật khẩu hiện tại.")
        private String currentPassword;

        @NotBlank(message = "Vui lòng nhập mật khẩu mới.")
        @Size(min = 6, max = 100, message = "Mật khẩu mới phải từ 6 đến 100 ký tự.")
        private String newPassword;

        @NotBlank(message = "Vui lòng xác nhận lại mật khẩu mới.")
        private String confirmPassword;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddressUpsertRequest {
        @Size(max = 50, message = "Nhãn địa chỉ tối đa 50 ký tự.")
        private String label;

        @NotBlank(message = "Vui lòng nhập tên người nhận.")
        @Size(min = 2, max = 120, message = "Tên người nhận phải từ 2 đến 120 ký tự.")
        private String recipientName;

        @NotBlank(message = "Vui lòng nhập số điện thoại người nhận.")
        @Size(min = 9, max = 25, message = "Số điện thoại người nhận không hợp lệ.")
        private String recipientPhone;

        @Size(max = 100, message = "Tỉnh/Thành phố tối đa 100 ký tự.")
        private String province;

        @Size(max = 100, message = "Quận/Huyện tối đa 100 ký tự.")
        private String district;

        @Size(max = 100, message = "Phường/Xã tối đa 100 ký tự.")
        private String ward;

        @NotBlank(message = "Vui lòng nhập số nhà, tên đường.")
        @Size(min = 5, max = 255, message = "Địa chỉ chi tiết phải từ 5 đến 255 ký tự.")
        private String addressLine;

        @Size(max = 255, message = "Ghi chú tối đa 255 ký tự.")
        private String note;

        private Boolean defaultAddress;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccountActionResponse {
        private String message;
        private ProfileDto profile;
    }
}