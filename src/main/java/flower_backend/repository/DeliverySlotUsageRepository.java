package flower_backend.repository;

import flower_backend.entity.DeliverySlotUsage;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DeliverySlotUsageRepository extends JpaRepository<DeliverySlotUsage, Long> {
    List<DeliverySlotUsage> findByDeliveryDate(LocalDate deliveryDate);

    @Modifying
    @Query(value = "INSERT IGNORE INTO delivery_slot_usage (delivery_date, slot_code, booked_count, max_capacity) " +
            "VALUES (:date, :slotCode, 0, :capacity)", nativeQuery = true)
    void initSlotIfMissing(@Param("date") LocalDate date,
                           @Param("slotCode") String slotCode,
                           @Param("capacity") int capacity);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM DeliverySlotUsage s WHERE s.deliveryDate = :date AND s.slotCode = :slotCode")
    Optional<DeliverySlotUsage> findForUpdate(@Param("date") LocalDate date, @Param("slotCode") String slotCode);
}