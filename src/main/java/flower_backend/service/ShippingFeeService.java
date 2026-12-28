package flower_backend.service;

import flower_backend.dto.CheckoutDtos.ShippingFeeResponse;
import flower_backend.exception.CheckoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class ShippingFeeService {
    @Value("${app.checkout.store.lat:16.07}")
    private double storeLat;

    @Value("${app.checkout.store.lng:108.23}")
    private double storeLng;

    @Value("${app.checkout.store.max-radius-km:25}")
    private double maxRadiusKm;

    private static final BigDecimal FREE_SHIP_THRESHOLD = BigDecimal.valueOf(1_500_000);
    private static final Map<String, BigDecimal> DISTRICT_FEES = new LinkedHashMap<>();

    static {
        // Phí mặc định xuất phát từ 43 Phó Đức Chính, Sơn Trà, Đà Nẵng
        DISTRICT_FEES.put("Sơn Trà", BigDecimal.valueOf(20_000));
        DISTRICT_FEES.put("Hải Châu", BigDecimal.valueOf(25_000));
        DISTRICT_FEES.put("Ngũ Hành Sơn", BigDecimal.valueOf(25_000));
        DISTRICT_FEES.put("Thanh Khê", BigDecimal.valueOf(30_000));
        DISTRICT_FEES.put("Cẩm Lệ", BigDecimal.valueOf(35_000));
        DISTRICT_FEES.put("Liên Chiểu", BigDecimal.valueOf(45_000));
        DISTRICT_FEES.put("Hòa Vang", BigDecimal.valueOf(60_000));
    }

    public Map<String, BigDecimal> getDistrictFeeTable() {
        return DISTRICT_FEES;
    }

    public ShippingFeeResponse calculate(String district, Double lat, Double lng, BigDecimal subtotal) {
        if (district == null || !DISTRICT_FEES.containsKey(district.trim())) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST,
                    "Khu vực '" + district + "' hiện chưa nằm trong vùng giao hàng tại Đà Nẵng.");
        }
        String normalizedDistrict = district.trim();
        BigDecimal fee = DISTRICT_FEES.get(normalizedDistrict);
        Double distanceKm = null;
        String note = "Phí giao theo khu vực " + normalizedDistrict;

        if (lat != null && lng != null) {
            if (lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                throw new CheckoutException(HttpStatus.BAD_REQUEST, "Tọa độ bản đồ không hợp lệ.");
            }
            distanceKm = round2(haversineKm(storeLat, storeLng, lat, lng));
            if (distanceKm > maxRadiusKm) {
                throw new CheckoutException(HttpStatus.BAD_REQUEST,
                        "Điểm giao cách cửa hàng " + distanceKm + " km (vượt phạm vi giao tối đa " + (int) maxRadiusKm + " km).");
            }
            if (distanceKm <= 3.0) {
                fee = BigDecimal.valueOf(20_000);
            } else {
                long extraKm = (long) Math.ceil(distanceKm - 3.0);
                fee = BigDecimal.valueOf(20_000 + extraKm * 5_000L);
            }
            note = "Tính theo khoảng cách " + distanceKm + " km từ Do Florist (43 Phó Đức Chính, Sơn Trà)";
        }

        boolean freeShip = false;
        if (subtotal != null && subtotal.compareTo(FREE_SHIP_THRESHOLD) >= 0) {
            BigDecimal discount = fee.min(BigDecimal.valueOf(30_000));
            fee = fee.subtract(discount);
            if (fee.compareTo(BigDecimal.ZERO) == 0) {
                freeShip = true;
                note = "Miễn phí giao hàng cho đơn từ 1.500.000đ";
            } else {
                note = "Đã hỗ trợ giảm 30.000đ phí vận chuyển";
            }
        }

        return new ShippingFeeResponse(normalizedDistrict, fee, distanceKm, freeShip, note);
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}