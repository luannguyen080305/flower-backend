// StorefrontStorySectionRepository.java
package flower_backend.repository;

import flower_backend.entity.StorefrontBanner.ApprovalStatus;
import flower_backend.entity.StorefrontStorySection;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StorefrontStorySectionRepository extends JpaRepository<StorefrontStorySection, Long> {
    List<StorefrontStorySection> findByApprovalStatusAndIsActiveTrueOrderByDisplayOrderAscIdAsc(ApprovalStatus status);
    List<StorefrontStorySection> findAllByOrderByDisplayOrderAscIdAsc();
}