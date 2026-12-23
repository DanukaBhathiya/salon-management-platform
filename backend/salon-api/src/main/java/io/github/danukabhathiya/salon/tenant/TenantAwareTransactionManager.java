package io.github.danukabhathiya.salon.tenant;

import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes the tenant context to PostgreSQL at the start of every transaction. The settings are
 * transaction-local, so they never survive on a pooled connection.
 */
@Component("transactionManager")
class TenantAwareTransactionManager extends JpaTransactionManager {

    TenantAwareTransactionManager(EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        try {
            var holder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
            var scope = TenantContext.current();
            holder.getEntityManager()
                    .createNativeQuery("select set_config('app.user_id', :user, true), set_config('app.tenant_id', :tenant, true)")
                    .setParameter("user", text(scope == null ? null : scope.userId()))
                    .setParameter("tenant", text(scope == null ? null : scope.tenantId()))
                    .getSingleResult();
        } catch (RuntimeException e) {
            doCleanupAfterCompletion(transaction);
            throw e;
        }
    }

    private static String text(UUID id) {
        return id == null ? "" : id.toString();
    }
}
