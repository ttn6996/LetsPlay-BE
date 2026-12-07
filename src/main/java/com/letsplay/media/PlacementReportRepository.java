package com.letsplay.media;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PlacementReportRepository extends JpaRepository<PlacementReport, String> {
    boolean existsByPlacementIdAndReporterAccountId(String placementId, String reporterAccountId);
}
