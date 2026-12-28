package flower_backend.service;

import flower_backend.dto.StorefrontDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.StorefrontBanner.ApprovalStatus;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StorefrontService {

    private final StorefrontBannerRepository bannerRepository;
    private final StorefrontStorySectionRepository storyRepository;
    private final StorefrontReviewRepository reviewRepository;
    private final StorefrontSettingRepository settingRepository;
    private final NewsletterSubscriberRepository newsletterRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    // ==================== 1. API CÔNG KHAI CHO TRANG CHỦ KHÁCH HÀNG ====================

    public HomePageResponse getPublicHomePageData() {
        PublicStoreInfoDto storeInfo = getPublicStoreInfo();

        List<PublicBannerDto> banners = bannerRepository
                .findByApprovalStatusAndIsActiveTrueOrderByDisplayOrderAscIdDesc(ApprovalStatus.APPROVED)
                .stream()
                .map(b -> PublicBannerDto.builder()
                        .id(b.getId())
                        .title(b.getTitle())
                        .subtitle(b.getSubtitle())
                        .ctaText(b.getCtaText())
                        .ctaLink(sanitizeInternalLink(b.getCtaLink()))
                        .imageUrl(b.getImageUrl())
                        .build())
                .toList();

        List<PublicCategoryDto> categories = buildPublicCategories();

        List<PublicProductCardDto> allActiveProducts = productRepository.findAll().stream()
                .filter(this::isPublicActiveProduct)
                .map(this::toPublicProductCard)
                .toList();

        List<PublicProductCardDto> bestSellers = allActiveProducts.stream()
                .filter(PublicProductCardDto::isBestSeller)
                .limit(8)
                .toList();
        if (bestSellers.isEmpty()) {
            bestSellers = allActiveProducts.stream().limit(4).toList();
        }

        List<PublicProductCardDto> newArrivals = allActiveProducts.stream()
                .filter(PublicProductCardDto::isNewArrival)
                .limit(8)
                .toList();
        if (newArrivals.isEmpty()) {
            newArrivals = allActiveProducts.stream().limit(4).toList();
        }

        List<PublicProductCardDto> featured = allActiveProducts.stream().limit(8).toList();

        // Chỉ trả về các câu chuyện ĐÃ ĐƯỢC KIỂM DUYỆT (APPROVED)
        List<PublicStorySectionDto> stories = storyRepository
                .findByApprovalStatusAndIsActiveTrueOrderByDisplayOrderAscIdAsc(ApprovalStatus.APPROVED)
                .stream()
                .map(s -> PublicStorySectionDto.builder()
                        .id(s.getId())
                        .sectionType(s.getSectionType().name())
                        .eyebrow(s.getEyebrow())
                        .title(s.getTitle())
                        .summary(s.getSummary())
                        .detailContent(s.getDetailContent())
                        .brandQuote(s.getBrandQuote())
                        .primaryImageUrl(s.getPrimaryImageUrl())
                        .secondaryImageUrl(s.getSecondaryImageUrl())
                        .ctaText(s.getCtaText())
                        .ctaLink(sanitizeInternalLink(s.getCtaLink()))
                        .build())
                .toList();

        List<PublicReviewDto> reviews = reviewRepository
                .findByApprovalStatusAndIsActiveTrueOrderByIdDesc(ApprovalStatus.APPROVED)
                .stream()
                .map(r -> PublicReviewDto.builder()
                        .id(r.getId())
                        .customerName(r.getCustomerName())
                        .rating(r.getRating())
                        .comment(r.getComment())
                        .occasionTag(r.getOccasionTag())
                        .build())
                .toList();

        return HomePageResponse.builder()
                .storeInfo(storeInfo)
                .banners(banners)
                .categories(categories)
                .featuredProducts(featured)
                .bestSellerProducts(bestSellers)
                .newArrivalProducts(newArrivals)
                .storySections(stories)
                .reviews(reviews)
                .build();
    }

    public List<PublicProductCardDto> searchPublicProducts(String keyword) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";
        return productRepository.findAll().stream()
                .filter(this::isPublicActiveProduct)
                .map(this::toPublicProductCard)
                .filter(p -> kw.isEmpty()
                        || (p.getName() != null && p.getName().toLowerCase().contains(kw))
                        || (p.getCategoryName() != null && p.getCategoryName().toLowerCase().contains(kw)))
                .limit(20)
                .toList();
    }

    @Transactional
    public void subscribeNewsletter(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank() || !rawEmail.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập địa chỉ email hợp lệ.");
        }
        String cleanEmail = rawEmail.trim().toLowerCase();
        if (!newsletterRepository.existsByEmail(cleanEmail)) {
            newsletterRepository.save(NewsletterSubscriber.builder()
                    .email(cleanEmail)
                    .subscribedAt(LocalDateTime.now())
                    .build());
        }
    }

    // ==================== 2. QUẢN TRỊ & KIỂM DUYỆT NỘI DUNG (CHỈ ADMIN) ====================

    public List<StorefrontBanner> getAllBannersForAdmin() {
        return bannerRepository.findAllByOrderByDisplayOrderAscIdDesc();
    }

    @Transactional
    public StorefrontBanner saveBanner(StorefrontBanner req) {
        if (req.getTitle() == null || req.getTitle().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu đề banner không được để trống.");
        }
        if (req.getImageUrl() == null || req.getImageUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng tải lên hình ảnh banner.");
        }
        String operator = getCurrentOperator();
        StorefrontBanner entity = (req.getId() != null)
                ? bannerRepository.findById(req.getId()).orElse(new StorefrontBanner())
                : new StorefrontBanner();

        entity.setTitle(req.getTitle().trim());
        entity.setSubtitle(req.getSubtitle());
        entity.setCtaText(req.getCtaText() != null && !req.getCtaText().isBlank() ? req.getCtaText().trim() : "Khám phá bộ sưu tập");
        entity.setCtaLink(sanitizeInternalLink(req.getCtaLink()));
        entity.setImageUrl(req.getImageUrl().trim());
        entity.setDisplayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 1);
        entity.setIsActive(req.getIsActive() == null || req.getIsActive());
        entity.setApprovalStatus(req.getApprovalStatus() != null ? req.getApprovalStatus() : ApprovalStatus.PENDING_REVIEW);
        if (entity.getCreatedBy() == null) entity.setCreatedBy(operator);
        if (entity.getApprovalStatus() == ApprovalStatus.APPROVED) entity.setApprovedBy(operator);

        return bannerRepository.save(entity);
    }

    @Transactional
    public StorefrontBanner approveBanner(Long id, ApprovalStatus status) {
        StorefrontBanner banner = bannerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy banner."));
        banner.setApprovalStatus(status);
        if (status == ApprovalStatus.APPROVED) {
            banner.setApprovedBy(getCurrentOperator());
        }
        return bannerRepository.save(banner);
    }

    @Transactional
    public void deleteBanner(Long id) {
        bannerRepository.deleteById(id);
    }

    public List<StorefrontStorySection> getAllStoriesForAdmin() {
        return storyRepository.findAllByOrderByDisplayOrderAscIdAsc();
    }

    @Transactional
    public StorefrontStorySection saveStorySection(StorefrontStorySection req) {
        if (req.getTitle() == null || req.getTitle().isBlank() || req.getSummary() == null || req.getSummary().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập đầy đủ tiêu đề và nội dung câu chuyện.");
        }
        String operator = getCurrentOperator();
        StorefrontStorySection entity = (req.getId() != null)
                ? storyRepository.findById(req.getId()).orElse(new StorefrontStorySection())
                : new StorefrontStorySection();

        entity.setSectionType(req.getSectionType() != null ? req.getSectionType() : StorefrontStorySection.StorySectionType.MAIN_STORY);
        entity.setEyebrow(req.getEyebrow());
        entity.setTitle(req.getTitle().trim());
        entity.setSummary(req.getSummary().trim());
        entity.setDetailContent(req.getDetailContent());
        entity.setBrandQuote(req.getBrandQuote());
        entity.setPrimaryImageUrl(req.getPrimaryImageUrl());
        entity.setSecondaryImageUrl(req.getSecondaryImageUrl());
        entity.setCtaText(req.getCtaText() != null && !req.getCtaText().isBlank() ? req.getCtaText().trim() : "Khám phá thêm");
        entity.setCtaLink(sanitizeInternalLink(req.getCtaLink()));
        entity.setDisplayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 1);
        entity.setIsActive(req.getIsActive() == null || req.getIsActive());
        entity.setApprovalStatus(req.getApprovalStatus() != null ? req.getApprovalStatus() : ApprovalStatus.PENDING_REVIEW);
        entity.setUpdatedBy(operator);
        entity.setUpdatedAt(LocalDateTime.now());

        return storyRepository.save(entity);
    }

    @Transactional
    public StorefrontStorySection approveStorySection(Long id, ApprovalStatus status) {
        StorefrontStorySection story = storyRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mục câu chuyện."));
        story.setApprovalStatus(status);
        story.setUpdatedBy(getCurrentOperator());
        story.setUpdatedAt(LocalDateTime.now());
        return storyRepository.save(story);
    }

    @Transactional
    public void deleteStorySection(Long id) {
        storyRepository.deleteById(id);
    }

    @Transactional
    public StorefrontSetting updateStoreSettings(StorefrontSetting req) {
        StorefrontSetting setting = settingRepository.findById(1L).orElse(StorefrontSetting.builder().id(1L).build());
        setting.setShopName(req.getShopName() != null && !req.getShopName().isBlank() ? req.getShopName().trim() : "Do Florist");
        setting.setBrandSlogan(req.getBrandSlogan());
        setting.setFooterTagline(req.getFooterTagline());
        setting.setAddress(req.getAddress());
        setting.setHotline(req.getHotline());
        setting.setOpeningHours(req.getOpeningHours());
        if (req.getStoreImageUrl() != null && !req.getStoreImageUrl().isBlank()) {
            setting.setStoreImageUrl(req.getStoreImageUrl());
        }
        setting.setFacebookUrl(req.getFacebookUrl());
        setting.setInstagramUrl(req.getInstagramUrl());
        setting.setTiktokUrl(req.getTiktokUrl());
        setting.setYoutubeUrl(req.getYoutubeUrl());
        return settingRepository.save(setting);
    }

    // ==================== HELPERS ====================

    private PublicStoreInfoDto getPublicStoreInfo() {
        StorefrontSetting s = settingRepository.findById(1L).orElse(StorefrontSetting.builder()
                .id(1L)
                .shopName("Do Florist")
                .brandSlogan("Mỗi bó hoa là một câu chuyện, mỗi món quà là một lời yêu thương.")
                .footerTagline("Trao hoa bằng sự tận tâm, gửi yêu thương bằng cả trái tim.")
                .address("123 Nguyễn Văn Linh, Đà Nẵng")
                .hotline("0901 234 567")
                .openingHours("8:00 - 21:00 (Tất cả các ngày)")
                .storeImageUrl("/img/bouquet-login.jpg")
                .build());

        return PublicStoreInfoDto.builder()
                .shopName(s.getShopName())
                .brandSlogan(s.getBrandSlogan())
                .footerTagline(s.getFooterTagline())
                .address(s.getAddress())
                .hotline(s.getHotline())
                .openingHours(s.getOpeningHours())
                .storeImageUrl(s.getStoreImageUrl())
                .facebookUrl(s.getFacebookUrl())
                .instagramUrl(s.getInstagramUrl())
                .tiktokUrl(s.getTiktokUrl())
                .youtubeUrl(s.getYoutubeUrl())
                .build();
    }

    private List<PublicCategoryDto> buildPublicCategories() {
        List<PublicCategoryDto> defaults = List.of(
                PublicCategoryDto.builder().id(1L).name("Sinh nhật").slug("sinh-nhat").iconKey("BIRTHDAY").build(),
                PublicCategoryDto.builder().id(2L).name("Khai trương").slug("khai-truong").iconKey("OPENING").build(),
                PublicCategoryDto.builder().id(3L).name("Kỷ niệm").slug("ky-niem").iconKey("ANNIVERSARY").build(),
                PublicCategoryDto.builder().id(4L).name("Tang lễ").slug("tang-le").iconKey("SYMPATHY").build(),
                PublicCategoryDto.builder().id(5L).name("Tỏ tình").slug("to-tinh").iconKey("LOVE").build(),
                PublicCategoryDto.builder().id(6L).name("Lễ Tết").slug("le-tet").iconKey("HOLIDAY").build(),
                PublicCategoryDto.builder().id(7L).name("Khác").slug("khac").iconKey("OTHER").build()
        );

        List<Category> dbCategories = categoryRepository.findAll();
        if (dbCategories.isEmpty()) {
            return defaults;
        }

        List<PublicCategoryDto> mapped = new ArrayList<>();
        for (Category c : dbCategories) {
            Boolean active = readBooleanField(c, "getIsActive", "isActive");
            if (active != null && !active) continue;
            String name = readStringField(c, "getName");
            String slug = readStringField(c, "getSlug");
            if (name == null) continue;
            mapped.add(PublicCategoryDto.builder()
                    .id(c.getId())
                    .name(name)
                    .slug(slug != null ? slug : name.toLowerCase().replaceAll("\\s+", "-"))
                    .iconKey(resolveOccasionIcon(name))
                    .build());
        }
        return mapped.isEmpty() ? defaults : mapped;
    }

    private boolean isPublicActiveProduct(Product p) {
        Boolean active = readBooleanField(p, "getIsActive", "isActive");
        return active == null || active;
    }

    private PublicProductCardDto toPublicProductCard(Product p) {
        String name = readStringField(p, "getName");
        String slug = readStringField(p, "getSlug");
        String imageUrl = readStringField(p, "getImageUrl", "getThumbnailUrl", "getMainImage");
        BigDecimal price = readDecimalField(p, "getPrice", "getSellingPrice");
        BigDecimal salePrice = readDecimalField(p, "getSalePrice", "getDiscountPrice");
        Boolean bestSeller = Boolean.TRUE.equals(readBooleanField(p, "getIsBestSeller", "isBestSeller"));
        Boolean newArrival = Boolean.TRUE.equals(readBooleanField(p, "getIsNew", "getIsNewArrival", "isNew"));
        Integer stock = readIntField(p, "getStockQuantity", "getStock");

        BigDecimal displayPrice = price != null ? price : BigDecimal.ZERO;
        BigDecimal originalPrice = null;
        boolean hasPromo = false;

        if (salePrice != null && salePrice.compareTo(BigDecimal.ZERO) > 0 && salePrice.compareTo(displayPrice) < 0) {
            originalPrice = displayPrice;
            displayPrice = salePrice;
            hasPromo = true;
        }

        String badge = null;
        if (hasPromo) badge = "Ưu đãi";
        else if (bestSeller) badge = "Bán chạy";
        else if (newArrival) badge = "Mới";

        String catName = "Hoa tươi thiết kế";
        if (p.getCategory() != null) {
            String cn = readStringField(p.getCategory(), "getName");
            if (cn != null) catName = cn;
        }

        return PublicProductCardDto.builder()
                .id(p.getId())
                .name(name != null ? name : "Bó hoa tươi Do Florist")
                .slug(slug != null ? slug : ("san-pham-" + p.getId()))
                .categoryName(catName)
                .imageUrl(imageUrl != null && !imageUrl.isBlank() ? imageUrl : "/img/bouquet-login.jpg")
                .price(displayPrice)
                .originalPrice(originalPrice)
                .badge(badge)
                .isBestSeller(bestSeller)
                .isNewArrival(newArrival)
                .hasPromo(hasPromo)
                .inStock(stock == null || stock > 0)
                .build();
    }

    private String sanitizeInternalLink(String rawLink) {
        if (rawLink == null || rawLink.isBlank()) return "/products";
        String trimmed = rawLink.trim();
        // Chặn tuyệt đối đường dẫn trỏ vào khu vực /admin hoặc external phishing
        if (!trimmed.startsWith("/") || trimmed.startsWith("/admin") || trimmed.startsWith("//")) {
            return "/products";
        }
        return trimmed;
    }

    private String resolveOccasionIcon(String name) {
        String lower = name.toLowerCase();
        if (lower.contains("sinh nhật")) return "BIRTHDAY";
        if (lower.contains("khai trương")) return "OPENING";
        if (lower.contains("kỷ niệm")) return "ANNIVERSARY";
        if (lower.contains("tang") || lower.contains("chia buồn")) return "SYMPATHY";
        if (lower.contains("tỏ tình") || lower.contains("tình yêu") || lower.contains("valentine")) return "LOVE";
        if (lower.contains("tết") || lower.contains("lễ")) return "HOLIDAY";
        return "OTHER";
    }

    private String getCurrentOperator() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User u) {
            return u.getFullName();
        }
        return auth != null ? auth.getName() : "Admin";
    }

    private String readStringField(Object target, String... getters) {
        for (String g : getters) {
            try {
                Method m = target.getClass().getMethod(g);
                Object val = m.invoke(target);
                if (val != null) return val.toString();
            } catch (Exception ignored) {}
        }
        return null;
    }

    private Boolean readBooleanField(Object target, String... getters) {
        for (String g : getters) {
            try {
                Method m = target.getClass().getMethod(g);
                Object val = m.invoke(target);
                if (val instanceof Boolean b) return b;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal readDecimalField(Object target, String... getters) {
        for (String g : getters) {
            try {
                Method m = target.getClass().getMethod(g);
                Object val = m.invoke(target);
                if (val instanceof BigDecimal bd) return bd;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private Integer readIntField(Object target, String... getters) {
        for (String g : getters) {
            try {
                Method m = target.getClass().getMethod(g);
                Object val = m.invoke(target);
                if (val instanceof Integer i) return i;
            } catch (Exception ignored) {}
        }
        return null;
    }
}