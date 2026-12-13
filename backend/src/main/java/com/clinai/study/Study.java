package com.clinai.study;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "studies")
public class Study {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "protocol_code", nullable = false, unique = true)
    private String protocolCode;

    @Column(nullable = false)
    private String title;

    @Column(name = "protocol_version", nullable = false)
    private String protocolVersion;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false)
    private StudyStatus status = StudyStatus.DRAFT;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    protected Study() {}

    public Study(String protocolCode, String title, String protocolVersion,
                 StudyStatus status, LocalDate startDate, LocalDate endDate) {
        this.protocolCode = protocolCode;
        this.title = title;
        this.protocolVersion = protocolVersion;
        this.status = status == null ? StudyStatus.DRAFT : status;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    public UUID getId() { return id; }
    public String getProtocolCode() { return protocolCode; }
    public String getTitle() { return title; }
    public String getProtocolVersion() { return protocolVersion; }
    public StudyStatus getStatus() { return status; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void update(String title, String protocolVersion, StudyStatus status,
                       LocalDate startDate, LocalDate endDate) {
        this.title = title;
        this.protocolVersion = protocolVersion;
        this.status = status;
        this.startDate = startDate;
        this.endDate = endDate;
    }
}
