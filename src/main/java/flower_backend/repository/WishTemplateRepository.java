package flower_backend.repository;

import flower_backend.entity.WishTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WishTemplateRepository extends JpaRepository<WishTemplate, Long> {
    List<WishTemplate> findByOccasionNameContainingIgnoreCase(String occasionName);
}