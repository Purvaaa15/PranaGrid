package org.pranagrid.allocation.audit;

/**
 * Serializes concurrent writes to the append-only hash chain so seq_no and prev_hash stay strictly linear.
 */
public interface AuditChainLock {
    void acquire();
}
