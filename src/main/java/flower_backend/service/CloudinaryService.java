package flower_backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class CloudinaryService {

    private static final Pattern SECURE_URL_PATTERN =
            Pattern.compile("\"secure_url\"\\s*:\\s*\"([^\"]+)\"");

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    @Value("${app.cloudinary.cloud-name:}")
    private String cloudName;

    @Value("${app.cloudinary.api-key:}")
    private String apiKey;

    @Value("${app.cloudinary.api-secret:}")
    private String apiSecret;

    public boolean isConfigured() {
        return isNotBlank(cloudName) && isNotBlank(apiKey) && isNotBlank(apiSecret);
    }

    public String uploadImage(MultipartFile file, String folder) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File ảnh tải lên đang rỗng");
        }
        try {
            return uploadBytes(file.getBytes(), file.getOriginalFilename(), file.getContentType(), folder);
        } catch (IOException e) {
            throw new IllegalStateException("Không đọc được dữ liệu file ảnh để upload", e);
        }
    }

    public String uploadBytes(byte[] data, String fileName, String contentType, String folder) {
        if (!isConfigured()) {
            throw new IllegalStateException("Chưa cấu hình CLOUDINARY_CLOUD_NAME / API_KEY / API_SECRET");
        }
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("Dữ liệu ảnh tải lên đang rỗng");
        }

        try {
            long timestamp = System.currentTimeMillis() / 1000L;
            String cleanFolder = folder == null ? "" : folder.trim();
            String paramsToSign = cleanFolder.isEmpty()
                    ? "timestamp=" + timestamp
                    : "folder=" + cleanFolder + "&timestamp=" + timestamp;
            String signature = sha1Hex(paramsToSign + apiSecret.trim());

            String boundary = "----DoFloristBoundary" + UUID.randomUUID().toString().replace("-", "");
            byte[] body = buildMultipartBody(boundary, cleanFolder, timestamp, signature, data, fileName, contentType);

            String endpoint = "https://api.cloudinary.com/v1_1/" + cloudName.trim() + "/image/upload";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "Upload Cloudinary thất bại (" + response.statusCode() + "): " + response.body()
                );
            }

            Matcher matcher = SECURE_URL_PATTERN.matcher(response.body());
            if (!matcher.find()) {
                throw new IllegalStateException("Không đọc được secure_url từ Cloudinary: " + response.body());
            }
            return matcher.group(1).replace("\\/", "/");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Bị gián đoạn khi upload ảnh lên Cloudinary", e);
        } catch (IOException e) {
            throw new IllegalStateException("Lỗi mạng khi upload ảnh lên Cloudinary", e);
        }
    }

    private byte[] buildMultipartBody(String boundary, String folder, long timestamp,
                                      String signature, byte[] data, String fileName, String contentType) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        addFormField(out, boundary, "api_key", apiKey.trim());
        addFormField(out, boundary, "timestamp", String.valueOf(timestamp));
        addFormField(out, boundary, "signature", signature);
        if (!folder.isEmpty()) {
            addFormField(out, boundary, "folder", folder);
        }
        addFileField(out, boundary, "file", fileName, contentType, data);
        out.writeBytes(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private void addFormField(ByteArrayOutputStream out, String boundary, String name, String value) {
        String part = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n";
        out.writeBytes(part.getBytes(StandardCharsets.UTF_8));
    }

    private void addFileField(ByteArrayOutputStream out, String boundary, String fieldName,
                              String fileName, String contentType, byte[] data) {
        String safeFileName = !isNotBlank(fileName)
                ? "upload.jpg"
                : fileName.replaceAll("[\"\\r\\n]", "_");
        String safeContentType = !isNotBlank(contentType)
                ? "application/octet-stream"
                : contentType.replaceAll("[\\r\\n]", "");

        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\"" + safeFileName + "\"\r\n"
                + "Content-Type: " + safeContentType + "\r\n\r\n";
        out.writeBytes(header.getBytes(StandardCharsets.UTF_8));
        out.writeBytes(data);
        out.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private String sha1Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hashed = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Không tìm thấy thuật toán SHA-1", e);
        }
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}