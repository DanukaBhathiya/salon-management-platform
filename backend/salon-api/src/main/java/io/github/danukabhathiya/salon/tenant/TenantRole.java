package io.github.danukabhathiya.salon.tenant;

/** Roles a user can hold inside a tenant. Platform administrators are modelled separately. */
public enum TenantRole {
    SALON_OWNER,
    SALON_MANAGER,
    EMPLOYEE
}
