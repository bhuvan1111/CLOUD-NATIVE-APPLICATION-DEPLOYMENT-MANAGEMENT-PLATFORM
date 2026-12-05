package com.cloudops.platform.build.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "build_logs")
public class BuildLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "build_job_id", nullable = false)
    private BuildJob buildJob;

    @Column(name = "sequence_no", nullable = false)
    private int sequenceNo;

    @Column(name = "step_name", nullable = false, length = 64)
    private String stepName;

    @Column(name = "log_level", nullable = false, length = 16)
    private String logLevel;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(name = "logged_at", nullable = false)
    private Instant loggedAt;

    @PrePersist
    void onCreate() {
        if (this.loggedAt == null) {
            this.loggedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public BuildJob getBuildJob() {
        return buildJob;
    }

    public void setBuildJob(BuildJob buildJob) {
        this.buildJob = buildJob;
    }

    public int getSequenceNo() {
        return sequenceNo;
    }

    public void setSequenceNo(int sequenceNo) {
        this.sequenceNo = sequenceNo;
    }

    public String getStepName() {
        return stepName;
    }

    public void setStepName(String stepName) {
        this.stepName = stepName;
    }

    public String getLogLevel() {
        return logLevel;
    }

    public void setLogLevel(String logLevel) {
        this.logLevel = logLevel;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getLoggedAt() {
        return loggedAt;
    }

    public void setLoggedAt(Instant loggedAt) {
        this.loggedAt = loggedAt;
    }
}
