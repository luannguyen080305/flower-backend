package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "storefront_settings")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StorefrontSetting {
    @Id
    private Long id;

    @Column(name = "shop_name", nullable = false, length = 120)
    private String shopName;

    @Column(name = "brand_slogan", nullable = false, length = 300)
    private String brandSlogan;

    @Column(name = "footer_tagline", nullable = false, length = 300)
    private String footerTagline;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(nullable = false, length = 30)
    private String hotline;

    @Column(name = "opening_hours", nullable = false, length = 120)
    private String openingHours;

    @Column(name = "store_image_url", length = 500)
    private String storeImageUrl;

    @Column(name = "facebook_url", length = 255)
    private String facebookUrl;

    @Column(name = "instagram_url", length = 255)
    private String instagramUrl;

    @Column(name = "tiktok_url", length = 255)
    private String tiktokUrl;

    @Column(name = "youtube_url", length = 255)
    private String youtubeUrl;
}