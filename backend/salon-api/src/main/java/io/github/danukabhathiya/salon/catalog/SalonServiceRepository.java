package io.github.danukabhathiya.salon.catalog;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Every query names the tenant. Row-Level Security is the second check, not the only one. */
interface SalonServiceRepository extends Repository<SalonService, UUID> {

    Page<SalonService> findByTenantId(UUID tenantId, Pageable page);

    Optional<SalonService> findByTenantIdAndId(UUID tenantId, UUID id);

    SalonService save(SalonService service);
}
