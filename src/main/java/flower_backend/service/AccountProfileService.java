package flower_backend.service;

import flower_backend.dto.AccountProfileDtos.*;
import flower_backend.dto.OrderTrackingDtos.AccountOrderSummaryDto;
import flower_backend.dto.SpecialOccasionDtos.OccasionDashboardDto;
import flower_backend.dto.SpecialOccasionDtos.OccasionItemDto;
import flower_backend.entity.User;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountProfileService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_ADDRESSES_PER_USER = 20;

    private final JdbcTemplate jdbcTemplate;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OrderTrackingService orderTrackingService;
    private final SpecialOccasionService specialOccasionService;

    private volatile UserColumnMeta cachedUserCols;

    private record UserColumnMeta(
            String nameCol,
            String phoneCol,
            String passwordCol,
            String createdAtCol,
            String phoneVerifiedCol
    ) {}

    private record StoredAddressRow(
            Long id,
            String label,
            String recipientName,
            String recipientPhone,
            String province,
            String district,
            String ward,
            String addressLine,
            String note,
            boolean defaultAddress,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    // ==================== 1. TỔNG QUAN TÀI KHOẢN ====================

    @Transactional(readOnly = true)
    public AccountDashboardDto getDashboard() {
        User user = getAuthenticatedUser();
        ProfileDto profile = loadProfileDto(user.getId());
        List<AddressDto> addresses = loadAddressesByUser(user.getId());

        List<AccountOrderSummaryDto> orders = orderTrackingService.getMyOrders(null);
        int completedOrders = 0;
        int waitingApprovalOrders = 0;
        BigDecimal completedSpent = BigDecimal.ZERO;

        for (AccountOrderSummaryDto o : orders) {
            if ("COMPLETED".equals(o.getStatus())) {
                completedOrders++;
                if (o.getFinalAmount() != null) {
                    completedSpent = completedSpent.add(o.getFinalAmount());
                }
            } else if ("WAITING_APPROVAL".equals(o.getStatus())) {
                waitingApprovalOrders++;
            }
        }

        List<OccasionItemDto> occasionItems = List.of();
        int upcomingCount = 0;
        String occasionPromoLabel = null;
        try {
            OccasionDashboardDto occasionDashboard = specialOccasionService.getDashboard();
            if (occasionDashboard != null) {
                occasionItems = occasionDashboard.getOccasions() != null
                        ? occasionDashboard.getOccasions()
                        : List.of();
                upcomingCount = (int) occasionItems.stream()
                        .filter(OccasionItemDto::isUpcomingWithin7Days)
                        .count();
                occasionPromoLabel = occasionDashboard.getActivePromoLabel();
            }
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode() == HttpStatus.UNAUTHORIZED) throw ex;
            log.warn("Không tải được tóm tắt dịp đặc biệt cho userId={}: {}", user.getId(), ex.getReason());
        } catch (Exception ex) {
            log.warn("Không tải được tóm tắt dịp đặc biệt cho userId={}: {}", user.getId(), ex.getMessage());
        }

        MembershipDto membership = buildMembership(completedSpent, occasionPromoLabel);

        return AccountDashboardDto.builder()
                .profile(profile)
                .membership(membership)
                .addresses(addresses)
                .totalOrders(orders.size())
                .completedOrders(completedOrders)
                .waitingApprovalOrders(waitingApprovalOrders)
                .orders(orders)
                .totalOccasions(occasionItems.size())
                .upcomingOccasionsCount(upcomingCount)
                .activeOccasionPromoLabel(occasionPromoLabel)
                .occasions(occasionItems)
                .build();
    }

    // ==================== 2. HỒ SƠ & MẬT KHẨU ====================

    @Transactional
    public AccountActionResponse updateProfile(UpdateProfileRequest req) {
        User user = getAuthenticatedUser();
        UserColumnMeta meta = getUserColumns();

        String fullName = req.getFullName() != null ? req.getFullName().trim() : "";
        if (fullName.length() < 2 || fullName.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Họ và tên phải từ 2 đến 120 ký tự.");
        }

        String rawPhone = req.getPhone() != null ? req.getPhone().trim() : "";
        String normalizedPhone = null;
        if (!rawPhone.isEmpty()) {
            normalizedPhone = normalizeAndValidatePhone(rawPhone);
            if (meta.phoneCol() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Bảng users chưa có cột số điện thoại để lưu thông tin này.");
            }
        }

        List<String> setClauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (meta.nameCol() != null) {
            setClauses.add(meta.nameCol() + " = ?");
            params.add(fullName);
        } else {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Không tìm thấy cột họ tên trong bảng users.");
        }

        if (meta.phoneCol() != null) {
            setClauses.add(meta.phoneCol() + " = ?");
            params.add(normalizedPhone);
        }

        params.add(user.getId());
        String sql = "UPDATE users SET " + String.join(", ", setClauses) + " WHERE id = ?";
        jdbcTemplate.update(sql, params.toArray());

        ProfileDto updated = loadProfileDto(user.getId());
        return AccountActionResponse.builder()
                .message("Đã cập nhật thông tin cá nhân thành công.")
                .profile(updated)
                .build();
    }

    @Transactional
    public AccountActionResponse changePassword(ChangePasswordRequest req) {
        User user = getAuthenticatedUser();
        UserColumnMeta meta = getUserColumns();

        if (meta.passwordCol() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Hệ thống chưa hỗ trợ đổi mật khẩu cho loại tài khoản này.");
        }

        String currentPassword = req.getCurrentPassword();
        String newPassword = req.getNewPassword();
        String confirmPassword = req.getConfirmPassword();

        if (!Objects.equals(newPassword, confirmPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mật khẩu xác nhận không khớp với mật khẩu mới.");
        }
        if (Objects.equals(currentPassword, newPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        String storedHash = jdbcTemplate.query(
                "SELECT " + meta.passwordCol() + " FROM users WHERE id = ? LIMIT 1",
                rs -> rs.next() ? rs.getString(1) : null,
                user.getId()
        );

        if (storedHash == null || storedHash.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Tài khoản này chưa thiết lập mật khẩu đăng nhập.");
        }

        if (!passwordEncoder.matches(currentPassword, storedHash)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mật khẩu hiện tại không chính xác.");
        }

        String encodedNew = passwordEncoder.encode(newPassword);
        jdbcTemplate.update(
                "UPDATE users SET " + meta.passwordCol() + " = ? WHERE id = ?",
                encodedNew,
                user.getId()
        );

        return AccountActionResponse.builder()
                .message("Đổi mật khẩu thành công.")
                .profile(loadProfileDto(user.getId()))
                .build();
    }

    // ==================== 3. SỔ ĐỊA CHỈ GIAO HÀNG ====================

    @Transactional(readOnly = true)
    public List<AddressDto> getMyAddresses() {
        User user = getAuthenticatedUser();
        return loadAddressesByUser(user.getId());
    }

    @Transactional
    public AddressDto createAddress(AddressUpsertRequest req) {
        User user = getAuthenticatedUser();
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_addresses WHERE user_id = ?",
                Integer.class,
                user.getId()
        );
        int existingCount = count != null ? count : 0;
        if (existingCount >= MAX_ADDRESSES_PER_USER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Bạn chỉ có thể lưu tối đa " + MAX_ADDRESSES_PER_USER + " địa chỉ giao hàng.");
        }

        String phone = normalizeAndValidatePhone(req.getRecipientPhone());
        boolean makeDefault = existingCount == 0 || Boolean.TRUE.equals(req.getDefaultAddress());
        LocalDateTime now = LocalDateTime.now(VN_ZONE);

        if (makeDefault) {
            jdbcTemplate.update("UPDATE user_addresses SET is_default = 0 WHERE user_id = ?", user.getId());
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO user_addresses
                        (user_id, label, recipient_name, recipient_phone, province, district, ward,
                         address_line, note, is_default, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, user.getId());
            ps.setString(2, trimToNull(req.getLabel()));
            ps.setString(3, req.getRecipientName().trim());
            ps.setString(4, phone);
            ps.setString(5, trimToNull(req.getProvince()));
            ps.setString(6, trimToNull(req.getDistrict()));
            ps.setString(7, trimToNull(req.getWard()));
            ps.setString(8, req.getAddressLine().trim());
            ps.setString(9, trimToNull(req.getNote()));
            ps.setInt(10, makeDefault ? 1 : 0);
            ps.setTimestamp(11, Timestamp.valueOf(now));
            ps.setTimestamp(12, Timestamp.valueOf(now));
            return ps;
        }, keyHolder);

        Long id = Objects.requireNonNull(keyHolder.getKey()).longValue();
        return toAddressDto(findAddressOwnedByUser(id, user.getId()));
    }

    @Transactional
    public AddressDto updateAddress(Long id, AddressUpsertRequest req) {
        User user = getAuthenticatedUser();
        StoredAddressRow current = findAddressOwnedByUser(id, user.getId());
        String phone = normalizeAndValidatePhone(req.getRecipientPhone());
        boolean makeDefault = req.getDefaultAddress() != null
                ? req.getDefaultAddress()
                : current.defaultAddress();

        if (makeDefault) {
            jdbcTemplate.update("UPDATE user_addresses SET is_default = 0 WHERE user_id = ?", user.getId());
        }

        jdbcTemplate.update(
                """
                UPDATE user_addresses
                SET label = ?,
                    recipient_name = ?,
                    recipient_phone = ?,
                    province = ?,
                    district = ?,
                    ward = ?,
                    address_line = ?,
                    note = ?,
                    is_default = ?,
                    updated_at = ?
                WHERE id = ? AND user_id = ?
                """,
                trimToNull(req.getLabel()),
                req.getRecipientName().trim(),
                phone,
                trimToNull(req.getProvince()),
                trimToNull(req.getDistrict()),
                trimToNull(req.getWard()),
                req.getAddressLine().trim(),
                trimToNull(req.getNote()),
                makeDefault ? 1 : 0,
                Timestamp.valueOf(LocalDateTime.now(VN_ZONE)),
                id,
                user.getId()
        );

        ensureAtLeastOneDefault(user.getId());
        return toAddressDto(findAddressOwnedByUser(id, user.getId()));
    }

    @Transactional
    public AddressDto setDefaultAddress(Long id) {
        User user = getAuthenticatedUser();
        findAddressOwnedByUser(id, user.getId());

        jdbcTemplate.update("UPDATE user_addresses SET is_default = 0 WHERE user_id = ?", user.getId());
        jdbcTemplate.update(
                "UPDATE user_addresses SET is_default = 1, updated_at = ? WHERE id = ? AND user_id = ?",
                Timestamp.valueOf(LocalDateTime.now(VN_ZONE)),
                id,
                user.getId()
        );

        return toAddressDto(findAddressOwnedByUser(id, user.getId()));
    }

    @Transactional
    public AccountActionResponse deleteAddress(Long id) {
        User user = getAuthenticatedUser();
        StoredAddressRow current = findAddressOwnedByUser(id, user.getId());
        jdbcTemplate.update("DELETE FROM user_addresses WHERE id = ? AND user_id = ?", id, user.getId());

        if (current.defaultAddress()) {
            ensureAtLeastOneDefault(user.getId());
        }

        return AccountActionResponse.builder()
                .message("Đã xóa địa chỉ giao hàng.")
                .build();
    }

    // ==================== HELPERS ====================

    private ProfileDto loadProfileDto(Long userId) {
        UserColumnMeta meta = getUserColumns();
        String nameExpr = meta.nameCol() != null ? meta.nameCol() : "NULL";
        String phoneExpr = meta.phoneCol() != null ? meta.phoneCol() : "NULL";
        String pwdExpr = meta.passwordCol() != null ? meta.passwordCol() : "NULL";
        String createdExpr = meta.createdAtCol() != null ? meta.createdAtCol() : "NULL";
        String verifiedExpr = meta.phoneVerifiedCol() != null ? meta.phoneVerifiedCol() : "0";

        String sql = String.format(
                "SELECT id, %s AS full_name, email, %s AS phone, role, %s AS pwd_hash, %s AS created_at, %s AS phone_verified FROM users WHERE id = ? LIMIT 1",
                nameExpr, phoneExpr, pwdExpr, createdExpr, verifiedExpr
        );

        List<ProfileDto> rows = jdbcTemplate.query(sql, (rs, rowNum) -> {
            String pwd = rs.getString("pwd_hash");
            Timestamp cr = rs.getTimestamp("created_at");
            int verifiedInt = 0;
            try {
                verifiedInt = rs.getInt("phone_verified");
            } catch (Exception ignored) {}
            return ProfileDto.builder()
                    .id(rs.getLong("id"))
                    .fullName(rs.getString("full_name"))
                    .email(rs.getString("email"))
                    .phone(rs.getString("phone"))
                    .role(rs.getString("role"))
                    .hasPassword(pwd != null && !pwd.isBlank())
                    .phoneVerified(verifiedInt == 1)
                    .createdAt(cr != null ? cr.toLocalDateTime() : null)
                    .build();
        }, userId);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản.");
        }
        return rows.get(0);
    }

    private MembershipDto buildMembership(BigDecimal totalSpent, String occasionPromoLabel) {
        List<TierRuleDto> tiers = loadMembershipTiers();
        TierRuleDto current = tiers.get(0);
        TierRuleDto next = null;

        for (TierRuleDto tier : tiers) {
            if (totalSpent.compareTo(tier.getMinSpent()) >= 0) {
                current = tier;
            } else {
                next = tier;
                break;
            }
        }

        int progressPercent = 100;
        BigDecimal amountToNext = BigDecimal.ZERO;
        if (next != null) {
            amountToNext = next.getMinSpent().subtract(totalSpent).max(BigDecimal.ZERO);
            BigDecimal span = next.getMinSpent().subtract(current.getMinSpent());
            if (span.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal earnedInSpan = totalSpent.subtract(current.getMinSpent()).max(BigDecimal.ZERO);
                progressPercent = earnedInSpan
                        .multiply(BigDecimal.valueOf(100))
                        .divide(span, 0, RoundingMode.HALF_UP)
                        .min(BigDecimal.valueOf(100))
                        .intValue();
            }
        }

        List<MemberPerkDto> promos = new ArrayList<>();
        if (current.getDiscountPercent() > 0) {
            promos.add(MemberPerkDto.builder()
                    .source("TIER")
                    .title("Ưu đãi hạng " + current.getName() + ": giảm " + current.getDiscountPercent() + "%")
                    .description(current.getBenefitsText())
                    .build());
        } else {
            promos.add(MemberPerkDto.builder()
                    .source("TIER")
                    .title("Quyền lợi hạng " + current.getName())
                    .description(current.getBenefitsText())
                    .build());
        }
        if (occasionPromoLabel != null && !occasionPromoLabel.isBlank()) {
            promos.add(MemberPerkDto.builder()
                    .source("OCCASION")
                    .title("Ưu đãi nhắc lịch dịp đặc biệt")
                    .description(occasionPromoLabel)
                    .build());
        }

        return MembershipDto.builder()
                .tierCode(current.getCode())
                .tierName(current.getName())
                .totalSpent(totalSpent)
                .discountPercent(current.getDiscountPercent())
                .freeShipThreshold(current.getFreeShipThreshold())
                .benefitsText(current.getBenefitsText())
                .nextTierCode(next != null ? next.getCode() : null)
                .nextTierName(next != null ? next.getName() : null)
                .nextTierMinSpent(next != null ? next.getMinSpent() : null)
                .amountToNextTier(amountToNext)
                .progressPercent(progressPercent)
                .activePromos(promos)
                .allTiers(tiers)
                .build();
    }

    private List<TierRuleDto> loadMembershipTiers() {
        try {
            List<TierRuleDto> rows = jdbcTemplate.query(
                    """
                    SELECT code, name, min_spent, discount_percent, free_ship_threshold, benefits_text
                    FROM membership_tiers
                    ORDER BY min_spent ASC, sort_order ASC
                    """,
                    (rs, rowNum) -> TierRuleDto.builder()
                            .code(rs.getString("code"))
                            .name(rs.getString("name"))
                            .minSpent(rs.getBigDecimal("min_spent") != null ? rs.getBigDecimal("min_spent") : BigDecimal.ZERO)
                            .discountPercent(rs.getInt("discount_percent"))
                            .freeShipThreshold(rs.getBigDecimal("free_ship_threshold"))
                            .benefitsText(rs.getString("benefits_text"))
                            .build()
            );
            if (!rows.isEmpty()) return rows;
        } catch (Exception e) {
            log.warn("Chưa có bảng membership_tiers, dùng cấu hình hạng mặc định: {}", e.getMessage());
        }

        return List.of(
                TierRuleDto.builder().code("MEMBER").name("Thành viên").minSpent(BigDecimal.ZERO).discountPercent(0)
                        .benefitsText("Lưu địa chỉ giao hàng, theo dõi đơn và nhận nhắc lịch dịp đặc biệt.").build(),
                TierRuleDto.builder().code("SILVER").name("Bạc").minSpent(new BigDecimal("2000000")).discountPercent(5)
                        .freeShipThreshold(new BigDecimal("600000")).benefitsText("Giảm 5% đơn hoa, ưu tiên xác nhận ảnh thành phẩm.").build(),
                TierRuleDto.builder().code("GOLD").name("Vàng").minSpent(new BigDecimal("5000000")).discountPercent(8)
                        .freeShipThreshold(new BigDecimal("500000")).benefitsText("Giảm 8% đơn hoa, hỗ trợ thiệp chúc mừng theo yêu cầu.").build(),
                TierRuleDto.builder().code("VIP").name("Kim cương").minSpent(new BigDecimal("10000000")).discountPercent(12)
                        .freeShipThreshold(BigDecimal.ZERO).benefitsText("Giảm 12% đơn hoa, miễn phí giao nội thành và tư vấn hoa riêng.").build()
        );
    }

    private List<AddressDto> loadAddressesByUser(Long userId) {
        return jdbcTemplate.query(
                """
                SELECT id, label, recipient_name, recipient_phone, province, district, ward,
                       address_line, note, is_default, created_at, updated_at
                FROM user_addresses
                WHERE user_id = ?
                ORDER BY is_default DESC, updated_at DESC, id DESC
                """,
                this::mapAddressRow,
                userId
        ).stream().map(this::toAddressDto).toList();
    }

    private StoredAddressRow findAddressOwnedByUser(Long id, Long userId) {
        List<StoredAddressRow> rows = jdbcTemplate.query(
                """
                SELECT id, label, recipient_name, recipient_phone, province, district, ward,
                       address_line, note, is_default, created_at, updated_at
                FROM user_addresses
                WHERE id = ? AND user_id = ?
                LIMIT 1
                """,
                this::mapAddressRow,
                id,
                userId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy địa chỉ thuộc tài khoản của bạn.");
        }
        return rows.get(0);
    }

    private void ensureAtLeastOneDefault(Long userId) {
        Integer defaultCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_addresses WHERE user_id = ? AND is_default = 1",
                Integer.class,
                userId
        );
        if (defaultCount != null && defaultCount > 0) return;

        List<Long> latestIds = jdbcTemplate.query(
                "SELECT id FROM user_addresses WHERE user_id = ? ORDER BY updated_at DESC, id DESC LIMIT 1",
                (rs, rowNum) -> rs.getLong(1),
                userId
        );
        if (!latestIds.isEmpty()) {
            jdbcTemplate.update(
                    "UPDATE user_addresses SET is_default = 1 WHERE id = ? AND user_id = ?",
                    latestIds.get(0),
                    userId
            );
        }
    }

    private StoredAddressRow mapAddressRow(ResultSet rs, int rowNum) throws java.sql.SQLException {
        Timestamp cr = rs.getTimestamp("created_at");
        Timestamp up = rs.getTimestamp("updated_at");
        return new StoredAddressRow(
                rs.getLong("id"),
                rs.getString("label"),
                rs.getString("recipient_name"),
                rs.getString("recipient_phone"),
                rs.getString("province"),
                rs.getString("district"),
                rs.getString("ward"),
                rs.getString("address_line"),
                rs.getString("note"),
                rs.getInt("is_default") == 1,
                cr != null ? cr.toLocalDateTime() : null,
                up != null ? up.toLocalDateTime() : null
        );
    }

    private AddressDto toAddressDto(StoredAddressRow r) {
        String fullAddress = Stream.of(r.addressLine(), r.ward(), r.district(), r.province())
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(", "));
        return AddressDto.builder()
                .id(r.id())
                .label(r.label())
                .recipientName(r.recipientName())
                .recipientPhone(r.recipientPhone())
                .province(r.province())
                .district(r.district())
                .ward(r.ward())
                .addressLine(r.addressLine())
                .fullAddress(fullAddress)
                .note(r.note())
                .defaultAddress(r.defaultAddress())
                .createdAt(r.createdAt())
                .updatedAt(r.updatedAt())
                .build();
    }

    private UserColumnMeta getUserColumns() {
        UserColumnMeta meta = cachedUserCols;
        if (meta != null) return meta;
        synchronized (this) {
            if (cachedUserCols != null) return cachedUserCols;
            Set<String> cols = new HashSet<>();
            DataSource ds = jdbcTemplate.getDataSource();
            if (ds != null) {
                try (Connection con = ds.getConnection();
                     ResultSet rs = con.getMetaData().getColumns(con.getCatalog(), null, "users", null)) {
                    while (rs.next()) {
                        cols.add(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                    }
                } catch (Exception e) {
                    log.warn("Không đọc được metadata bảng users: {}", e.getMessage());
                }
            }
            UserColumnMeta discovered = new UserColumnMeta(
                    firstPresent(cols, "full_name", "fullname", "name"),
                    firstPresent(cols, "phone", "phone_number", "mobile"),
                    firstPresent(cols, "password", "password_hash"),
                    firstPresent(cols, "created_at", "created_date"),
                    firstPresent(cols, "phone_verified", "is_phone_verified")
            );
            cachedUserCols = discovered;
            return discovered;
        }
    }

    private String firstPresent(Set<String> cols, String... candidates) {
        for (String c : candidates) {
            if (cols.contains(c)) return c;
        }
        return null;
    }

    private User getAuthenticatedUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để truy cập trang tài khoản.");
        }

        Object principal = auth.getPrincipal();
        if (principal instanceof User principalUser && principalUser.getId() != null) {
            return userRepository.findById(principalUser.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
        }
        if (principal instanceof Number idNumber) {
            return userRepository.findById(idNumber.longValue())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
        }

        String lookup = (principal instanceof UserDetails ud ? ud.getUsername() : auth.getName());
        lookup = lookup != null ? lookup.trim() : "";

        if (!lookup.isEmpty()) {
            Optional<User> byEmail = userRepository.findByEmail(lookup);
            if (byEmail.isPresent()) return byEmail.get();

            Optional<User> byLowerEmail = userRepository.findByEmail(lookup.toLowerCase(Locale.ROOT));
            if (byLowerEmail.isPresent()) return byLowerEmail.get();

            if (lookup.matches("[1-9]\\d*")) {
                try {
                    Optional<User> byId = userRepository.findById(Long.parseLong(lookup));
                    if (byId.isPresent()) return byId.get();
                } catch (NumberFormatException ignored) {}
            }

            String normalizedPhone = normalizePhoneRaw(lookup);
            String phoneCol = getUserColumns().phoneCol();
            try {
                String sql = (phoneCol != null && !normalizedPhone.isBlank())
                        ? "SELECT id FROM users WHERE LOWER(email) = LOWER(?) OR REPLACE(REPLACE(" + phoneCol + ", ' ', ''), '-', '') = ? LIMIT 1"
                        : "SELECT id FROM users WHERE LOWER(email) = LOWER(?) LIMIT 1";
                List<Long> ids = (phoneCol != null && !normalizedPhone.isBlank())
                        ? jdbcTemplate.query(sql, (rs, rowNum) -> rs.getLong(1), lookup, normalizedPhone)
                        : jdbcTemplate.query(sql, (rs, rowNum) -> rs.getLong(1), lookup);
                if (!ids.isEmpty()) {
                    return userRepository.findById(ids.get(0))
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
                }
            } catch (Exception e) {
                log.warn("Không tra được user theo email/phone với lookup='{}': {}", lookup, e.getMessage());
            }
        }

        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản.");
    }

    private String normalizeAndValidatePhone(String raw) {
        String normalized = normalizePhoneRaw(raw);
        if (!normalized.matches("^0\\d{9,10}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Số điện thoại không hợp lệ (cần 10–11 chữ số, bắt đầu bằng 0 hoặc +84).");
        }
        return normalized;
    }

    private String normalizePhoneRaw(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("[\\s\\u00A0\\u200B.\\-()]", "");
        if (cleaned.startsWith("+84")) {
            String rest = cleaned.substring(3);
            return rest.startsWith("0") ? rest : "0" + rest;
        }
        if (cleaned.startsWith("84") && (cleaned.length() == 11 || cleaned.length() == 12)) {
            String rest = cleaned.substring(2);
            return rest.startsWith("0") ? rest : "0" + rest;
        }
        return cleaned;
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}