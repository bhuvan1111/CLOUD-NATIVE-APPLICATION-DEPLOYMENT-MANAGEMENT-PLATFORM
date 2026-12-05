package com.cloudops.platform.build.repository;

import com.cloudops.platform.build.entity.ContainerImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContainerImageRepository extends JpaRepository<ContainerImage, UUID> {
    List<ContainerImage> findAllByProjectIdOrderByPushedAtDesc(UUID projectId);
    Optional<ContainerImage> findByBuildJobId(UUID buildJobId);
}
