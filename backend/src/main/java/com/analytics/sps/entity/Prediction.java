package com.analytics.sps.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One risk assessment for one student at one point in time.
 *
 * Rows are append-only: a new prediction run adds new rows and never touches
 * old ones, so we keep the full history and can plot how a student's risk
 * moved over the semester. That's why every column is updatable = false and
 * there are no setters.
 */
@Entity
@Table(name = "predictions")
public class Prediction {

    public enum RiskLevel { LOW, MEDIUM, HIGH }

    /** MODEL = came from the Python service, FALLBACK = rule-based, used when it was down. */
    public enum Source { MODEL, FALLBACK }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, updatable = false)
    private RiskLevel riskLevel;

    // Probability of the student being at risk, 0..1.
    @NotNull
    @DecimalMin("0") @DecimalMax("1")
    @Column(nullable = false, precision = 5, scale = 4, updatable = false)
    private BigDecimal probability;

    // JSON array, e.g. [{"feature":"attendance_percent","contribution":0.84}]
    @Size(max = 500)
    @Column(name = "top_factors", length = 500, updatable = false)
    private String topFactors;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source;

    @Column(name = "predicted_at", nullable = false, updatable = false)
    private LocalDateTime predictedAt;

    protected Prediction() {
        // for JPA
    }

    public Prediction(Student student, RiskLevel riskLevel, BigDecimal probability,
                      String topFactors, Source source) {
        this.student = student;
        this.riskLevel = riskLevel;
        this.probability = probability;
        this.topFactors = topFactors;
        this.source = source;
        this.predictedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Student getStudent() { return student; }
    public RiskLevel getRiskLevel() { return riskLevel; }
    public BigDecimal getProbability() { return probability; }
    public String getTopFactors() { return topFactors; }
    public Source getSource() { return source; }
    public LocalDateTime getPredictedAt() { return predictedAt; }
}
