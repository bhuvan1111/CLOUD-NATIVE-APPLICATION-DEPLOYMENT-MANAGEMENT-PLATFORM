package com.cloudops.platform.deployment.entity;

import com.cloudops.platform.auth.entity.User;
import com.cloudops.platform.build.entity.ContainerImage;
import com.cloudops.platform.project.entity.DeploymentEnvironment;
import com.cloudops.platform.project.entity.Project;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "deployments")
public class Deployment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false)
    private DeploymentEnvironment environment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "container_image_id", nullable = false)
    private ContainerImage containerImage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "deployed_by")
    private User deployedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rollback_from_id")
    private Deployment rollbackFrom;

    @Column(name = "revision_number", nullable = false)
    private int revisionNumber;

    @Column(name = "target_type", nullable = false, length = 32)
    private String targetType;

    @Column(nullable = false, length = 32)
    private String status = "PENDING";

    @Column(name = "external_resource_id", length = 255)
    private String externalResourceId;

    @Column(name = "service_endpoint", length = 500)
    private String serviceEndpoint;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    void onCreate() {
        if (this.startedAt == null) {
            this.startedAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public Project getProject() {
        return project;
    }

    public void setProject(Project project) {
        this.project = project;
    }

    public DeploymentEnvironment getEnvironment() {
        return environment;
    }

    public void setEnvironment(DeploymentEnvironment environment) {
        this.environment = environment;
    }

    public ContainerImage getContainerImage() {
        return containerImage;
    }

    public void setContainerImage(ContainerImage containerImage) {
        this.containerImage = containerImage;
    }

    public User getDeployedBy() {
        return deployedBy;
    }

    public void setDeployedBy(User deployedBy) {
        this.deployedBy = deployedBy;
    }

    public Deployment getRollbackFrom() {
        return rollbackFrom;
    }

    public void setRollbackFrom(Deployment rollbackFrom) {
        this.rollbackFrom = rollbackFrom;
    }

    public int getRevisionNumber() {
        return revisionNumber;
    }

    public void setRevisionNumber(int revisionNumber) {
        this.revisionNumber = revisionNumber;
    }

    public String getTargetType() {
        return targetType;
    }

    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getExternalResourceId() {
        return externalResourceId;
    }

    public void setExternalResourceId(String externalResourceId) {
        this.externalResourceId = externalResourceId;
    }

    public String getServiceEndpoint() {
        return serviceEndpoint;
    }

    public void setServiceEndpoint(String serviceEndpoint) {
        this.serviceEndpoint = serviceEndpoint;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(Integer durationSeconds) {
        this.durationSeconds = durationSeconds;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
