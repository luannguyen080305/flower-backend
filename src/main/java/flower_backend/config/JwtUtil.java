package flower_backend.config;

import flower_backend.entity.User;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Component
public class JwtUtil {

    // Khóa bí mật ký JWT (tối thiểu 32 ký tự)
    private static final String SECRET_KEY = "FlowerCornerSecretKey@2026SuperSecureJwtKey!";
    private static final long EXPIRATION_SECONDS = 7 * 24 * 60 * 60; // Token có hạn 7 ngày
    private final ObjectMapper objectMapper = new ObjectMapper();

    public String generateToken(User user) {
        try {
            String headerJson = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
            String headerB64 = base64UrlEncode(headerJson.getBytes(StandardCharsets.UTF_8));

            Map<String, Object> payload = new HashMap<>();
            payload.put("sub", user.getPhone());
            payload.put("userId", user.getId());
            payload.put("role", user.getRole().name());
            payload.put("exp", (System.currentTimeMillis() / 1000) + EXPIRATION_SECONDS);

            String payloadJson = objectMapper.writeValueAsString(payload);
            String payloadB64 = base64UrlEncode(payloadJson.getBytes(StandardCharsets.UTF_8));

            String dataToSign = headerB64 + "." + payloadB64;
            String signatureB64 = signHmacSha256(dataToSign);

            return dataToSign + "." + signatureB64;
        } catch (Exception e) {
            throw new RuntimeException("Lỗi khởi tạo JWT Token", e);
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> validateAndGetClaims(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;

            String expectedSig = signHmacSha256(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) {
                return null;
            }

            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, Map.class);

            long exp = ((Number) claims.get("exp")).longValue();
            if (exp < (System.currentTimeMillis() / 1000)) {
                return null; // Token hết hạn
            }
            return claims;
        } catch (Exception e) {
            return null;
        }
    }

    private String signHmacSha256(String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return base64UrlEncode(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    private String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}