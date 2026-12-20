package org.pranagrid.allocation.bulkimport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ImportRowErrorRepository extends JpaRepository<ImportRowError, UUID> {
    List<ImportRowError> findByImportJobIdOrderByRowNumberAsc(UUID importJobId);
}
