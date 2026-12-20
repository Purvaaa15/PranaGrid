package org.pranagrid.allocation.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditCheckpointRepository extends JpaRepository<AuditCheckpoint, UUID> {
    List<AuditCheckpoint> findAllByOrderByToSeqNoDesc();
}
