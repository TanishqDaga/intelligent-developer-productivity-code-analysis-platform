package com.devpulse;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

interface AnalysisRepository extends JpaRepository<AnalysisRecord, Long> {
    List<AnalysisRecord> findTop20ByOrderByCreatedAtDesc();
}
