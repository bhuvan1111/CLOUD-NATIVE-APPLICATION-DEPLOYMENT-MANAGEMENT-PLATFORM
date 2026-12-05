package com.cloudops.platform.build.repository;

import com.cloudops.platform.build.entity.BuildJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface BuildJobRepository extends JpaRepository<BuildJob, UUID> {
    List<BuildJob> findAllByProjectIdOrderByBuildNumberDesc(UUID projectId);
    List<BuildJob> findTop50ByOrderByCreatedAtDesc();
    List<BuildJob> findTop50ByProjectOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    @Query("SELECT COALESCE(MAX(b.buildNumber), 0) FROM BuildJob b WHERE b.project.id = :projectId")
    int findMaxBuildNumberByProjectId(@Param("projectId") UUID projectId);
}
