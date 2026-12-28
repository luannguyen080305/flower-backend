package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "product_attributes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProductAttribute {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "attr_type", nullable = false, length = 30)
    private AttributeType attrType;

    @Column(name = "attr_value", nullable = false, length = 100)
    private String attrValue;

    public enum AttributeType {
        OCCASION,
        STYLE,
        FLOWER_TYPE,
        COLOR_TONE
    }
}