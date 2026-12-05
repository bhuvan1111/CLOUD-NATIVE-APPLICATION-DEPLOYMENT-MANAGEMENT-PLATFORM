package com.cloudops.platform.deployment.repository;

import com.cloudops.platform.deployment.entity.Deployment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeploymentRepository extends JpaRepository<Deployment, UUID> {
    List<Deployment> findAllByEnvironmentIdOrderByRevisionNumberDesc(UUID environmentId);
    List<Deployment> findAllByProjectIdOrderByStartedAtDesc(UUID projectId);
    List<Deployment> findTop50ByOrderByStartedAtDesc();
    List<Deployment> findTop50ByProjectOwnerIdOrderByStartedAtDesc(UUID ownerId);
    Optional<Deployment> findTopByEnvironmentIdAndStatusOrderByRevisionNumberDesc(UUID environmentId, String status);

    @Query("SELECT COALESCE(MAX(d.revisionNumber), 0) FROM Deployment d WHERE d.environment.id = :envId")
    int findMaxRevisionByEnvironmentId(@Param("envId") UUID envId);
}
