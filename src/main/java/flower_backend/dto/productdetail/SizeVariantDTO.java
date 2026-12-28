package flower_backend.dto.productdetail;

import lombok.*;
import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SizeVariantDTO {
    private Long id;
    private String sizeCode;
    private String sizeName;
    private String description;
    private BigDecimal extraPrice;
    private BigDecimal finalPrice;
    private BigDecimal originalPrice;
    private String imageUrl;
}