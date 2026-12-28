package flower_backend.service;

import flower_backend.dto.CheckoutDtos.DeliverySlotResponse;
import flower_backend.entity.DeliverySlotUsage;
import flower_backend.exception.CheckoutException;
import flower_backend.repository.DeliverySlotUsageRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class DeliverySlotService {
    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public record SlotDef(String code, String label, LocalTime start, LocalTime end, boolean express) {}

    private static final List<SlotDef> SLOT_DEFS = List.of(
            new SlotDef("EXPRESS_90M", "Giao hỏa tốc trong 90 phút", LocalTime.of(8, 0), LocalTime.of(19, 30), true),
            new SlotDef("SLOT_08_10", "08:00 – 10:00", LocalTime.of(8, 0), LocalTime.of(10, 0), false),
            new SlotDef("SLOT_10_12", "10:00 – 12:00", LocalTime.of(10, 0), LocalTime.of(12, 0), false),
            new SlotDef("SLOT_12_14", "12:00 – 14:00", LocalTime.of(12, 0), LocalTime.of(14, 0), false),
            new SlotDef("SLOT_14_16", "14:00 – 16:00", LocalTime.of(14, 0), LocalTime.of(16, 0), false),
            new SlotDef("SLOT_16_18", "16:00 – 18:00", LocalTime.of(16, 0), LocalTime.of(18, 0), false),
            new SlotDef("SLOT_18_20", "18:00 – 20:00", LocalTime.of(18, 0), LocalTime.of(20, 0), false),
            new SlotDef("SLOT_20_21", "20:00 – 21:00", LocalTime.of(20, 0), LocalTime.of(21, 0), false)
    );

    private final DeliverySlotUsageRepository usageRepo;

    @Value("${app.checkout.slot.default-capacity:5}")
    private int defaultCapacity;
    @Value("${app.checkout.slot.express-capacity:3}")
    private int expressCapacity;

    public DeliverySlotService(DeliverySlotUsageRepository usageRepo) {
        this.usageRepo = usageRepo;
    }

    public SlotDef findDefinition(String slotCode) {
        return SLOT_DEFS.stream()
                .filter(s -> s.code().equals(slotCode))
                .findFirst()
                .orElseThrow(() -> new CheckoutException(HttpStatus.BAD_REQUEST, "Khung giờ giao hàng không hợp lệ."));
    }

    public List<DeliverySlotResponse> getSlotsForDate(LocalDate date) {
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalTime nowTime = LocalTime.now(VN_ZONE);

        if (date.isBefore(today)) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Không thể chọn ngày giao trong quá khứ.");
        }
        if (date.isAfter(today.plusDays(30))) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Cửa hàng chỉ nhận đặt lịch trước tối đa 30 ngày.");
        }

        Map<String, DeliverySlotUsage> usageMap = usageRepo.findByDeliveryDate(date).stream()
                .collect(Collectors.toMap(DeliverySlotUsage::getSlotCode, u -> u));

        List<DeliverySlotResponse> result = new ArrayList<>();
        for (SlotDef def : SLOT_DEFS) {
            DeliverySlotUsage usage = usageMap.get(def.code());
            int cap = usage != null ? usage.getMaxCapacity() : (def.express() ? expressCapacity : defaultCapacity);
            int booked = usage != null ? usage.getBookedCount() : 0;
            int remaining = Math.max(0, cap - booked);

            String reason = null;
            boolean available = true;

            if (def.express()) {
                if (!date.equals(today)) {
                    available = false;
                    reason = "Chỉ áp dụng cho ngày hôm nay";
                } else if (nowTime.isBefore(def.start()) || nowTime.isAfter(def.end())) {
                    available = false;
                    reason = "Ngoài giờ phục vụ hỏa tốc (08:00–19:30)";
                }
            } else if (date.equals(today) && nowTime.plusMinutes(45).isAfter(def.start())) {
                available = false;
                reason = "Đã sát/quá giờ nhận đơn cho khung này";
            }

            if (available && remaining <= 0) {
                available = false;
                reason = "Khung giờ đã quá tải";
            }

            result.add(new DeliverySlotResponse(def.code(), def.label(), def.express(), available, remaining, cap, reason));
        }
        return result;
    }

    @Transactional
    public SlotDef validateAndReserveSlot(LocalDate date, String slotCode) {
        SlotDef def = findDefinition(slotCode);
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalTime nowTime = LocalTime.now(VN_ZONE);

        if (date.isBefore(today) || date.isAfter(today.plusDays(30))) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Ngày giao hàng phải trong khoảng hôm nay đến 30 ngày tới.");
        }
        if (def.express()) {
            if (!date.equals(today)) {
                throw new CheckoutException(HttpStatus.BAD_REQUEST, "Giao hỏa tốc 90 phút chỉ áp dụng cho ngày hôm nay.");
            }
            if (nowTime.isBefore(def.start()) || nowTime.isAfter(def.end())) {
                throw new CheckoutException(HttpStatus.BAD_REQUEST, "Hiện ngoài khung giờ phục vụ hỏa tốc (08:00–19:30).");
            }
        } else if (date.equals(today) && nowTime.plusMinutes(45).isAfter(def.start())) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST,
                    "Khung giờ " + def.label() + " đã sát hoặc quá giờ phục vụ. Vui lòng chọn khung khác.");
        }

        int capacity = def.express() ? expressCapacity : defaultCapacity;
        usageRepo.initSlotIfMissing(date, def.code(), capacity);
        DeliverySlotUsage usage = usageRepo.findForUpdate(date, def.code())
                .orElseThrow(() -> new CheckoutException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể khóa khung giờ giao."));

        if (usage.getBookedCount() >= usage.getMaxCapacity()) {
            throw new CheckoutException(HttpStatus.CONFLICT,
                    "Khung giờ " + def.label() + " ngày " + date + " đã quá tải. Vui lòng chọn khung giờ khác.");
        }

        usage.setBookedCount(usage.getBookedCount() + 1);
        usageRepo.save(usage);
        return def;
    }
}