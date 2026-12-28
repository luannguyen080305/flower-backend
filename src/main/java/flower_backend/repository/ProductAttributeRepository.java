package flower_backend.repository;

import flower_backend.entity.ProductAttribute;
import flower_backend.entity.ProductAttribute.AttributeType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProductAttributeRepository extends JpaRepository<ProductAttribute, Long> {
    List<ProductAttribute> findAllByOrderByAttrTypeAscAttrValueAsc();
    boolean existsByAttrTypeAndAttrValueIgnoreCase(AttributeType attrType, String attrValue);
}