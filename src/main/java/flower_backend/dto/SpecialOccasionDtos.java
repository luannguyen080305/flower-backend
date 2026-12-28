package flower_backend.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class SpecialOccasionDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OccasionItemDto {
        private Long id;
        private String occasionType;
        private String occasionTypeLabel;
        private String recipientName;
        private String title;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate eventDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate nextOccurrenceDate;
        private long daysUntil;
        private boolean upcomingWithin7Days;
        private boolean repeatYearly;
        private int remindDaysBefore;
        private String note;
        private boolean notifyEnabled;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate lastRemindedForDate;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReminderLogDto {
        private Long id;
        private Long occasionId;
        private String recipientName;
        private String occasionType;
        private String occasionTypeLabel;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate targetEventDate;
        private String channel;
        private String promoCode;
        private String promoDescription;
        private String status;
        private String message;
        private LocalDateTime sentAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OccasionPreferenceDto {
        private boolean globalNotifyEnabled;
        private boolean consentAccepted;
        private LocalDateTime consentAcceptedAt;
        private LocalDateTime unsubscribedAt;
        private String purposeNotice;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OccasionDashboardDto {
        private OccasionPreferenceDto preferences;
        private int totalOccasions;
        private int upcomingSoonCount;
        private int totalRemindersSent;
        private boolean hasActivePromoCampaign;
        private String activePromoLabel;
        private List<OccasionItemDto> occasions;
        private List<ReminderLogDto> reminderHistory;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OccasionUpsertRequest {
        @NotBlank(message = "Vui lòng chọn loại dịp đặc biệt.")
        private String occasionType;

        @NotBlank(message = "Vui lòng nhập tên người được tặng.")
        @Size(max = 120, message = "Tên người được tặng tối đa 120 ký tự.")
        private String recipientName;

        @Size(max = 150, message = "Tiêu đề dịp tối đa 150 ký tự.")
        private String title;

        @NotNull(message = "Vui lòng chọn ngày diễn ra.")
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate eventDate;

        private Boolean repeatYearly;

        @Min(value = 1, message = "Số ngày nhắc trước tối thiểu là 1 ngày.")
        @Max(value = 30, message = "Số ngày nhắc trước tối đa là 30 ngày.")
        private Integer remindDaysBefore;

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
        private String note;

        private Boolean notifyEnabled;

        private Boolean consentAccepted;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PreferenceUpdateRequest {
        @NotNull(message = "Thiếu trạng thái nhận thông báo.")
        private Boolean globalNotifyEnabled;
        private Boolean consentAccepted;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DeleteAllDataRequest {
        @NotNull(message = "Vui lòng xác nhận xóa toàn bộ dữ liệu.")
        private Boolean confirmDelete;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UnsubscribeRequest {
        @NotBlank(message = "Thiếu mã hủy đăng ký.")
        private String token;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ActionMessageDto {
        private String message;
        private ReminderLogDto log;
    }
}