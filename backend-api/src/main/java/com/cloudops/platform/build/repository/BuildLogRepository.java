package com.cloudops.platform.build.repository;

import com.cloudops.platform.build.entity.BuildLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface BuildLogRepository extends JpaRepository<BuildLog, Long> {
    List<BuildLog> findAllByBuildJobIdOrderBySequenceNoAsc(UUID buildJobId);

    @Query("SELECT COALESCE(MAX(l.sequenceNo), 0) FROM BuildLog l WHERE l.buildJob.id = :buildJobId")
    int findMaxSequenceByBuildJobId(@Param("buildJobId") UUID buildJobId);
}
