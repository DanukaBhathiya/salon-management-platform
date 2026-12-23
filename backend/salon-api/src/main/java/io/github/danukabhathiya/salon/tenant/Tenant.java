package io.github.danukabhathiya.salon.tenant;

import io.github.danukabhathiya.salon.common.Status;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "tenants")
public class Tenant {

    /** Assigned by the caller: Row-Level Security needs it before the insert. */
    @Id
    private UUID id;

    private String name;
    private String slug;

    @Enumerated(EnumType.STRING)
    private Status status = Status.ACTIVE;

    private String currency;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected Tenant() {}

    Tenant(UUID id, String name, String slug, String currency) {
        this.id = id;
        this.name = name;
        this.slug = slug;
        this.currency = currency;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getSlug() {
        return slug;
    }

    public String getCurrency() {
        return currency;
    }
}
