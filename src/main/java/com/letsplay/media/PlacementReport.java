package com.letsplay.media;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "placement_reports")
public class PlacementReport {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "placement_id", nullable = false, length = 36)
    private String placementId;

    @Column(name = "reporter_account_id", nullable = false, length = 36)
    private String reporterAccountId;

    @Column(nullable = false, length = 64)
    private String reason;

    @Column(length = 1000)
    private String detail;

    @Column(nullable = false, length = 32)
    private String status = "OPEN";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PlacementReport() {}

    public PlacementReport(String placementId, String reporterAccountId, String reason, String detail) {
        this.id = UUID.randomUUID().toString();
        this.placementId = placementId;
        this.reporterAccountId = reporterAccountId;
        this.reason = reason;
        this.detail = detail;
        this.status = "OPEN";
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public String getPlacementId() { return placementId; }
    public String getReporterAccountId() { return reporterAccountId; }
    public String getReason() { return reason; }
    public String getDetail() { return detail; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
