package com.queueless.shared.tenancy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Tells PostgreSQL which hospital a transaction belongs to, so row-level security covers native SQL too.
 * The setting is transaction-local: it disappears at commit or rollback and cannot leak through the pool.
 */
@Component("transactionManager")
class TenantAwareTransactionManager extends JpaTransactionManager {

    TenantAwareTransactionManager(EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        UUID organizationId = TenantContext.get();
        if (organizationId == null) {
            return;
        }
        try {
            applyTenant(organizationId);
        } catch (SQLException | RuntimeException ex) {
            // A failed begin gets no rollback from the caller, so release the connection here.
            doRollbackAndCleanup(transaction);
            throw new CannotCreateTransactionException("Could not set the tenant for the transaction", ex);
        }
    }

    private void applyTenant(UUID organizationId) throws SQLException {
        ConnectionHolder holder = (ConnectionHolder) TransactionSynchronizationManager.getResource(getDataSource());
        if (holder == null) {
            throw new IllegalStateException("The transaction has no JDBC connection");
        }
        Connection connection = holder.getConnection();
        try (PreparedStatement statement = connection.prepareStatement("SELECT set_config('app.org_id', ?, true)")) {
            statement.setString(1, organizationId.toString());
            statement.execute();
        }
    }

    private void doRollbackAndCleanup(Object transaction) {
        try {
            EntityManagerHolder holder =
                    (EntityManagerHolder) TransactionSynchronizationManager.getResource(getEntityManagerFactory());
            EntityTransaction transactionInProgress = holder.getEntityManager().getTransaction();
            if (transactionInProgress.isActive()) {
                transactionInProgress.rollback();
            }
        } finally {
            doCleanupAfterCompletion(transaction);
        }
    }
}
