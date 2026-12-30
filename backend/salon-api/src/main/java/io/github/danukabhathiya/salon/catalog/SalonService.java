package io.github.danukabhathiya.salon.catalog;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** Something a salon sells, such as a haircut. */
@Entity
@Table(name = "services")
class SalonService {

    enum ServiceStatus {
        ACTIVE,
        INACTIVE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID tenantId;
    private String name;
    private String description;
    private int durationMinutes;
    private BigDecimal price;
    private String currency;

    @Enumerated(EnumType.STRING)
    private ServiceStatus status = ServiceStatus.ACTIVE;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected SalonService() {}

    SalonService(UUID tenantId, String currency) {
        this.tenantId = tenantId;
        this.currency = currency;
    }

    void update(String name, String description, int durationMinutes, BigDecimal price, boolean active) {
        this.name = name;
        this.description = description;
        this.durationMinutes = durationMinutes;
        this.price = price;
        this.status = active ? ServiceStatus.ACTIVE : ServiceStatus.INACTIVE;
    }

    void deactivate() {
        status = ServiceStatus.INACTIVE;
    }

    UUID getId() {
        return id;
    }

    String getName() {
        return name;
    }

    String getDescription() {
        return description;
    }

    int getDurationMinutes() {
        return durationMinutes;
    }

    BigDecimal getPrice() {
        return price;
    }

    String getCurrency() {
        return currency;
    }

    boolean isActive() {
        return status == ServiceStatus.ACTIVE;
    }
}
