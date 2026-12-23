package io.github.danukabhathiya.salon.catalog;

import io.github.danukabhathiya.salon.catalog.CatalogController.ServiceRequest;
import io.github.danukabhathiya.salon.catalog.CatalogController.ServiceResponse;
import io.github.danukabhathiya.salon.common.ApiException;
import io.github.danukabhathiya.salon.common.PageResponse;
import io.github.danukabhathiya.salon.tenant.TenantContext;
import io.github.danukabhathiya.salon.tenant.TenantService;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogService {

    private static final String STAFF = "hasAnyRole('SALON_OWNER', 'SALON_MANAGER', 'EMPLOYEE')";
    private static final String MANAGERS = "hasAnyRole('SALON_OWNER', 'SALON_MANAGER')";

    private final SalonServiceRepository services;
    private final TenantService tenants;

    CatalogService(SalonServiceRepository services, TenantService tenants) {
        this.services = services;
        this.tenants = tenants;
    }

    @PreAuthorize(STAFF)
    @Transactional(readOnly = true)
    public PageResponse<ServiceResponse> list(int page, int size) {
        return PageResponse.of(services
                .findByTenantId(TenantContext.requireTenantId(), PageRequest.of(page, size, Sort.by("name", "id")))
                .map(ServiceResponse::of));
    }

    @PreAuthorize(MANAGERS)
    @Transactional
    public ServiceResponse create(ServiceRequest request) {
        return apply(new SalonService(TenantContext.requireTenantId(), tenants.currentCurrency()), request);
    }

    @PreAuthorize(MANAGERS)
    @Transactional
    public ServiceResponse update(UUID id, ServiceRequest request) {
        return apply(find(id), request);
    }

    @PreAuthorize(MANAGERS)
    @Transactional
    public void deactivate(UUID id) {
        find(id).deactivate();
    }

    private ServiceResponse apply(SalonService service, ServiceRequest request) {
        var description = request.description() == null || request.description().isBlank() ? null : request.description().strip();
        service.update(request.name().strip(), description, request.durationMinutes(), request.price().setScale(2), request.active());
        return ServiceResponse.of(services.save(service));
    }

    /** Another tenant's service is reported as missing, so its existence is not revealed. */
    private SalonService find(UUID id) {
        return services.findByTenantIdAndId(TenantContext.requireTenantId(), id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND", "Service not found."));
    }
}
