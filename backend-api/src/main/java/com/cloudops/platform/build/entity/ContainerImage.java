package com.cloudops.platform.build.entity;

import com.cloudops.platform.project.entity.Project;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "container_images")
public class ContainerImage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "build_job_id", nullable = false, unique = true)
    private BuildJob buildJob;

    @Column(name = "registry_uri", nullable = false, length = 300)
    private String registryUri;

    @Column(name = "image_tag", nullable = false, length = 160)
    private String imageTag;

    @Column(name = "image_digest", length = 128)
    private String imageDigest;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(name = "scan_status", nullable = false, length = 32)
    private String scanStatus = "PENDING";

    @Column(name = "critical_vulns", nullable = false)
    private int criticalVulns;

    @Column(name = "high_vulns", nullable = false)
    private int highVulns;

    @Column(name = "scan_report_uri", length = 600)
    private String scanReportUri;

    @Column(name = "is_retained", nullable = false)
    private boolean retained = true;

    @Column(name = "pushed_at", nullable = false)
    private Instant pushedAt;

    @PrePersist
    void onCreate() {
        if (this.pushedAt == null) {
            this.pushedAt = Instant.now();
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

    public BuildJob getBuildJob() {
        return buildJob;
    }

    public void setBuildJob(BuildJob buildJob) {
        this.buildJob = buildJob;
    }

    public String getRegistryUri() {
        return registryUri;
    }

    public void setRegistryUri(String registryUri) {
        this.registryUri = registryUri;
    }

    public String getImageTag() {
        return imageTag;
    }

    public void setImageTag(String imageTag) {
        this.imageTag = imageTag;
    }

    public String getImageDigest() {
        return imageDigest;
    }

    public void setImageDigest(String imageDigest) {
        this.imageDigest = imageDigest;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getScanStatus() {
        return scanStatus;
    }

    public void setScanStatus(String scanStatus) {
        this.scanStatus = scanStatus;
    }

    public int getCriticalVulns() {
        return criticalVulns;
    }

    public void setCriticalVulns(int criticalVulns) {
        this.criticalVulns = criticalVulns;
    }

    public int getHighVulns() {
        return highVulns;
    }

    public void setHighVulns(int highVulns) {
        this.highVulns = highVulns;
    }

    public String getScanReportUri() {
        return scanReportUri;
    }

    public void setScanReportUri(String scanReportUri) {
        this.scanReportUri = scanReportUri;
    }

    public boolean isRetained() {
        return retained;
    }

    public void setRetained(boolean retained) {
        this.retained = retained;
    }

    public Instant getPushedAt() {
        return pushedAt;
    }

    public void setPushedAt(Instant pushedAt) {
        this.pushedAt = pushedAt;
    }
}
