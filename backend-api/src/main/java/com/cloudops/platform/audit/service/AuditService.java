package com.cloudops.platform.audit.service;

import com.cloudops.platform.audit.entity.AuditEvent;
import com.cloudops.platform.audit.repository.AuditEventRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuditService {

    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID actorId,
                       String actorUsername,
                       String action,
                       String resourceType,
                       String resourceId,
                       String outcome,
                       String ipAddress,
                       Map<String, Object> details) {
        AuditEvent event = new AuditEvent();
        event.setActorUserId(actorId);
        event.setActorUsername(actorUsername);
        event.setAction(action);
        event.setResourceType(resourceType);
        event.setResourceId(resourceId);
        event.setOutcome(outcome);
        event.setIpAddress(ipAddress);
        event.setDetails(details);
        repository.save(event);
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> listRecent(Pageable pageable) {
        return repository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @Transactional(readOnly = true)
    public List<AuditEvent> listForResource(String resourceType, String resourceId) {
        return repository.findTop50ByResourceTypeAndResourceIdOrderByCreatedAtDesc(resourceType, resourceId);
    }
}
