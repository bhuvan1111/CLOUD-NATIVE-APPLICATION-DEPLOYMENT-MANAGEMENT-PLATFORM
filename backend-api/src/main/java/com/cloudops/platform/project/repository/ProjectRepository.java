package com.cloudops.platform.project.repository;

import com.cloudops.platform.project.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {
    List<Project> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    List<Project> findAllByOrderByCreatedAtDesc();
    Optional<Project> findBySlug(String slug);
    boolean existsBySlug(String slug);
}
