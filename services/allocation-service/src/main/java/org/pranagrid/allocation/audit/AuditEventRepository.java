package org.pranagrid.allocation.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    Optional<AuditEvent> findTopByOrderBySeqNoDesc();
    List<AuditEvent> findAllByOrderBySeqNoAsc();
    Page<AuditEvent> findAllByOrderBySeqNoDesc(Pageable pageable);
    Page<AuditEvent> findByEntityTypeAndEntityIdOrderBySeqNoAsc(String entityType, String entityId, Pageable pageable);
}
