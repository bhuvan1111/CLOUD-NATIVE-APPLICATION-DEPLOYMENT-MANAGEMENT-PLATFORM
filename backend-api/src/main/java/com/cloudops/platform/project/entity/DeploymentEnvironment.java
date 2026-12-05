package com.cloudops.platform.project.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "deployment_environments")
public class DeploymentEnvironment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(name = "target_type", nullable = false, length = 32)
    private String targetType;

    @Column(name = "namespace_or_cluster", nullable = false, length = 120)
    private String namespaceOrCluster;

    @Column(name = "desired_replicas", nullable = false)
    private int desiredReplicas = 1;

    @Column(name = "cpu_millicores", nullable = false)
    private int cpuMillicores = 250;

    @Column(name = "memory_mb", nullable = false)
    private int memoryMb = 512;

    @Column(name = "container_port", nullable = false)
    private int containerPort = 8080;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "env_config_non_secret", columnDefinition = "jsonb", nullable = false)
    private Map<String, String> envConfigNonSecret = new HashMap<>();

    @Column(name = "auto_deploy_on_push", nullable = false)
    private boolean autoDeployOnPush = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTargetType() {
        return targetType;
    }

    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    public String getNamespaceOrCluster() {
        return namespaceOrCluster;
    }

    public void setNamespaceOrCluster(String namespaceOrCluster) {
        this.namespaceOrCluster = namespaceOrCluster;
    }

    public int getDesiredReplicas() {
        return desiredReplicas;
    }

    public void setDesiredReplicas(int desiredReplicas) {
        this.desiredReplicas = desiredReplicas;
    }

    public int getCpuMillicores() {
        return cpuMillicores;
    }

    public void setCpuMillicores(int cpuMillicores) {
        this.cpuMillicores = cpuMillicores;
    }

    public int getMemoryMb() {
        return memoryMb;
    }

    public void setMemoryMb(int memoryMb) {
        this.memoryMb = memoryMb;
    }

    public int getContainerPort() {
        return containerPort;
    }

    public void setContainerPort(int containerPort) {
        this.containerPort = containerPort;
    }

    public Map<String, String> getEnvConfigNonSecret() {
        return envConfigNonSecret;
    }

    public void setEnvConfigNonSecret(Map<String, String> envConfigNonSecret) {
        this.envConfigNonSecret = envConfigNonSecret == null ? new HashMap<>() : envConfigNonSecret;
    }

    public boolean isAutoDeployOnPush() {
        return autoDeployOnPush;
    }

    public void setAutoDeployOnPush(boolean autoDeployOnPush) {
        this.autoDeployOnPush = autoDeployOnPush;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
