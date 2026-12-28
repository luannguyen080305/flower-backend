package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.util.List;

public class StorefrontDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicBannerDto {
        private Long id;
        private String title;
        private String subtitle;
        private String ctaText;
        private String ctaLink;
        private String imageUrl;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicCategoryDto {
        private Long id;
        private String name;
        private String slug;
        private String iconKey;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicProductCardDto {
        private Long id;
        private String name;
        private String slug;
        private String categoryName;
        private String imageUrl;
        private BigDecimal price;
        private BigDecimal originalPrice;
        private String badge;       // "Bán chạy" | "Mới" | "Ưu đãi" | null
        private boolean isBestSeller;
        private boolean isNewArrival;
        private boolean hasPromo;
        private boolean inStock;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicStorySectionDto {
        private Long id;
        private String sectionType;
        private String eyebrow;
        private String title;
        private String summary;
        private String detailContent;
        private String brandQuote;
        private String primaryImageUrl;
        private String secondaryImageUrl;
        private String ctaText;
        private String ctaLink;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicReviewDto {
        private Long id;
        private String customerName;
        private Integer rating;
        private String comment;
        private String occasionTag;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicStoreInfoDto {
        private String shopName;
        private String brandSlogan;
        private String footerTagline;
        private String address;
        private String hotline;
        private String openingHours;
        private String storeImageUrl;
        private String facebookUrl;
        private String instagramUrl;
        private String tiktokUrl;
        private String youtubeUrl;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class HomePageResponse {
        private PublicStoreInfoDto storeInfo;
        private List<PublicBannerDto> banners;
        private List<PublicCategoryDto> categories;
        private List<PublicProductCardDto> featuredProducts;
        private List<PublicProductCardDto> bestSellerProducts;
        private List<PublicProductCardDto> newArrivalProducts;
        private List<PublicStorySectionDto> storySections;
        private List<PublicReviewDto> reviews;
    }
}