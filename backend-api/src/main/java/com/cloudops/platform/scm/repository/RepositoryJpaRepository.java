package com.cloudops.platform.scm.repository;

import com.cloudops.platform.scm.entity.RepositoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositoryJpaRepository extends JpaRepository<RepositoryEntity, UUID> {
    Optional<RepositoryEntity> findByProjectId(UUID projectId);
    List<RepositoryEntity> findAllByRepoOwnerIgnoreCaseAndRepoNameIgnoreCase(String repoOwner, String repoName);
}
