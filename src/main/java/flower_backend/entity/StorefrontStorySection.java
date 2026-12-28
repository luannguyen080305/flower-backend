package flower_backend.entity;

import flower_backend.entity.StorefrontBanner.ApprovalStatus;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "storefront_story_sections")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StorefrontStorySection {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "section_type", nullable = false, length = 30)
    private StorySectionType sectionType = StorySectionType.MAIN_STORY;

    @Column(length = 100)
    private String eyebrow;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "detail_content", columnDefinition = "TEXT")
    private String detailContent;

    @Column(name = "brand_quote", length = 350)
    private String brandQuote;

    @Column(name = "primary_image_url", length = 500)
    private String primaryImageUrl;

    @Column(name = "secondary_image_url", length = 500)
    private String secondaryImageUrl;

    @Column(name = "cta_text", length = 80)
    private String ctaText;

    @Column(name = "cta_link", length = 255)
    private String ctaLink;

    @Builder.Default
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 1;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 25)
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING_REVIEW;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "updated_by", length = 120)
    private String updatedBy;

    @Builder.Default
    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    public enum StorySectionType {
        MAIN_STORY,
        JOURNEY,
        PHILOSOPHY,
        BEHIND_SCENES,
        FLOWER_MEANING,
        COMMITMENT
    }
}