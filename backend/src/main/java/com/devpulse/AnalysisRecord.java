package com.devpulse;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
public class AnalysisRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(length = 100) public String title;
    @Column(length = 80) public String language;
    @Column(length = 16000) public String source;
    @Column(length = 16000) public String findings;
    public int issueCount;
    public Instant createdAt = Instant.now();
    protected AnalysisRecord() {}
    AnalysisRecord(String title, String language, String source, String findings, int issueCount) {
        this.title = title; this.language = language; this.source = source; this.findings = findings; this.issueCount = issueCount;
    }
}
