package io.github.danukabhathiya.salon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.danukabhathiya.salon.tenant.TenantContext;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class TenantIsolationTests extends ApiTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactions;

    private <T> T inDatabaseAs(Owner owner, Supplier<T> work) {
        return TenantContext.call(UUID.fromString(owner.userId()), UUID.fromString(owner.tenantId()),
                () -> new TransactionTemplate(transactions).execute(tx -> work.get()));
    }

    @Test
    void ownersManageOnlyTheirOwnServices() {
        var a = newOwner("Salon A");
        var b = newOwner("Salon B");
        var serviceOfB = createService(b, "Secret facial");
        createService(a, "Haircut");
        var token = a.login().token();

        var list = call(HttpMethod.GET, "/salon/services", null, token, null).getBody();
        assertThat(list.get("totalItems").asInt()).isEqualTo(1);
        assertThat(list.toString()).doesNotContain("Secret facial");
        assertProblem(call(HttpMethod.PUT, "/salon/services/" + serviceOfB, service("Stolen"), token, null), HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND");
        assertProblem(call(HttpMethod.DELETE, "/salon/services/" + serviceOfB, null, token, null), HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND");

        var unchanged = call(HttpMethod.GET, "/salon/services", null, b.login().token(), null).getBody().at("/items/0");
        assertThat(unchanged.get("name").asString()).isEqualTo("Secret facial");
        assertThat(unchanged.get("active").asBoolean()).isTrue();
    }

    @Test
    void aTenantIdInTheRequestIsIgnored() {
        var a = newOwner("Salon A");
        var b = newOwner("Salon B");
        var body = new java.util.HashMap<>(service("Injected"));
        body.put("tenantId", b.tenantId());

        call(HttpMethod.POST, "/salon/services?tenantId=" + b.tenantId(), body, a.login().token(), null);

        assertThat(call(HttpMethod.GET, "/salon/services", null, b.login().token(), null).getBody().get("totalItems").asInt()).isZero();
    }

    @Test
    void aUserCannotSwitchIntoAnotherTenant() {
        var a = newOwner("Salon A");
        var b = newOwner("Salon B");

        assertProblem(call(HttpMethod.POST, "/auth/switch-tenant", Map.of("tenantId", b.tenantId()), a.login().token(), a.login().cookie()),
                HttpStatus.NOT_FOUND, "TENANT_NOT_FOUND");
    }

    @Test
    void aUserWithoutASalonIsRefused() {
        assertProblem(call(HttpMethod.GET, "/salon/services", null, register(newEmail()).token(), null), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @Test
    void suspendingAMembershipOrTenantAppliesAtOnce() throws Exception {
        var member = newOwner("Salon A");
        asDatabaseOwner("update tenant_memberships set status = 'SUSPENDED' where tenant_id = '" + member.tenantId() + "'");
        assertProblem(call(HttpMethod.GET, "/salon/services", null, member.login().token(), null), HttpStatus.FORBIDDEN, "FORBIDDEN");

        var tenant = newOwner("Salon B");
        asDatabaseOwner("update tenants set status = 'SUSPENDED' where id = '" + tenant.tenantId() + "'");
        assertProblem(call(HttpMethod.GET, "/salon/services", null, tenant.login().token(), null), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @Test
    void employeesCanReadButNotChangeServices() throws Exception {
        var employee = newOwner("Salon A");
        asDatabaseOwner("update membership_roles set role = 'EMPLOYEE' where tenant_id = '" + employee.tenantId() + "'");
        var token = employee.login().token();

        assertThat(call(HttpMethod.GET, "/salon/services", null, token, null).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertProblem(call(HttpMethod.POST, "/salon/services", service("Haircut"), token, null), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @Test
    void salonsWithTheSameNameGetDifferentSlugs() {
        var a = newOwner("Royal Hair Studio");
        var b = newOwner("Royal Hair Studio");

        assertThat(a.login().body().at("/tenants/0/slug").asString()).startsWith("royal-hair-studio");
        assertThat(b.login().body().at("/tenants/0/slug").asString()).startsWith("royal-hair-studio-");
    }

    @Test
    void theDatabaseItselfHidesOtherTenants() {
        var a = newOwner("Salon A");
        var b = newOwner("Salon B");
        createService(a, "Haircut");
        createService(b, "Facial");

        assertThat(inDatabaseAs(a, () -> jdbc.queryForList("select name from services", String.class))).containsExactly("Haircut");
        assertThat(inDatabaseAs(a, () -> jdbc.update("update services set name = 'x' where tenant_id = ?::uuid", b.tenantId()))).isZero();
        assertThatThrownBy(() -> inDatabaseAs(a, () -> jdbc.update("""
                insert into services (tenant_id, name, duration_minutes, price, currency, status)
                values (?::uuid, 'x', 30, 1, 'LKR', 'ACTIVE')""", b.tenantId())))
                .isInstanceOf(DataAccessException.class).hasStackTraceContaining("row-level security");
        // Outside a tenant transaction, pooled connections must remember nothing.
        for (int i = 0; i < 20; i++) {
            assertThat(jdbc.queryForObject("select count(*) from services", Integer.class)).isZero();
        }
    }

    @Test
    void everyTenantTableIsProtectedAndTheApiRoleCannotBypassIt() {
        assertThat(jdbc.queryForList("""
                select c.relname from pg_class c join pg_attribute a on a.attrelid = c.oid
                where c.relkind in ('r', 'p') and c.relnamespace = 'public'::regnamespace
                  and (a.attname = 'tenant_id' or c.relname = 'tenants')
                  and not (c.relrowsecurity and c.relforcerowsecurity)""", String.class)).isEmpty();
        assertThat(jdbc.queryForObject("select rolsuper or rolbypassrls from pg_roles where rolname = current_user", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from pg_tables where tableowner = current_user", Integer.class)).isZero();
    }
}
