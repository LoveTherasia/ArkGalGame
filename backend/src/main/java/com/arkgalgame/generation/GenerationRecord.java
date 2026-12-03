package com.arkgalgame.generation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "generation_record")
public class GenerationRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 512)
    private String paperTitle;

    @Column(nullable = false, length = 512)
    private String sourceName;

    @Column(nullable = false, length = 128)
    private String model;

    @Column(nullable = false, length = 1024)
    private String outputPath;

    @Column(nullable = false)
    private int scriptLength;

    @Column(nullable = false)
    private long durationMs;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected GenerationRecord() {
    }

    public GenerationRecord(String paperTitle, String sourceName, String model, String outputPath,
                            int scriptLength, long durationMs) {
        this.paperTitle = paperTitle;
        this.sourceName = sourceName;
        this.model = model;
        this.outputPath = outputPath;
        this.scriptLength = scriptLength;
        this.durationMs = durationMs;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getPaperTitle() {
        return paperTitle;
    }

    public String getSourceName() {
        return sourceName;
    }

    public String getModel() {
        return model;
    }

    public String getOutputPath() {
        return outputPath;
    }

    public int getScriptLength() {
        return scriptLength;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
