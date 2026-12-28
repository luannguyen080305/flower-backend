package flower_backend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ImageUploadOptimizationService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5MB
    private static final int MAX_DIMENSION_PX = 1600;
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp"
    );

    private final CloudinaryService cloudinaryService;

    public String storeAndOptimizeImage(MultipartFile file, String subFolder) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn tệp hình ảnh.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dung lượng ảnh vượt quá giới hạn 5MB.");
        }

        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase() : "";
        if (!ALLOWED_MIME_TYPES.contains(contentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ chấp nhận ảnh định dạng JPG, PNG hoặc WEBP.");
        }

        try {
            BufferedImage original = ImageIO.read(file.getInputStream());
            if (original == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp hình ảnh không hợp lệ hoặc bị hỏng.");
            }

            // Thu nhỏ kích thước nếu chiều rộng/cao vượt quá 1600px để tối ưu băng thông
            BufferedImage resized = resizeIfNeeded(original, MAX_DIMENSION_PX);

            // Chuyển sang nền RGB sáng để nén JPEG mượt mà
            BufferedImage rgbImage = new BufferedImage(resized.getWidth(), resized.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g2d = rgbImage.createGraphics();
            g2d.setColor(new Color(245, 239, 227));
            g2d.fillRect(0, 0, resized.getWidth(), resized.getHeight());
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.drawImage(resized, 0, 0, null);
            g2d.dispose();

            String safeFolder = (subFolder == null ? "" : subFolder).replaceAll("[^a-zA-Z0-9_-]", "");
            if (safeFolder.isEmpty()) {
                safeFolder = "storefront";
            }
            String fileName = UUID.randomUUID() + ".jpg";

            // Nén JPEG trực tiếp trong bộ nhớ (không ghi xuống ổ đĩa tạm của Render)
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
            if (!writers.hasNext()) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Máy chủ không hỗ trợ nén ảnh JPEG.");
            }
            ImageWriter writer = writers.next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(0.84f); // Nén 84% giữ độ nét cao & giảm ~65% dung lượng
                }
                writer.write(null, new IIOImage(rgbImage, null, null), param);
                ios.flush();
            } finally {
                writer.dispose();
            }

            return cloudinaryService.uploadBytes(baos.toByteArray(), fileName, "image/jpeg", "do-florist/" + safeFolder);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể xử lý và lưu hình ảnh.");
        }
    }

    private BufferedImage resizeIfNeeded(BufferedImage src, int maxDim) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxDim && h <= maxDim) {
            return src;
        }
        double scale = (double) maxDim / Math.max(w, h);
        int newW = Math.max(1, (int) Math.round(w * scale));
        int newH = Math.max(1, (int) Math.round(h * scale));

        BufferedImage output = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = output.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, newW, newH, null);
        g.dispose();
        return output;
    }
}