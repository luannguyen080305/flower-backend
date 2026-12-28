package flower_backend.service;

import flower_backend.dto.SpecialOccasionDtos.*;
import flower_backend.entity.User;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class SpecialOccasionService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<String> VALID_TYPES = Set.of("BIRTHDAY", "ANNIVERSARY", "OPENING", "OTHER");
    private static final String PURPOSE_NOTICE =
            "Thông tin ngày đặc biệt chỉ được sử dụng để gửi nhắc lịch mua hoa và mã ưu đãi kèm theo đúng như bạn đã chọn. Bạn có thể tắt thông báo hoặc xóa toàn bộ dữ liệu bất kỳ lúc nào.";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final char[] CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    private final JdbcTemplate jdbcTemplate;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    private record OccasionRow(
            Long id,
            Long userId,
            String occasionType,
            String recipientName,
            String title,
            LocalDate eventDate,
            boolean repeatYearly,
            int remindDaysBefore,
            String note,
            boolean notifyEnabled,
            LocalDate lastRemindedForDate,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    private record PreferenceRow(
            Long userId,
            boolean globalNotifyEnabled,
            LocalDateTime consentAcceptedAt,
            LocalDateTime unsubscribedAt,
            String unsubscribeToken
    ) {}

    private record PromoCampaignRow(
            String name,
            String codePrefix,
            boolean generatePersonalCode,
            String discountLabel
    ) {}

    // ==================== 1. DASHBOARD & CRUD ====================

    @Transactional(readOnly = true)
    public OccasionDashboardDto getDashboard() {
        User user = getAuthenticatedUser();
        LocalDate today = LocalDate.now(VN_ZONE);

        PreferenceRow pref = findPreferenceRow(user.getId()).orElse(null);
        OccasionPreferenceDto prefDto = OccasionPreferenceDto.builder()
                .globalNotifyEnabled(pref == null || pref.globalNotifyEnabled())
                .consentAccepted(pref != null && pref.consentAcceptedAt() != null)
                .consentAcceptedAt(pref != null ? pref.consentAcceptedAt() : null)
                .unsubscribedAt(pref != null ? pref.unsubscribedAt() : null)
                .purposeNotice(PURPOSE_NOTICE)
                .build();

        List<OccasionItemDto> items = loadOccasionsByUser(user.getId()).stream()
                .map(r -> toItemDto(r, today))
                .sorted(Comparator
                        .comparingInt((OccasionItemDto dto) -> dto.getDaysUntil() < 0 ? 1 : 0)
                        .thenComparingLong(OccasionItemDto::getDaysUntil))
                .toList();

        List<ReminderLogDto> history = loadReminderLogsByUser(user.getId());
        Optional<PromoCampaignRow> activeCampaign = findActivePromoCampaign("ALL", today);

        int upcomingSoon = (int) items.stream().filter(OccasionItemDto::isUpcomingWithin7Days).count();

        return OccasionDashboardDto.builder()
                .preferences(prefDto)
                .totalOccasions(items.size())
                .upcomingSoonCount(upcomingSoon)
                .totalRemindersSent(history.size())
                .hasActivePromoCampaign(activeCampaign.isPresent())
                .activePromoLabel(activeCampaign.map(PromoCampaignRow::discountLabel).orElse(null))
                .occasions(items)
                .reminderHistory(history)
                .build();
    }

    @Transactional
    public OccasionItemDto createOccasion(OccasionUpsertRequest req) {
        User user = getAuthenticatedUser();
        String type = normalizeType(req.getOccasionType());
        boolean notifyEnabled = req.getNotifyEnabled() == null || req.getNotifyEnabled();
        boolean repeatYearly = req.getRepeatYearly() != null
                ? req.getRepeatYearly()
                : ("BIRTHDAY".equals(type) || "ANNIVERSARY".equals(type));
        int remindDaysBefore = req.getRemindDaysBefore() != null ? req.getRemindDaysBefore() : 3;

        // Ghi nhận đồng ý mục đích sử dụng dữ liệu
        PreferenceRow existingPref = findPreferenceRow(user.getId()).orElse(null);
        if (existingPref == null) {
            if (Boolean.FALSE.equals(req.getConsentAccepted())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Vui lòng xác nhận đồng ý sử dụng thông tin ngày đặc biệt cho mục đích nhắc lịch mua hoa.");
            }
            ensurePreferenceRow(user.getId(), true);
        }

        String recipientName = req.getRecipientName().trim();
        String title = trimToNull(req.getTitle());
        String note = trimToNull(req.getNote());
        LocalDateTime now = LocalDateTime.now(VN_ZONE);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO special_occasions
                        (user_id, occasion_type, recipient_name, title, event_date,
                         repeat_yearly, remind_days_before, note, notify_enabled, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, user.getId());
            ps.setString(2, type);
            ps.setString(3, recipientName);
            ps.setString(4, title);
            ps.setDate(5, java.sql.Date.valueOf(req.getEventDate()));
            ps.setInt(6, repeatYearly ? 1 : 0);
            ps.setInt(7, remindDaysBefore);
            ps.setString(8, note);
            ps.setInt(9, notifyEnabled ? 1 : 0);
            ps.setTimestamp(10, Timestamp.valueOf(now));
            ps.setTimestamp(11, Timestamp.valueOf(now));
            return ps;
        }, keyHolder);

        Long id = Objects.requireNonNull(keyHolder.getKey()).longValue();
        OccasionRow saved = findOccasionOwnedByUser(id, user.getId());
        return toItemDto(saved, LocalDate.now(VN_ZONE));
    }

    @Transactional
    public OccasionItemDto updateOccasion(Long id, OccasionUpsertRequest req) {
        User user = getAuthenticatedUser();
        OccasionRow current = findOccasionOwnedByUser(id, user.getId());

        String type = normalizeType(req.getOccasionType());
        boolean repeatYearly = req.getRepeatYearly() != null ? req.getRepeatYearly() : current.repeatYearly();
        int remindDaysBefore = req.getRemindDaysBefore() != null ? req.getRemindDaysBefore() : current.remindDaysBefore();
        boolean notifyEnabled = req.getNotifyEnabled() != null ? req.getNotifyEnabled() : current.notifyEnabled();

        // Nếu đổi ngày diễn ra hoặc đổi chu kỳ lặp thì reset mốc đã nhắc để lịch mới vẫn được nhắc đúng
        boolean dateChanged = !Objects.equals(current.eventDate(), req.getEventDate())
                || current.repeatYearly() != repeatYearly;
        LocalDate nextLastReminded = dateChanged ? null : current.lastRemindedForDate();

        jdbcTemplate.update(
                """
                UPDATE special_occasions
                SET occasion_type = ?,
                    recipient_name = ?,
                    title = ?,
                    event_date = ?,
                    repeat_yearly = ?,
                    remind_days_before = ?,
                    note = ?,
                    notify_enabled = ?,
                    last_reminded_for_date = ?,
                    updated_at = ?
                WHERE id = ? AND user_id = ?
                """,
                type,
                req.getRecipientName().trim(),
                trimToNull(req.getTitle()),
                java.sql.Date.valueOf(req.getEventDate()),
                repeatYearly ? 1 : 0,
                remindDaysBefore,
                trimToNull(req.getNote()),
                notifyEnabled ? 1 : 0,
                nextLastReminded != null ? java.sql.Date.valueOf(nextLastReminded) : null,
                Timestamp.valueOf(LocalDateTime.now(VN_ZONE)),
                id,
                user.getId()
        );

        OccasionRow updated = findOccasionOwnedByUser(id, user.getId());
        return toItemDto(updated, LocalDate.now(VN_ZONE));
    }

    @Transactional
    public OccasionItemDto toggleOccasionNotify(Long id) {
        User user = getAuthenticatedUser();
        OccasionRow current = findOccasionOwnedByUser(id, user.getId());
        boolean nextState = !current.notifyEnabled();

        jdbcTemplate.update(
                "UPDATE special_occasions SET notify_enabled = ?, updated_at = ? WHERE id = ? AND user_id = ?",
                nextState ? 1 : 0,
                Timestamp.valueOf(LocalDateTime.now(VN_ZONE)),
                id,
                user.getId()
        );

        return toItemDto(findOccasionOwnedByUser(id, user.getId()), LocalDate.now(VN_ZONE));
    }

    @Transactional
    public ActionMessageDto deleteOccasion(Long id) {
        User user = getAuthenticatedUser();
        findOccasionOwnedByUser(id, user.getId());

        // Xóa luôn lịch sử nhắc gắn với dịp này để đảm bảo quyền xóa dữ liệu lịch
        jdbcTemplate.update("DELETE FROM occasion_reminder_logs WHERE occasion_id = ? AND user_id = ?", id, user.getId());
        jdbcTemplate.update("DELETE FROM special_occasions WHERE id = ? AND user_id = ?", id, user.getId());

        return ActionMessageDto.builder()
                .message("Đã xóa ngày nhắc và lịch sử nhắc liên quan.")
                .build();
    }

    // ==================== 2. KIỂM SOÁT QUYỀN RIÊNG TƯ & HỦY NHẬN THÔNG BÁO ====================

    @Transactional
    public OccasionPreferenceDto updatePreferences(PreferenceUpdateRequest req) {
        User user = getAuthenticatedUser();
        boolean enable = Boolean.TRUE.equals(req.getGlobalNotifyEnabled());
        PreferenceRow pref = ensurePreferenceRow(user.getId(), enable);
        LocalDateTime now = LocalDateTime.now(VN_ZONE);

        jdbcTemplate.update(
                """
                UPDATE user_occasion_preferences
                SET global_notify_enabled = ?,
                    unsubscribed_at = ?,
                    updated_at = ?
                WHERE user_id = ?
                """,
                enable ? 1 : 0,
                enable ? null : Timestamp.valueOf(now),
                Timestamp.valueOf(now),
                user.getId()
        );

        return OccasionPreferenceDto.builder()
                .globalNotifyEnabled(enable)
                .consentAccepted(true)
                .consentAcceptedAt(pref.consentAcceptedAt())
                .unsubscribedAt(enable ? null : now)
                .purposeNotice(PURPOSE_NOTICE)
                .build();
    }

    @Transactional
    public ActionMessageDto deleteAllMyOccasionData(DeleteAllDataRequest req) {
        if (!Boolean.TRUE.equals(req.getConfirmDelete())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng xác nhận trước khi xóa toàn bộ dữ liệu sổ nhắc lịch.");
        }
        User user = getAuthenticatedUser();
        jdbcTemplate.update("DELETE FROM occasion_reminder_logs WHERE user_id = ?", user.getId());
        jdbcTemplate.update("DELETE FROM special_occasions WHERE user_id = ?", user.getId());
        jdbcTemplate.update("DELETE FROM user_occasion_preferences WHERE user_id = ?", user.getId());

        return ActionMessageDto.builder()
                .message("Đã xóa toàn bộ ngày đặc biệt, lịch sử nhắc và thông tin đăng ký nhận thông báo của bạn.")
                .build();
    }

    @Transactional
    public ActionMessageDto unsubscribeByToken(String tokenRaw) {
        String token = tokenRaw != null ? tokenRaw.trim() : "";
        if (token.length() < 16) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã hủy nhận thông báo không hợp lệ.");
        }
        LocalDateTime now = LocalDateTime.now(VN_ZONE);
        int updated = jdbcTemplate.update(
                """
                UPDATE user_occasion_preferences
                SET global_notify_enabled = 0, unsubscribed_at = ?, updated_at = ?
                WHERE unsubscribe_token = ?
                """,
                Timestamp.valueOf(now),
                Timestamp.valueOf(now),
                token
        );
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Liên kết hủy nhận thông báo không tồn tại hoặc dữ liệu đã được xóa.");
        }
        return ActionMessageDto.builder()
                .message("Bạn đã hủy nhận thông báo nhắc lịch dịp đặc biệt thành công. Bạn có thể bật lại bất kỳ lúc nào trong Sổ nhắc lịch.")
                .build();
    }

    // ==================== 3. GỬI THỬ & JOB TỰ ĐỘNG NHẮC TRƯỚC 3 NGÀY ====================

    @Transactional
    public ActionMessageDto sendTestReminder(Long id) {
        User user = getAuthenticatedUser();
        OccasionRow occasion = findOccasionOwnedByUser(id, user.getId());
        PreferenceRow pref = ensurePreferenceRow(user.getId(), true);

        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate nextDate = nextOccurrenceDate(occasion.eventDate(), occasion.repeatYearly(), today);
        ReminderLogDto logDto = dispatchReminder(occasion, user, pref, nextDate, today, true);

        return ActionMessageDto.builder()
                .message("SENT".equals(logDto.getStatus())
                        ? "Đã gửi email nhắc thử kèm ưu đãi (nếu có) đến " + user.getEmail() + "."
                        : "Đã ghi nhận nhắc thử vào lịch sử (máy chủ chưa cấu hình SMTP gửi email).")
                .log(logDto)
                .build();
    }

    // Chạy hằng ngày lúc 08:00 sáng (giờ Việt Nam)
    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void processDailyReminders() {
        LocalDate today = LocalDate.now(VN_ZONE);
        List<OccasionRow> activeRows = jdbcTemplate.query(
                """
                SELECT o.*
                FROM special_occasions o
                LEFT JOIN user_occasion_preferences p ON p.user_id = o.user_id
                WHERE o.notify_enabled = 1
                  AND COALESCE(p.global_notify_enabled, 1) = 1
                """,
                this::mapOccasionRow
        );

        for (OccasionRow row : activeRows) {
            LocalDate nextDate = nextOccurrenceDate(row.eventDate(), row.repeatYearly(), today);
            if (nextDate.isBefore(today)) continue;

            long daysUntil = ChronoUnit.DAYS.between(today, nextDate);
            if (daysUntil < 0 || daysUntil > row.remindDaysBefore()) continue;
            if (row.lastRemindedForDate() != null && row.lastRemindedForDate().equals(nextDate)) continue;

            Optional<User> userOpt = userRepository.findById(row.userId());
            if (userOpt.isEmpty()) continue;

            PreferenceRow pref = ensurePreferenceRow(row.userId(), true);
            dispatchReminder(row, userOpt.get(), pref, nextDate, today, false);

            jdbcTemplate.update(
                    "UPDATE special_occasions SET last_reminded_for_date = ?, updated_at = ? WHERE id = ?",
                    java.sql.Date.valueOf(nextDate),
                    Timestamp.valueOf(LocalDateTime.now(VN_ZONE)),
                    row.id()
            );
        }
    }

    private ReminderLogDto dispatchReminder(
            OccasionRow occasion,
            User user,
            PreferenceRow pref,
            LocalDate targetEventDate,
            LocalDate today,
            boolean isTest
    ) {
        Optional<PromoCampaignRow> campaignOpt = findActivePromoCampaign(occasion.occasionType(), today);
        String promoCode = null;
        String promoDesc = null;

        if (campaignOpt.isPresent()) {
            PromoCampaignRow camp = campaignOpt.get();
            promoCode = camp.generatePersonalCode()
                    ? camp.codePrefix().toUpperCase(Locale.ROOT) + "-" + randomAlphaNum(6)
                    : camp.codePrefix().toUpperCase(Locale.ROOT);
            promoDesc = camp.discountLabel();
        }

        long daysLeft = ChronoUnit.DAYS.between(today, targetEventDate);
        String typeLabel = toTypeLabel(occasion.occasionType());
        String timingText = daysLeft == 0
                ? "diễn ra hôm nay"
                : daysLeft > 0
                ? "còn " + daysLeft + " ngày nữa"
                : "đã qua";

        StringBuilder msg = new StringBuilder();
        if (isTest) msg.append("[Nhắc thử] ");
        msg.append("Dịp ").append(typeLabel).append(" của ").append(occasion.recipientName())
                .append(" (").append(targetEventDate.format(DATE_FMT)).append(" - ").append(timingText).append(").");
        if (occasion.note() != null) {
            msg.append(" Ghi chú: ").append(occasion.note()).append(".");
        }
        if (promoCode != null) {
            msg.append(" Mã ưu đãi: ").append(promoCode).append(" (").append(promoDesc).append(").");
        }

        String channel = "IN_APP";
        String status = isTest ? "TEST_SENT" : "IN_APP_ONLY";

        if (mailSender != null && user.getEmail() != null && !user.getEmail().isBlank()) {
            try {
                String unsubUrl = frontendUrl.replaceAll("/+$", "") + "/occasions/unsubscribe?token=" + pref.unsubscribeToken();
                SimpleMailMessage mail = new SimpleMailMessage();
                mail.setTo(user.getEmail().trim());
                mail.setSubject((isTest ? "[Thử nghiệm] " : "") + "[Do Florist] Nhắc dịp " + typeLabel + " - " + occasion.recipientName());
                mail.setText(
                        "Xin chào " + (user.getFullName() != null ? user.getFullName() : "Quý khách") + ",\n\n"
                                + "Do Florist nhắc bạn sắp đến dịp " + typeLabel
                                + (occasion.title() != null ? " (" + occasion.title() + ")" : "")
                                + " của " + occasion.recipientName()
                                + " vào ngày " + targetEventDate.format(DATE_FMT) + " (" + timingText + ").\n"
                                + (occasion.note() != null ? "Ghi chú bạn đã lưu: " + occasion.note() + "\n" : "")
                                + (promoCode != null
                                ? "\nƯu đãi dành riêng cho dịp này: " + promoCode + " - " + promoDesc + "\n"
                                : "\n")
                                + "Đặt hoa sớm tại: " + frontendUrl.replaceAll("/+$", "") + "/products\n\n"
                                + "---\n"
                                + PURPOSE_NOTICE + "\n"
                                + "Hủy nhận thông báo nhanh: " + unsubUrl
                );
                mailSender.send(mail);
                channel = "EMAIL";
                status = "SENT";
            } catch (Exception e) {
                log.warn("Không gửi được email nhắc lịch cho occasionId={}: {}", occasion.id(), e.getMessage());
                channel = "EMAIL";
                status = "FAILED";
            }
        }

        LocalDateTime now = LocalDateTime.now(VN_ZONE);
        String finalChannel = channel;
        String finalStatus = status;
        String finalPromoCode = promoCode;
        String finalPromoDesc = promoDesc;
        String finalMsg = msg.length() > 500 ? msg.substring(0, 500) : msg.toString();

        KeyHolder kh = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO occasion_reminder_logs
                        (occasion_id, user_id, recipient_name, occasion_type, target_event_date,
                         channel, promo_code, promo_description, status, message, sent_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, occasion.id());
            ps.setLong(2, user.getId());
            ps.setString(3, occasion.recipientName());
            ps.setString(4, occasion.occasionType());
            ps.setDate(5, java.sql.Date.valueOf(targetEventDate));
            ps.setString(6, finalChannel);
            ps.setString(7, finalPromoCode);
            ps.setString(8, finalPromoDesc);
            ps.setString(9, finalStatus);
            ps.setString(10, finalMsg);
            ps.setTimestamp(11, Timestamp.valueOf(now));
            return ps;
        }, kh);

        Long logId = kh.getKey() != null ? kh.getKey().longValue() : null;
        return ReminderLogDto.builder()
                .id(logId)
                .occasionId(occasion.id())
                .recipientName(occasion.recipientName())
                .occasionType(occasion.occasionType())
                .occasionTypeLabel(typeLabel)
                .targetEventDate(targetEventDate)
                .channel(finalChannel)
                .promoCode(finalPromoCode)
                .promoDescription(finalPromoDesc)
                .status(finalStatus)
                .message(finalMsg)
                .sentAt(now)
                .build();
    }

    // ==================== HELPERS ====================

    private List<OccasionRow> loadOccasionsByUser(Long userId) {
        return jdbcTemplate.query(
                "SELECT * FROM special_occasions WHERE user_id = ? ORDER BY event_date ASC",
                this::mapOccasionRow,
                userId
        );
    }

    private OccasionRow findOccasionOwnedByUser(Long id, Long userId) {
        List<OccasionRow> rows = jdbcTemplate.query(
                "SELECT * FROM special_occasions WHERE id = ? AND user_id = ? LIMIT 1",
                this::mapOccasionRow,
                id,
                userId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ngày nhắc trong sổ của bạn.");
        }
        return rows.get(0);
    }

    private List<ReminderLogDto> loadReminderLogsByUser(Long userId) {
        return jdbcTemplate.query(
                """
                SELECT id, occasion_id, recipient_name, occasion_type, target_event_date,
                       channel, promo_code, promo_description, status, message, sent_at
                FROM occasion_reminder_logs
                WHERE user_id = ?
                ORDER BY sent_at DESC
                LIMIT 100
                """,
                (rs, rowNum) -> {
                    String type = rs.getString("occasion_type");
                    java.sql.Date target = rs.getDate("target_event_date");
                    Timestamp sent = rs.getTimestamp("sent_at");
                    return ReminderLogDto.builder()
                            .id(rs.getLong("id"))
                            .occasionId(rs.getObject("occasion_id") != null ? rs.getLong("occasion_id") : null)
                            .recipientName(rs.getString("recipient_name"))
                            .occasionType(type)
                            .occasionTypeLabel(toTypeLabel(type))
                            .targetEventDate(target != null ? target.toLocalDate() : null)
                            .channel(rs.getString("channel"))
                            .promoCode(rs.getString("promo_code"))
                            .promoDescription(rs.getString("promo_description"))
                            .status(rs.getString("status"))
                            .message(rs.getString("message"))
                            .sentAt(sent != null ? sent.toLocalDateTime() : null)
                            .build();
                },
                userId
        );
    }

    private Optional<PreferenceRow> findPreferenceRow(Long userId) {
        List<PreferenceRow> rows = jdbcTemplate.query(
                "SELECT user_id, global_notify_enabled, consent_accepted_at, unsubscribed_at, unsubscribe_token FROM user_occasion_preferences WHERE user_id = ? LIMIT 1",
                (rs, rowNum) -> {
                    Timestamp cAt = rs.getTimestamp("consent_accepted_at");
                    Timestamp uAt = rs.getTimestamp("unsubscribed_at");
                    return new PreferenceRow(
                            rs.getLong("user_id"),
                            rs.getInt("global_notify_enabled") == 1,
                            cAt != null ? cAt.toLocalDateTime() : null,
                            uAt != null ? uAt.toLocalDateTime() : null,
                            rs.getString("unsubscribe_token")
                    );
                },
                userId
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private PreferenceRow ensurePreferenceRow(Long userId, boolean defaultEnabled) {
        Optional<PreferenceRow> existing = findPreferenceRow(userId);
        if (existing.isPresent()) return existing.get();

        String token = generateHexToken();
        LocalDateTime now = LocalDateTime.now(VN_ZONE);
        jdbcTemplate.update(
                """
                INSERT INTO user_occasion_preferences
                    (user_id, global_notify_enabled, consent_accepted_at, unsubscribed_at, unsubscribe_token, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                userId,
                defaultEnabled ? 1 : 0,
                Timestamp.valueOf(now),
                defaultEnabled ? null : Timestamp.valueOf(now),
                token,
                Timestamp.valueOf(now)
        );
        return findPreferenceRow(userId).orElseThrow();
    }

    private Optional<PromoCampaignRow> findActivePromoCampaign(String occasionType, LocalDate today) {
        List<PromoCampaignRow> rows = jdbcTemplate.query(
                """
                SELECT name, code_prefix, generate_personal_code, discount_label
                FROM occasion_promo_campaigns
                WHERE is_active = 1
                  AND (occasion_type = 'ALL' OR occasion_type = ?)
                  AND (start_date IS NULL OR start_date <= ?)
                  AND (end_date IS NULL OR end_date >= ?)
                ORDER BY CASE WHEN occasion_type = ? THEN 0 ELSE 1 END, id DESC
                LIMIT 1
                """,
                (rs, rowNum) -> new PromoCampaignRow(
                        rs.getString("name"),
                        rs.getString("code_prefix"),
                        rs.getInt("generate_personal_code") == 1,
                        rs.getString("discount_label")
                ),
                occasionType,
                java.sql.Date.valueOf(today),
                java.sql.Date.valueOf(today),
                occasionType
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private OccasionRow mapOccasionRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        java.sql.Date ev = rs.getDate("event_date");
        java.sql.Date last = rs.getDate("last_reminded_for_date");
        Timestamp cr = rs.getTimestamp("created_at");
        Timestamp up = rs.getTimestamp("updated_at");
        return new OccasionRow(
                rs.getLong("id"),
                rs.getLong("user_id"),
                rs.getString("occasion_type"),
                rs.getString("recipient_name"),
                rs.getString("title"),
                ev != null ? ev.toLocalDate() : LocalDate.now(VN_ZONE),
                rs.getInt("repeat_yearly") == 1,
                rs.getInt("remind_days_before"),
                rs.getString("note"),
                rs.getInt("notify_enabled") == 1,
                last != null ? last.toLocalDate() : null,
                cr != null ? cr.toLocalDateTime() : null,
                up != null ? up.toLocalDateTime() : null
        );
    }

    private OccasionItemDto toItemDto(OccasionRow r, LocalDate today) {
        LocalDate nextDate = nextOccurrenceDate(r.eventDate(), r.repeatYearly(), today);
        long daysUntil = ChronoUnit.DAYS.between(today, nextDate);
        return OccasionItemDto.builder()
                .id(r.id())
                .occasionType(r.occasionType())
                .occasionTypeLabel(toTypeLabel(r.occasionType()))
                .recipientName(r.recipientName())
                .title(r.title())
                .eventDate(r.eventDate())
                .nextOccurrenceDate(nextDate)
                .daysUntil(daysUntil)
                .upcomingWithin7Days(daysUntil >= 0 && daysUntil <= 7)
                .repeatYearly(r.repeatYearly())
                .remindDaysBefore(r.remindDaysBefore())
                .note(r.note())
                .notifyEnabled(r.notifyEnabled())
                .lastRemindedForDate(r.lastRemindedForDate())
                .createdAt(r.createdAt())
                .updatedAt(r.updatedAt())
                .build();
    }

    private LocalDate nextOccurrenceDate(LocalDate baseDate, boolean repeatYearly, LocalDate today) {
        if (!repeatYearly) return baseDate;
        LocalDate candidate = resolveYearlyDate(baseDate, today.getYear());
        if (candidate.isBefore(today)) {
            candidate = resolveYearlyDate(baseDate, today.getYear() + 1);
        }
        return candidate;
    }

    private LocalDate resolveYearlyDate(LocalDate baseDate, int year) {
        int month = baseDate.getMonthValue();
        int maxDay = YearMonth.of(year, month).lengthOfMonth();
        return LocalDate.of(year, month, Math.min(baseDate.getDayOfMonth(), maxDay));
    }

    private String normalizeType(String raw) {
        String normalized = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_TYPES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Loại dịp phải là BIRTHDAY, ANNIVERSARY, OPENING hoặc OTHER.");
        }
        return normalized;
    }

    private String toTypeLabel(String type) {
        if (type == null) return "Dịp đặc biệt";
        return switch (type) {
            case "BIRTHDAY" -> "Sinh nhật";
            case "ANNIVERSARY" -> "Kỷ niệm";
            case "OPENING" -> "Khai trương";
            default -> "Dịp đặc biệt";
        };
    }

    private User getAuthenticatedUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để sử dụng Sổ nhắc lịch.");
        }

        Object principal = auth.getPrincipal();

        // 1. Nếu principal là entity User
        if (principal instanceof User principalUser && principalUser.getId() != null) {
            return userRepository.findById(principalUser.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
        }

        // 2. Lấy chuỗi subject (sub) từ JWT
        String lookup = (principal instanceof UserDetails ud ? ud.getUsername() : auth.getName());
        lookup = lookup != null ? lookup.trim() : "";

        if (!lookup.isEmpty()) {
            // Tìm theo email
            Optional<User> byEmail = userRepository.findByEmail(lookup);
            if (byEmail.isPresent()) return byEmail.get();

            Optional<User> byLowerEmail = userRepository.findByEmail(lookup.toLowerCase(Locale.ROOT));
            if (byLowerEmail.isPresent()) return byLowerEmail.get();

            // Tìm theo ID số (nếu không bắt đầu bằng 0)
            if (lookup.matches("[1-9]\\d*")) {
                try {
                    Optional<User> byId = userRepository.findById(Long.parseLong(lookup));
                    if (byId.isPresent()) return byId.get();
                } catch (NumberFormatException ignored) {}
            }

            // 3. Tìm thẳng bằng SQL theo cột phone hoặc email (phòng trường hợp JWT sub lưu SĐT)
            String normalizedPhone = lookup.replaceAll("[\\s.\\-()]", "");
            if (normalizedPhone.startsWith("+84")) {
                normalizedPhone = "0" + normalizedPhone.substring(3);
            }
            try {
                List<Long> ids = jdbcTemplate.query(
                        "SELECT id FROM users WHERE LOWER(email) = LOWER(?) OR REPLACE(phone, ' ', '') = ? LIMIT 1",
                        (rs, rowNum) -> rs.getLong(1),
                        lookup,
                        normalizedPhone
                );
                if (!ids.isEmpty()) {
                    return userRepository.findById(ids.get(0))
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
                }
            } catch (Exception e) {
                log.warn("Không tra được user theo email/phone với lookup='{}': {}", lookup, e.getMessage());
            }
        }

        log.warn("Không map được user từ SecurityContext | principalClass={} | authName={}",
                principal != null ? principal.getClass().getName() : "null",
                auth.getName());
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản.");
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }

    private String generateHexToken() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(48);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private String randomAlphaNum(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_CHARS[SECURE_RANDOM.nextInt(CODE_CHARS.length)]);
        }
        return sb.toString();
    }
}