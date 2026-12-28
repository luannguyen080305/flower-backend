package flower_backend.repository;

import flower_backend.entity.CustomerCareNote;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CustomerCareNoteRepository extends JpaRepository<CustomerCareNote, Long> {
    List<CustomerCareNote> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
    List<CustomerCareNote> findByCustomerPhoneOrderByCreatedAtDescIdDesc(String customerPhone);
}