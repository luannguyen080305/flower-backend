package flower_backend.service;

import flower_backend.dto.CustomerCrmDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.MembershipTierLog.TierChangeType;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerCrmService {

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final MembershipTierConfigRepository tierConfigRepository;
    private final MembershipTierLogRepository tierLogRepository;
    private final CustomerCareNoteRepository careNoteRepository;
    private final CustomerVoucherUsageRepository voucherUsageRepository;
    private final VoucherRepository voucherRepository;
    private final PasswordEncoder passwordEncoder;

    // ==================== 1. DANH SÁCH KHÁCH HÀNG (CÓ TÀI KHOẢN + GUEST) ====================

    public List<CustomerSummaryDto> getCustomers(String keyword, String tierFilter, String accountTypeFilter) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";
        List<MembershipTierConfig> configs = tierConfigRepository.findAllByOrderByTierOrderAsc();
        List<Order> allOrders = orderRepository.findAll();

        List<User> registeredCustomers = userRepository.findAll().stream()
                .filter(u -> u.getRole() == User.Role.CUSTOMER)
                .toList();

        Set<String> registeredPhones = registeredCustomers.stream()
                .map(User::getPhone)
                .filter(p -> p != null && !p.isBlank())
                .map(this::normalizePhone)
                .collect(Collectors.toSet());

        List<CustomerSummaryDto> combined = new ArrayList<>();

        // 1. Nhóm khách hàng có tài khoản (tự động gộp cả đơn họ từng đặt bằng SĐT trước khi ĐK)
        for (User u : registeredCustomers) {
            combined.add(buildRegisteredSummary(u, allOrders, configs));
        }

        // 2. Nhóm khách đặt đơn nhanh không đăng ký tài khoản (user == null và SĐT chưa thuộc user nào)
        Map<String, List<Order>> guestOrdersByPhone = new LinkedHashMap<>();
        for (Order o : allOrders) {
            if (o.getUser() != null) continue;
            String normPhone = normalizePhone(o.getSenderPhone());
            if (!normPhone.isEmpty() && registeredPhones.contains(normPhone)) {
                continue;
            }
            String groupKey = !normPhone.isEmpty() ? normPhone : ("ORDER-" + o.getId());
            guestOrdersByPhone.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(o);
        }

        for (Map.Entry<String, List<Order>> entry : guestOrdersByPhone.entrySet()) {
            combined.add(buildGuestSummary(entry.getKey(), entry.getValue(), configs));
        }

        return combined.stream()
                .filter(dto -> kw.isEmpty()
                        || (dto.getFullName() != null && dto.getFullName().toLowerCase().contains(kw))
                        || (dto.getPhone() != null && dto.getPhone().toLowerCase().contains(kw))
                        || (dto.getEmail() != null && dto.getEmail().toLowerCase().contains(kw)))
                .filter(dto -> accountTypeFilter == null || accountTypeFilter.isBlank() || "ALL".equalsIgnoreCase(accountTypeFilter)
                        || dto.getCustomerType().equalsIgnoreCase(accountTypeFilter))
                .filter(dto -> tierFilter == null || tierFilter.isBlank() || "ALL".equalsIgnoreCase(tierFilter)
                        || dto.getMembershipTier().equalsIgnoreCase(tierFilter))
                .sorted(Comparator.comparing(CustomerSummaryDto::getValidTotalSpent).reversed())
                .toList();
    }

    // ==================== 2. CHI TIẾT HỒ SƠ KHÁCH HÀNG (THEO CUSTOMER KEY) ====================

    public CustomerDetailDto getCustomerDetailByKey(String customerKey) {
        List<MembershipTierConfig> configs = tierConfigRepository.findAllByOrderByTierOrderAsc();
        List<Order> allOrders = orderRepository.findAll();

        if (customerKey.startsWith("U-")) {
            Long userId = Long.parseLong(customerKey.substring(2));
            User user = getCustomerOrThrow(userId);
            CustomerSummaryDto profile = buildRegisteredSummary(user, allOrders, configs);

            List<Order> userOrders = allOrders.stream()
                    .filter(o -> isOrderBelongsToUser(o, user))
                    .sorted(Comparator.comparing(Order::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();

            List<CustomerCareNote> notes = new ArrayList<>(careNoteRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId));
            if (user.getPhone() != null && !user.getPhone().isBlank()) {
                for (CustomerCareNote pn : careNoteRepository.findByCustomerPhoneOrderByCreatedAtDescIdDesc(normalizePhone(user.getPhone()))) {
                    if (notes.stream().noneMatch(existing -> Objects.equals(existing.getId(), pn.getId()))) {
                        notes.add(pn);
                    }
                }
            }

            return CustomerDetailDto.builder()
                    .profile(profile)
                    .orders(mapOrderHistory(userOrders))
                    .voucherHistory(mapVoucherHistory(voucherUsageRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId)))
                    .tierLogs(mapTierLogs(tierLogRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId)))
                    .careNotes(mapCareNotes(notes))
                    .build();
        }

        if (customerKey.startsWith("G-")) {
            String phoneKey = customerKey.substring(2);
            List<Order> guestOrders = allOrders.stream()
                    .filter(o -> o.getUser() == null)
                    .filter(o -> {
                        String norm = normalizePhone(o.getSenderPhone());
                        String k = !norm.isEmpty() ? norm : ("ORDER-" + o.getId());
                        return k.equals(phoneKey);
                    })
                    .sorted(Comparator.comparing(Order::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();

            if (guestOrders.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ khách đặt nhanh.");
            }

            CustomerSummaryDto profile = buildGuestSummary(phoneKey, guestOrders, configs);
            List<CustomerCareNote> guestNotes = careNoteRepository.findByCustomerPhoneOrderByCreatedAtDescIdDesc(phoneKey);

            return CustomerDetailDto.builder()
                    .profile(profile)
                    .orders(mapOrderHistory(guestOrders))
                    .voucherHistory(List.of())
                    .tierLogs(List.of())
                    .careNotes(mapCareNotes(guestNotes))
                    .build();
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã định danh khách hàng không hợp lệ.");
    }

    // ==================== 3. GHI CHÚ CHĂM SÓC (CẢ THÀNH VIÊN & KHÁCH VÃNG LAI) ====================

    @Transactional
    public CareNoteDto addCareNoteByKey(String customerKey, AddCareNoteRequest req) {
        if (req.getNoteContent() == null || req.getNoteContent().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung ghi chú chăm sóc không được để trống.");
        }
        String operatorName = getCurrentOperatorName();
        String cleanTag = req.getTag() != null && !req.getTag().isBlank() ? req.getTag().trim() : "Chăm sóc chung";

        if (customerKey.startsWith("U-")) {
            Long userId = Long.parseLong(customerKey.substring(2));
            User user = getCustomerOrThrow(userId);
            CustomerCareNote saved = careNoteRepository.save(CustomerCareNote.builder()
                    .user(user)
                    .customerPhone(normalizePhone(user.getPhone()))
                    .tag(cleanTag)
                    .noteContent(req.getNoteContent().trim())
                    .createdByName(operatorName)
                    .createdAt(LocalDateTime.now())
                    .build());
            user.setCareNotes(saved.getNoteContent());
            userRepository.save(user);
            return toCareNoteDto(saved);
        }

        if (customerKey.startsWith("G-")) {
            String phoneKey = customerKey.substring(2);
            CustomerCareNote saved = careNoteRepository.save(CustomerCareNote.builder()
                    .user(null)
                    .customerPhone(phoneKey)
                    .tag(cleanTag)
                    .noteContent(req.getNoteContent().trim())
                    .createdByName(operatorName)
                    .createdAt(LocalDateTime.now())
                    .build());
            return toCareNoteDto(saved);
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã khách hàng không hợp lệ.");
    }

    // ==================== 4. CHUYỂN ĐỔI KHÁCH VÃNG LAI THÀNH TÀI KHOẢN THÀNH VIÊN ====================

    @Transactional
    public CustomerDetailDto convertGuestToMember(String phoneKey, ConvertGuestRequest req) {
        String cleanPhone = normalizePhone(phoneKey);
        if (cleanPhone.isEmpty() || cleanPhone.startsWith("ORDER-")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khách hàng chưa có số điện thoại hợp lệ để tạo tài khoản.");
        }

        List<Order> guestOrders = orderRepository.findAll().stream()
                .filter(o -> o.getUser() == null && cleanPhone.equals(normalizePhone(o.getSenderPhone())))
                .toList();

        if (guestOrders.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng của khách này.");
        }

        Order latestOrder = guestOrders.stream()
                .max(Comparator.comparing(Order::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(guestOrders.get(0));

        String fullName = (req.getFullName() != null && !req.getFullName().isBlank())
                ? req.getFullName().trim()
                : (latestOrder.getSenderName() != null ? latestOrder.getSenderName() : "Khách hàng " + cleanPhone);

        String email = (req.getEmail() != null && !req.getEmail().isBlank())
                ? req.getEmail().trim().toLowerCase()
                : ("khach." + cleanPhone + "@flowercorner.vn");

        if (userRepository.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email '" + email + "' đã được sử dụng bởi tài khoản khác.");
        }

        List<MembershipTierConfig> configs = tierConfigRepository.findAllByOrderByTierOrderAsc();
        BigDecimal validSpent = guestOrders.stream()
                .filter(this::isValidSpendOrder)
                .map(o -> o.getFinalAmount() != null ? o.getFinalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        MembershipTierConfig qualified = resolveQualifiedTier(validSpent, configs);
        String targetTierCode = qualified != null ? qualified.getTierCode() : "STANDARD";

        String resolvedAddress = (req.getAddress() != null && !req.getAddress().isBlank())
                ? req.getAddress().trim()
                : resolveOrderAddress(latestOrder);

//        User newUser = userRepository.save(User.builder()
//                .fullName(fullName)
//                .email(email)
//                .phone(cleanPhone)
//                .passwordHash(passwordEncoder.encode("Flower@" + cleanPhone.substring(Math.max(0, cleanPhone.length() - 4))))
//                .role(User.Role.CUSTOMER)
//                .membershipTier(User.MembershipTier.valueOf(targetTierCode))
//                .totalSpent(validSpent)
//                .address(resolvedAddress)
//                .isActive(true)
//                .build());
        User newUser = userRepository.save(User.builder()
                .fullName(fullName)
                .email(email)
                .phone(cleanPhone)
                .passwordHash(passwordEncoder.encode("Flower@" + cleanPhone.substring(Math.max(0, cleanPhone.length() - 4))))
                .role(User.Role.CUSTOMER)
                .membershipTier(User.MembershipTier.valueOf(targetTierCode))
                .totalSpent(validSpent)
                .address(resolvedAddress)
                .build());
        for (Order o : guestOrders) {
            o.setUser(newUser);
            orderRepository.save(o);
        }
        for (CustomerCareNote note : careNoteRepository.findByCustomerPhoneOrderByCreatedAtDescIdDesc(cleanPhone)) {
            note.setUser(newUser);
            careNoteRepository.save(note);
        }

        tierLogRepository.save(MembershipTierLog.builder()
                .user(newUser)
                .fromTier("GUEST")
                .toTier(targetTierCode)
                .validSpentSnapshot(validSpent)
                .changeType(TierChangeType.AUTO_UPGRADE)
                .reason("Chuyển đổi từ khách đặt không tài khoản sang thành viên & đồng bộ chi tiêu tích lũy")
                .changedByName(getCurrentOperatorName())
                .createdAt(LocalDateTime.now())
                .build());

        return getCustomerDetailByKey("U-" + newUser.getId());
    }

    // ==================== 5. CẬP NHẬT HỒ SƠ, ĐỒNG BỘ HẠNG, CẤP VOUCHER & CẤU HÌNH ====================

    @Transactional
    public CustomerSummaryDto updateCustomerProfile(Long userId, UpdateCustomerRequest req) {
        User user = getCustomerOrThrow(userId);
        if (req.getFullName() != null && !req.getFullName().isBlank()) user.setFullName(req.getFullName().trim());
        if (req.getPhone() != null && !req.getPhone().isBlank()) user.setPhone(req.getPhone().trim());
        user.setAddress(req.getAddress());
        if (req.getCareNotes() != null) user.setCareNotes(req.getCareNotes());
        userRepository.save(user);
        return buildRegisteredSummary(user, orderRepository.findAll(), tierConfigRepository.findAllByOrderByTierOrderAsc());
    }

    @Transactional
    public Map<String, Object> syncAndAutoUpgradeAllCustomers() {
        List<MembershipTierConfig> configs = tierConfigRepository.findAllByOrderByTierOrderAsc();
        List<Order> allOrders = orderRepository.findAll();
        String operatorName = getCurrentOperatorName();

        int upgradedCount = 0;
        List<User> customers = userRepository.findAll().stream()
                .filter(u -> u.getRole() == User.Role.CUSTOMER)
                .toList();

        for (User customer : customers) {
            BigDecimal validSpent = calculateValidSpent(customer, allOrders);
            customer.setTotalSpent(validSpent);

            MembershipTierConfig qualified = resolveQualifiedTier(validSpent, configs);
            String currentTier = customer.getMembershipTier() != null ? customer.getMembershipTier().name() : "STANDARD";

            if (qualified != null && getTierRank(qualified.getTierCode(), configs) > getTierRank(currentTier, configs)) {
                customer.setMembershipTier(User.MembershipTier.valueOf(qualified.getTierCode()));
                tierLogRepository.save(MembershipTierLog.builder()
                        .user(customer)
                        .fromTier(currentTier)
                        .toTier(qualified.getTierCode())
                        .validSpentSnapshot(validSpent)
                        .changeType(TierChangeType.AUTO_UPGRADE)
                        .reason("Tự động nâng hạng do đạt ngưỡng chi tiêu hợp lệ " + qualified.getMinValidSpent().toPlainString() + "đ")
                        .changedByName(operatorName)
                        .createdAt(LocalDateTime.now())
                        .build());
                upgradedCount++;
            }
            userRepository.save(customer);
        }

        return Map.of("totalCustomersChecked", customers.size(), "upgradedCount", upgradedCount);
    }

    @Transactional
    public TierLogDto adjustTierManually(Long userId, ManualTierChangeRequest req) {
        if (req.getTargetTier() == null || req.getTargetTier().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn hạng thành viên mới.");
        }
        if (req.getReason() == null || req.getReason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bắt buộc nhập lý do thay đổi hạng thành viên.");
        }

        User customer = getCustomerOrThrow(userId);
        User.MembershipTier newTierEnum;
        try {
            newTierEnum = User.MembershipTier.valueOf(req.getTargetTier().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hạng thành viên không hợp lệ.");
        }

        String oldTier = customer.getMembershipTier() != null ? customer.getMembershipTier().name() : "STANDARD";
        if (oldTier.equals(newTierEnum.name())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khách hàng đang ở hạng " + oldTier + ".");
        }

        BigDecimal validSpent = calculateValidSpent(customer, orderRepository.findAll());
        customer.setMembershipTier(newTierEnum);
        customer.setTotalSpent(validSpent);
        userRepository.save(customer);

        MembershipTierLog log = tierLogRepository.save(MembershipTierLog.builder()
                .user(customer)
                .fromTier(oldTier)
                .toTier(newTierEnum.name())
                .validSpentSnapshot(validSpent)
                .changeType(TierChangeType.MANUAL_ADJUST)
                .reason(req.getReason().trim())
                .changedByName(getCurrentOperatorName())
                .createdAt(LocalDateTime.now())
                .build());

        return toTierLogDto(log);
    }

    @Transactional
    public VoucherUsageDto issueNextOrderPerkVoucher(Long userId) {
        User customer = getCustomerOrThrow(userId);
        String tierCode = customer.getMembershipTier() != null ? customer.getMembershipTier().name() : "STANDARD";

        MembershipTierConfig cfg = tierConfigRepository.findByTierCodeIgnoreCase(tierCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chưa cấu hình chính sách cho hạng " + tierCode));

        if (cfg.getNextOrderDiscountAmount() == null || cfg.getNextOrderDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hạng " + cfg.getTierName() + " chưa có mức giảm giá voucher đơn tiếp theo.");
        }

        String voucherCode = tierCode + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        voucherRepository.save(Voucher.builder()
                .code(voucherCode)
                .discountType(Voucher.DiscountType.FIXED_AMOUNT)
                .discountValue(cfg.getNextOrderDiscountAmount())
                .minOrderValue(cfg.getMinOrderForPerk())
                .usageLimit(1)
                .usedCount(0)
                .expiredAt(LocalDateTime.now().plusDays(30))
                .isActive(true)
                .build());

        CustomerVoucherUsage record = voucherUsageRepository.save(CustomerVoucherUsage.builder()
                .user(customer)
                .voucherCode(voucherCode)
                .orderCode("Đơn tiếp theo (Hạn 30 ngày)")
                .discountAmount(cfg.getNextOrderDiscountAmount())
                .status("ISSUED_FOR_NEXT_ORDER")
                .createdAt(LocalDateTime.now())
                .build());

        return VoucherUsageDto.builder()
                .id(record.getId()).voucherCode(record.getVoucherCode()).orderCode(record.getOrderCode())
                .discountAmount(record.getDiscountAmount()).status(record.getStatus()).createdAt(record.getCreatedAt())
                .build();
    }

    public List<TierConfigDto> getTierConfigs() {
        return tierConfigRepository.findAllByOrderByTierOrderAsc().stream()
                .map(c -> TierConfigDto.builder()
                        .id(c.getId()).tierCode(c.getTierCode()).tierName(c.getTierName())
                        .tierOrder(c.getTierOrder()).minValidSpent(c.getMinValidSpent())
                        .nextOrderDiscountAmount(c.getNextOrderDiscountAmount()).minOrderForPerk(c.getMinOrderForPerk())
                        .freeShipping(c.getFreeShipping()).benefitsDescription(c.getBenefitsDescription())
                        .build())
                .toList();
    }

    @Transactional
    public TierConfigDto updateTierConfig(Long id, TierConfigDto req) {
        MembershipTierConfig cfg = tierConfigRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy cấu hình hạng."));

        if (req.getTierName() != null && !req.getTierName().isBlank()) cfg.setTierName(req.getTierName().trim());
        if (req.getMinValidSpent() != null && req.getMinValidSpent().compareTo(BigDecimal.ZERO) >= 0) cfg.setMinValidSpent(req.getMinValidSpent());
        if (req.getNextOrderDiscountAmount() != null && req.getNextOrderDiscountAmount().compareTo(BigDecimal.ZERO) >= 0) cfg.setNextOrderDiscountAmount(req.getNextOrderDiscountAmount());
        if (req.getMinOrderForPerk() != null && req.getMinOrderForPerk().compareTo(BigDecimal.ZERO) >= 0) cfg.setMinOrderForPerk(req.getMinOrderForPerk());
        if (req.getFreeShipping() != null) cfg.setFreeShipping(req.getFreeShipping());
        cfg.setBenefitsDescription(req.getBenefitsDescription());

        MembershipTierConfig saved = tierConfigRepository.save(cfg);
        return TierConfigDto.builder()
                .id(saved.getId()).tierCode(saved.getTierCode()).tierName(saved.getTierName())
                .tierOrder(saved.getTierOrder()).minValidSpent(saved.getMinValidSpent())
                .nextOrderDiscountAmount(saved.getNextOrderDiscountAmount()).minOrderForPerk(saved.getMinOrderForPerk())
                .freeShipping(saved.getFreeShipping()).benefitsDescription(saved.getBenefitsDescription())
                .build();
    }

    // ==================== BUILDERS & HELPERS ====================

    private CustomerSummaryDto buildRegisteredSummary(User user, List<Order> allOrders, List<MembershipTierConfig> configs) {
        List<Order> customerOrders = allOrders.stream()
                .filter(o -> isOrderBelongsToUser(o, user))
                .toList();

        int validCount = 0;
        int excludedCount = 0;
        BigDecimal validSpent = BigDecimal.ZERO;
        LocalDateTime lastPurchase = null;

        for (Order o : customerOrders) {
            if (isValidSpendOrder(o)) {
                validCount++;
                if (o.getFinalAmount() != null) validSpent = validSpent.add(o.getFinalAmount());
                if (o.getCreatedAt() != null && (lastPurchase == null || o.getCreatedAt().isAfter(lastPurchase))) {
                    lastPurchase = o.getCreatedAt();
                }
            } else {
                excludedCount++;
            }
        }

        String tierCode = user.getMembershipTier() != null ? user.getMembershipTier().name() : "STANDARD";
        MembershipTierConfig currentCfg = configs.stream()
                .filter(c -> c.getTierCode().equalsIgnoreCase(tierCode))
                .findFirst().orElse(null);
        MembershipTierConfig nextCfg = configs.stream()
                .filter(c -> currentCfg == null || c.getTierOrder() > currentCfg.getTierOrder())
                .findFirst().orElse(null);

        BigDecimal amountToNext = nextCfg != null
                ? nextCfg.getMinValidSpent().subtract(validSpent).max(BigDecimal.ZERO)
                : BigDecimal.ZERO;

        int voucherCount = voucherUsageRepository.findByUserIdOrderByCreatedAtDescIdDesc(user.getId()).size();

        return CustomerSummaryDto.builder()
                .customerKey("U-" + user.getId())
                .userId(user.getId())
                .customerType("REGISTERED")
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .email(user.getEmail())
                .address(user.getAddress())
                .membershipTier(tierCode)
                .tierName(currentCfg != null ? currentCfg.getTierName() : tierCode)
                .qualifiedTierName(currentCfg != null ? currentCfg.getTierName() : tierCode)
                .validOrderCount(validCount)
                .excludedOrderCount(excludedCount)
                .validTotalSpent(validSpent)
                .lastPurchaseAt(lastPurchase)
                .voucherCount(voucherCount)
                .latestCareNote(user.getCareNotes())
                .nextTierName(nextCfg != null ? nextCfg.getTierName() : "Đã đạt hạng cao nhất")
                .amountToNextTier(amountToNext)
                .nextOrderPerkAmount(currentCfg != null ? currentCfg.getNextOrderDiscountAmount() : BigDecimal.ZERO)
                .freeShippingPerk(currentCfg != null && Boolean.TRUE.equals(currentCfg.getFreeShipping()))
                .build();
    }

    private CustomerSummaryDto buildGuestSummary(String phoneKey, List<Order> guestOrders, List<MembershipTierConfig> configs) {
        Order latestOrder = guestOrders.stream()
                .max(Comparator.comparing(Order::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(guestOrders.get(0));

        int validCount = 0;
        int excludedCount = 0;
        BigDecimal validSpent = BigDecimal.ZERO;
        LocalDateTime lastPurchase = null;

        for (Order o : guestOrders) {
            if (isValidSpendOrder(o)) {
                validCount++;
                if (o.getFinalAmount() != null) validSpent = validSpent.add(o.getFinalAmount());
                if (o.getCreatedAt() != null && (lastPurchase == null || o.getCreatedAt().isAfter(lastPurchase))) {
                    lastPurchase = o.getCreatedAt();
                }
            } else {
                excludedCount++;
            }
        }

        MembershipTierConfig qualifiedCfg = resolveQualifiedTier(validSpent, configs);
        List<CustomerCareNote> notes = careNoteRepository.findByCustomerPhoneOrderByCreatedAtDescIdDesc(phoneKey);
        String latestNote = notes.isEmpty() ? null : notes.get(0).getNoteContent();

        return CustomerSummaryDto.builder()
                .customerKey("G-" + phoneKey)
                .userId(null)
                .customerType("GUEST")
                .fullName(latestOrder.getSenderName() != null ? latestOrder.getSenderName() : "Khách vãng lai")
                .phone(latestOrder.getSenderPhone() != null ? latestOrder.getSenderPhone() : phoneKey)
                .email("Chưa đăng ký tài khoản")
                .address(resolveOrderAddress(latestOrder))
                .membershipTier("GUEST")
                .tierName("Khách không tài khoản")
                .qualifiedTierName(qualifiedCfg != null ? qualifiedCfg.getTierName() : "Thành viên Thường")
                .validOrderCount(validCount)
                .excludedOrderCount(excludedCount)
                .validTotalSpent(validSpent)
                .lastPurchaseAt(lastPurchase)
                .voucherCount(0)
                .latestCareNote(latestNote)
                .nextTierName(qualifiedCfg != null ? qualifiedCfg.getTierName() : "Thành viên Thường")
                .amountToNextTier(BigDecimal.ZERO)
                .nextOrderPerkAmount(BigDecimal.ZERO)
                .freeShippingPerk(false)
                .build();
    }

    private List<CustomerOrderHistoryDto> mapOrderHistory(List<Order> orders) {
        return orders.stream().map(o -> {
            boolean valid = isValidSpendOrder(o);
            String itemsSummary = o.getItems() == null ? "" : o.getItems().stream()
                    .map(it -> (it.getProduct() != null ? it.getProduct().getName() : "Sản phẩm hoa") + " x" + it.getQuantity())
                    .collect(Collectors.joining(", "));
            return CustomerOrderHistoryDto.builder()
                    .orderId(o.getId())
                    .orderCode(o.getOrderCode())
                    .status(o.getStatus() != null ? o.getStatus().name() : "PENDING")
                    .paymentStatus(o.getPaymentStatus() != null ? o.getPaymentStatus().name() : "UNPAID")
                    .finalAmount(o.getFinalAmount() != null ? o.getFinalAmount() : BigDecimal.ZERO)
                    .discountAmount(o.getDiscountAmount() != null ? o.getDiscountAmount() : BigDecimal.ZERO)
                    .countedAsValidSpend(valid)
                    .itemsSummary(itemsSummary)
                    .createdAt(o.getCreatedAt())
                    .build();
        }).toList();
    }

    private List<VoucherUsageDto> mapVoucherHistory(List<CustomerVoucherUsage> list) {
        return list.stream().map(v -> VoucherUsageDto.builder()
                .id(v.getId()).voucherCode(v.getVoucherCode()).orderCode(v.getOrderCode())
                .discountAmount(v.getDiscountAmount()).status(v.getStatus()).createdAt(v.getCreatedAt())
                .build()).toList();
    }

    private List<TierLogDto> mapTierLogs(List<MembershipTierLog> list) {
        return list.stream().map(this::toTierLogDto).toList();
    }

    private TierLogDto toTierLogDto(MembershipTierLog l) {
        return TierLogDto.builder()
                .id(l.getId()).fromTier(l.getFromTier()).toTier(l.getToTier())
                .validSpentSnapshot(l.getValidSpentSnapshot()).changeType(l.getChangeType().name())
                .reason(l.getReason()).changedByName(l.getChangedByName()).createdAt(l.getCreatedAt())
                .build();
    }

    private List<CareNoteDto> mapCareNotes(List<CustomerCareNote> list) {
        return list.stream().map(this::toCareNoteDto).toList();
    }

    private CareNoteDto toCareNoteDto(CustomerCareNote n) {
        return CareNoteDto.builder()
                .id(n.getId())
                .tag(n.getTag())
                .noteContent(n.getNoteContent())
                .createdByName(n.getCreatedByName())
                .createdAt(n.getCreatedAt())
                .build();
    }

    private String resolveOrderAddress(Order o) {
        if (o == null) return null;
        for (String methodName : List.of("getShippingAddress", "getDeliveryAddress", "getReceiverAddress", "getAddress")) {
            try {
                Object val = o.getClass().getMethod(methodName).invoke(o);
                if (val != null && !val.toString().isBlank()) {
                    return val.toString();
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private String normalizePhone(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[^0-9]", "");
    }

    private boolean isOrderBelongsToUser(Order o, User u) {
        if (o.getUser() != null && Objects.equals(o.getUser().getId(), u.getId())) return true;
        String uPhone = normalizePhone(u.getPhone());
        String oPhone = normalizePhone(o.getSenderPhone());
        return !uPhone.isEmpty() && uPhone.equals(oPhone);
    }

    private boolean isValidSpendOrder(Order o) {
        if (o.getStatus() == null || o.getPaymentStatus() == null) return false;
        return "COMPLETED".equalsIgnoreCase(o.getStatus().name()) && "PAID".equalsIgnoreCase(o.getPaymentStatus().name());
    }

    private BigDecimal calculateValidSpent(User user, List<Order> allOrders) {
        return allOrders.stream()
                .filter(o -> isOrderBelongsToUser(o, user))
                .filter(this::isValidSpendOrder)
                .map(o -> o.getFinalAmount() != null ? o.getFinalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private MembershipTierConfig resolveQualifiedTier(BigDecimal validSpent, List<MembershipTierConfig> configs) {
        MembershipTierConfig best = null;
        for (MembershipTierConfig cfg : configs) {
            if (validSpent.compareTo(cfg.getMinValidSpent()) >= 0) best = cfg;
        }
        return best;
    }

    private int getTierRank(String tierCode, List<MembershipTierConfig> configs) {
        return configs.stream()
                .filter(c -> c.getTierCode().equalsIgnoreCase(tierCode))
                .map(MembershipTierConfig::getTierOrder)
                .findFirst().orElse(0);
    }

    private User getCustomerOrThrow(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ khách hàng #" + id));
        if (user.getRole() != User.Role.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tài khoản này không phải là hồ sơ khách hàng.");
        }
        return user;
    }

    private String getCurrentOperatorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return "Hệ thống";
        if (auth.getPrincipal() instanceof User u) return u.getFullName();
        return userRepository.findByEmail(auth.getName()).map(User::getFullName).orElse("Quản trị viên");
    }
}