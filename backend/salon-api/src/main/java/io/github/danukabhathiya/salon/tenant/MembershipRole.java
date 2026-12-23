package io.github.danukabhathiya.salon.tenant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "membership_roles")
class MembershipRole {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID tenantId;
    private UUID membershipId;

    @Enumerated(EnumType.STRING)
    private TenantRole role;

    protected MembershipRole() {}

    MembershipRole(UUID tenantId, UUID membershipId, TenantRole role) {
        this.tenantId = tenantId;
        this.membershipId = membershipId;
        this.role = role;
    }
}
