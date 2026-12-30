package io.github.danukabhathiya.salon.tenant;

import io.github.danukabhathiya.salon.common.ApiException;
import io.github.danukabhathiya.salon.config.AppProperties;
import jakarta.persistence.EntityManager;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TenantService {

    private static final int SLUG_ATTEMPTS = 4;

    private final TenantRepository tenants;
    private final EntityManager entityManager;
    private final TransactionTemplate transaction;
    private final AppProperties properties;

    TenantService(TenantRepository tenants, EntityManager entityManager,
            PlatformTransactionManager transactionManager, AppProperties properties) {
        this.tenants = tenants;
        this.entityManager = entityManager;
        this.transaction = new TransactionTemplate(transactionManager);
        this.properties = properties;
    }

    public List<TenantSummary> listForUser(UUID userId) {
        return TenantContext.call(userId, null, () -> transaction.execute(tx -> tenants.findActiveForUser(userId).stream()
                .map(t -> TenantSummary.of(t, tenants.findActiveRoles(userId, t.getId())))
                .toList()));
    }

    public Set<TenantRole> activeRoles(UUID userId, UUID tenantId) {
        return TenantContext.call(userId, null, () -> tenants.findActiveRoles(userId, tenantId));
    }

    public String currentCurrency() {
        return tenants.findCurrency(TenantContext.requireTenantId());
    }

    /** Creates a tenant with the user as its owner. */
    public TenantSummary create(UUID ownerId, String name) {
        var base = slugOf(name);
        for (int attempt = 0; attempt < SLUG_ATTEMPTS; attempt++) {
            var slug = attempt == 0 ? base : base + "-" + UUID.randomUUID().toString().substring(0, 6);
            var tenantId = UUID.randomUUID();
            try {
                return TenantContext.call(ownerId, tenantId, () -> transaction.execute(tx -> insert(tenantId, ownerId, name, slug)));
            } catch (ConstraintViolationException e) {
                // Other tenants' slugs are invisible here, so the unique constraint is the only check.
                if (!"tenants_slug_key".equals(e.getConstraintName())) {
                    throw e;
                }
            }
        }
        throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "Could not create a web address for this name. Try again.");
    }

    private TenantSummary insert(UUID tenantId, UUID ownerId, String name, String slug) {
        var tenant = new Tenant(tenantId, name.strip(), slug, properties.defaultCurrency());
        entityManager.persist(tenant);
        entityManager.flush();
        var membership = new TenantMembership(tenantId, ownerId);
        entityManager.persist(membership);
        entityManager.flush();
        entityManager.persist(new MembershipRole(tenantId, membership.getId(), TenantRole.SALON_OWNER));
        return TenantSummary.of(tenant, Set.of(TenantRole.SALON_OWNER));
    }

    static String slugOf(String name) {
        var slug = Normalizer.normalize(name, Normalizer.Form.NFKD)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", "-");
        slug = slug.substring(0, Math.min(slug.length(), 60)).replaceAll("^-+|-+$", "");
        // Names written entirely in Sinhala or Tamil leave nothing behind.
        return slug.isEmpty() ? "salon" : slug;
    }
}
