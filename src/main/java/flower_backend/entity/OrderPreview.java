package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "order_previews")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OrderPreview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "image_url", nullable = false, length = 500)
    private String imageUrl;

    @Builder.Default
    @Column(name = "version_number", nullable = false)
    private Integer versionNumber = 1;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PreviewStatus status = PreviewStatus.PENDING;

    @Column(name = "uploaded_by_id")
    private Long uploadedById;

    @Builder.Default
    @Column(name = "uploaded_by_name", nullable = false, length = 100)
    private String uploadedByName = "Florist";

    @Column(name = "customer_feedback", columnDefinition = "TEXT")
    private String customerFeedback;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "auto_approve_at")
    private LocalDateTime autoApproveAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    // --- Các phương thức tương thích với OrderService.java cũ ---
    public String getPhotoUrl() {
        return this.imageUrl;
    }

    public void setPhotoUrl(String photoUrl) {
        this.imageUrl = photoUrl;
    }

    public LocalDateTime getUploadedAt() {
        return this.createdAt;
    }

    public void setUploadedAt(LocalDateTime uploadedAt) {
        this.createdAt = uploadedAt;
    }

    public boolean getIsApproved() {
        return this.status == PreviewStatus.APPROVED || this.status == PreviewStatus.AUTO_APPROVED;
    }

    public void setIsApproved(boolean approved) {
        this.status = approved ? PreviewStatus.APPROVED : PreviewStatus.REVISION_REQUESTED;
        this.reviewedAt = LocalDateTime.now();
    }

    public static class OrderPreviewBuilder {
        public OrderPreviewBuilder photoUrl(String photoUrl) {
            this.imageUrl = photoUrl;
            return this;
        }

        public OrderPreviewBuilder uploadedAt(LocalDateTime uploadedAt) {
            this.createdAt$value = uploadedAt;
            this.createdAt$set = true;
            return this;
        }

        public OrderPreviewBuilder isApproved(boolean approved) {
            this.status$value = approved ? PreviewStatus.APPROVED : PreviewStatus.REVISION_REQUESTED;
            this.status$set = true;
            return this;
        }
    }

    public enum PreviewStatus {
        PENDING,            // Đang chờ khách duyệt
        APPROVED,           // Khách đã đồng ý
        REVISION_REQUESTED, // Khách yêu cầu chỉnh sửa
        AUTO_APPROVED       // Hệ thống tự động duyệt sau 15 phút
    }
}