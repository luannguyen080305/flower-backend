package flower_backend.dto.productdetail;

import lombok.*;
import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AddonItemDTO {
    private Long id;
    private String code;
    private String name;
    private String categoryType;
    private BigDecimal price;
    private String imageUrl;
    private String description;
    private boolean available;
}