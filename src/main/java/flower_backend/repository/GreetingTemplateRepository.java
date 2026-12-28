package flower_backend.repository;

import flower_backend.entity.GreetingTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface GreetingTemplateRepository extends JpaRepository<GreetingTemplate, Long> {
    List<GreetingTemplate> findByIsActiveTrueOrderByIdAsc();
}