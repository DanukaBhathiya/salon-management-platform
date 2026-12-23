package io.github.danukabhathiya.salon.tenant;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Transactional because Row-Level Security hides every row outside a transaction. */
@Transactional(readOnly = true)
interface TenantRepository extends Repository<Tenant, UUID> {

    /** Active tenants in which the user has an active membership. */
    @Query("""
            select t from Tenant t join TenantMembership m on m.tenantId = t.id
            where m.userId = :userId and m.status = ACTIVE and t.status = ACTIVE
            order by t.name, t.id
            """)
    List<Tenant> findActiveForUser(UUID userId);

    /** Empty unless both the tenant and the user's membership of it are active. */
    @Query("""
            select r.role from MembershipRole r
            join TenantMembership m on m.id = r.membershipId
            join Tenant t on t.id = m.tenantId
            where m.userId = :userId and t.id = :tenantId and m.status = ACTIVE and t.status = ACTIVE
            """)
    Set<TenantRole> findActiveRoles(UUID userId, UUID tenantId);

    @Query("select t.currency from Tenant t where t.id = :tenantId")
    String findCurrency(UUID tenantId);
}
