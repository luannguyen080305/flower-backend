package flower_backend.entity;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(
        name = "delivery_slot_usage",
        uniqueConstraints = @UniqueConstraint(name = "uk_date_slot", columnNames = {"delivery_date", "slot_code"})
)
public class DeliverySlotUsage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "delivery_date", nullable = false)
    private LocalDate deliveryDate;

    @Column(name = "slot_code", nullable = false, length = 30)
    private String slotCode;

    @Column(name = "booked_count", nullable = false)
    private int bookedCount;

    @Column(name = "max_capacity", nullable = false)
    private int maxCapacity;

    public Long getId() { return id; }
    public LocalDate getDeliveryDate() { return deliveryDate; }
    public void setDeliveryDate(LocalDate deliveryDate) { this.deliveryDate = deliveryDate; }
    public String getSlotCode() { return slotCode; }
    public void setSlotCode(String slotCode) { this.slotCode = slotCode; }
    public int getBookedCount() { return bookedCount; }
    public void setBookedCount(int bookedCount) { this.bookedCount = bookedCount; }
    public int getMaxCapacity() { return maxCapacity; }
    public void setMaxCapacity(int maxCapacity) { this.maxCapacity = maxCapacity; }
}