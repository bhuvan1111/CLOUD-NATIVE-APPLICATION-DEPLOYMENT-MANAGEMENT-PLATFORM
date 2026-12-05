package com.cloudops.platform.infrastructure.repository;

import com.cloudops.platform.infrastructure.entity.InfrastructureResource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InfrastructureResourceRepository extends JpaRepository<InfrastructureResource, UUID> {
    List<InfrastructureResource> findAllByProjectIdOrderByLastCheckedAtDesc(UUID projectId);
}
