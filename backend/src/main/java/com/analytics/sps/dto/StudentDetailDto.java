package com.analytics.sps.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record StudentDetailDto(
        StudentDto student,
        List<MarksRow> marks,
        List<AttendanceRow> attendance,
        PredictionRow latestPrediction) {

    public record MarksRow(
            String subjectCode,
            String subjectName,
            BigDecimal internal1,
            BigDecimal internal2,
            BigDecimal internal3,
            BigDecimal assignment,
            BigDecimal labMarks) {
    }

    public record AttendanceRow(
            String subjectCode,
            String subjectName,
            int classesHeld,
            int classesAttended,
            double attendancePercent) {
    }

    public record PredictionRow(
            Long id,
            String riskLevel,
            BigDecimal probability,
            List<RiskFactor> topFactors,
            String source,
            LocalDateTime predictedAt) {
    }
}
