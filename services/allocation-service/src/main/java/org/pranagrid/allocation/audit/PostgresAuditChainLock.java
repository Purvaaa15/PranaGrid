package org.pranagrid.allocation.audit;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

/**
 * Uses a PostgreSQL transaction-scoped advisory lock to guarantee strictly sequential hash-chain
 * appends under concurrent transactions across multiple service instances.
 */
@Component
public class PostgresAuditChainLock implements AuditChainLock {

    private static final long LOCK_KEY = 74200101L;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void acquire() {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:key)")
                .setParameter("key", LOCK_KEY)
                .getSingleResult();
    }
}
