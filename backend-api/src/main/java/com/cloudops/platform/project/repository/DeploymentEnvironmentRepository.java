package com.cloudops.platform.project.repository;

import com.cloudops.platform.project.entity.DeploymentEnvironment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeploymentEnvironmentRepository extends JpaRepository<DeploymentEnvironment, UUID> {
    List<DeploymentEnvironment> findAllByProjectIdOrderByNameAsc(UUID projectId);
    Optional<DeploymentEnvironment> findByProjectIdAndNameIgnoreCase(UUID projectId, String name);
    boolean existsByProjectIdAndNameIgnoreCase(UUID projectId, String name);
}
