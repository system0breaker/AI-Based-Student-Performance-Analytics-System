package com.analytics.sps.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record PredictionResponseDto(
        int studentsProcessed,
        int modelPredictions,
        int fallbackPredictions,
        List<StudentPrediction> results) {

    public record StudentPrediction(
            Long studentId,
            String rollNo,
            String studentName,
            String riskLevel,
            BigDecimal probability,
            List<RiskFactor> topFactors,
            String source,
            LocalDateTime predictedAt) {
    }
}
