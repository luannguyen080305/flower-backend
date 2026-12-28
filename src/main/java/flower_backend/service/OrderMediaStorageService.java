package flower_backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

@Service
public class OrderMediaStorageService {

    private static final long MAX_FILE_BYTES = 10L * 1024L * 1024L; // 10 MB
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final Path rootDir;
    private final byte[] signSecretBytes;
    private final long ttlSeconds;

    public OrderMediaStorageService(
            @Value("${app.private-media.dir:./private-uploads/orders}") String storageDir,
            @Value("${app.media-sign.secret:doflorist-change-this-secret-key-2026-hmac-sha256-min-32chars}") String signSecret,
            @Value("${app.media-sign.ttl-seconds:900}") long ttlSeconds
    ) {
        this.rootDir = Paths.get(storageDir).toAbsolutePath().normalize();
        this.signSecretBytes = signSecret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = Math.max(60L, ttlSeconds);
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException e) {
            throw new IllegalStateException("Không thể tạo thư mục lưu ảnh riêng tư: " + this.rootDir, e);
        }
    }

    public record StoredFile(String storageKey, String originalFilename, String contentType, long fileSize) {}
    public record SignedMediaLink(String url, LocalDateTime expiresAt) {}

    public StoredFile storeImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn file ảnh để tải lên.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dung lượng ảnh tối đa là 10 MB.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc dữ liệu file ảnh.");
        }

        String detectedType = detectImageTypeByMagicBytes(bytes);
        if (detectedType == null || !ALLOWED_TYPES.contains(detectedType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ chấp nhận ảnh thật định dạng JPG, PNG hoặc WebP.");
        }

        String ext = switch (detectedType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };

        String storageKey = UUID.randomUUID().toString().replace("-", "") + ext;
        Path target = resolveSafePath(storageKey);

        try {
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu file ảnh vào kho riêng tư.");
        }

        String originalName = file.getOriginalFilename();
        if (originalName != null && originalName.length() > 250) {
            originalName = originalName.substring(originalName.length() - 250);
        }

        return new StoredFile(storageKey, originalName, detectedType, bytes.length);
    }

    public byte[] loadBytes(String storageKey) {
        Path path = resolveSafePath(storageKey);
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File ảnh không còn tồn tại.");
        }
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc file ảnh.");
        }
    }

    public SignedMediaLink createSignedLink(Long mediaId, Long orderId) {
        long expEpoch = Instant.now().getEpochSecond() + ttlSeconds;
        String sig = computeSignature(mediaId, orderId, expEpoch);
        String url = "/api/storefront/orders/media/" + mediaId
                + "?orderId=" + orderId
                + "&exp=" + expEpoch
                + "&sig=" + sig;
        LocalDateTime expiresAt = LocalDateTime.ofInstant(Instant.ofEpochSecond(expEpoch), ZoneId.systemDefault());
        return new SignedMediaLink(url, expiresAt);
    }

    public void verifySignedLink(Long mediaId, Long orderId, long expEpoch, String providedSig) {
        if (providedSig == null || providedSig.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Thiếu chữ ký xác thực ảnh.");
        }
        long nowEpoch = Instant.now().getEpochSecond();
        if (expEpoch < nowEpoch) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Link ảnh đã hết hạn. Vui lòng làm mới trang để lấy link mới.");
        }
        String expectedSig = computeSignature(mediaId, orderId, expEpoch);
        boolean ok = MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                providedSig.getBytes(StandardCharsets.UTF_8)
        );
        if (!ok) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Link ảnh không hợp lệ hoặc đã bị thay đổi.");
        }
    }

    public String extensionFor(String contentType) {
        if ("image/png".equals(contentType)) return ".png";
        if ("image/webp".equals(contentType)) return ".webp";
        return ".jpg";
    }

    private String computeSignature(Long mediaId, Long orderId, long expEpoch) {
        String payload = mediaId + ":" + orderId + ":" + expEpoch;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signSecretBytes, "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Không thể ký URL ảnh", e);
        }
    }

    private Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.contains("..") || storageKey.contains("/") || storageKey.contains("\\")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên file nội bộ không hợp lệ.");
        }
        Path resolved = rootDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Từ chối truy cập đường dẫn không hợp lệ.");
        }
        return resolved;
    }

    private String detectImageTypeByMagicBytes(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}