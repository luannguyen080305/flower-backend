package flower_backend.dto.productdetail;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GreetingTemplateDTO {
    private Long id;
    private String occasion;
    private String title;
    private String content;
}