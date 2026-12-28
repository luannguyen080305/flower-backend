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
import java.io.InputStream;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ImageCompressionService {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024; // 10MB
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp"
    );
    private static final int MAX_WIDTH = 1280;
    private static final float JPEG_QUALITY = 0.82f;

    private final CloudinaryService cloudinaryService;

    public String validateCompressAndSave(MultipartFile file, String orderCode) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn file ảnh thành phẩm.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dung lượng ảnh vượt quá giới hạn 10MB.");
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_MIME_TYPES.contains(contentType.toLowerCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ chấp nhận định dạng ảnh JPG, PNG hoặc WEBP.");
        }

        try (InputStream is = file.getInputStream()) {
            // Kiểm tra nội dung file thật bằng ImageIO (chặn file giả mạo MIME type)
            BufferedImage originalImage = ImageIO.read(is);
            if (originalImage == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung file không phải là ảnh hợp lệ.");
            }

            // Resize giữ tỷ lệ nếu chiều ngang > 1280px
            int origW = originalImage.getWidth();
            int origH = originalImage.getHeight();
            int targetW = origW;
            int targetH = origH;

            if (origW > MAX_WIDTH) {
                targetW = MAX_WIDTH;
                targetH = (int) Math.round((double) origH * MAX_WIDTH / origW);
            }

            BufferedImage rgbImage = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2d = rgbImage.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.setColor(Color.WHITE);
            g2d.fillRect(0, 0, targetW, targetH);
            g2d.drawImage(originalImage, 0, 0, targetW, targetH, null);
            g2d.dispose();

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
                    param.setCompressionQuality(JPEG_QUALITY);
                }
                writer.write(null, new IIOImage(rgbImage, null, null), param);
                ios.flush();
            } finally {
                writer.dispose();
            }

            String safePrefix = (orderCode == null || orderCode.isBlank())
                    ? "IMG"
                    : orderCode.replaceAll("[^a-zA-Z0-9_-]", "");
            if (safePrefix.isEmpty()) {
                safePrefix = "IMG";
            }
            String fileName = safePrefix + "_" + UUID.randomUUID().toString().substring(0, 8) + ".jpg";

            return cloudinaryService.uploadBytes(baos.toByteArray(), fileName, "image/jpeg", "do-florist/previews");
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage());
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi xử lý và nén ảnh trên máy chủ.");
        }
    }
}