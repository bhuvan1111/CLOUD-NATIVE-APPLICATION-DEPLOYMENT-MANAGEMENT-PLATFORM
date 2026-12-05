package com.cloudops.platform.audit.repository;

import com.cloudops.platform.audit.entity.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {
    Page<AuditEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<AuditEvent> findTop50ByResourceTypeAndResourceIdOrderByCreatedAtDesc(String resourceType, String resourceId);
}
