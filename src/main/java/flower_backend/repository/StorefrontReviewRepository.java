// StorefrontReviewRepository.java
package flower_backend.repository;

import flower_backend.entity.StorefrontBanner.ApprovalStatus;
import flower_backend.entity.StorefrontReview;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StorefrontReviewRepository extends JpaRepository<StorefrontReview, Long> {
    List<StorefrontReview> findByApprovalStatusAndIsActiveTrueOrderByIdDesc(ApprovalStatus status);
}