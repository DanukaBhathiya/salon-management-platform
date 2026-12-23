package io.github.danukabhathiya.salon.tenant;

import java.util.Set;
import java.util.UUID;

public record TenantSummary(UUID id, String name, String slug, String currency, Set<TenantRole> roles) {

    static TenantSummary of(Tenant tenant, Set<TenantRole> roles) {
        return new TenantSummary(tenant.getId(), tenant.getName(), tenant.getSlug(), tenant.getCurrency(), roles);
    }
}
