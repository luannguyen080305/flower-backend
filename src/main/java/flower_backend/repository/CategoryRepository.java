package flower_backend.repository;

import flower_backend.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByOrderByDisplayOrderAscIdAsc();
    List<Category> findByType(Category.CategoryType type);
    boolean existsBySlug(String slug);
}