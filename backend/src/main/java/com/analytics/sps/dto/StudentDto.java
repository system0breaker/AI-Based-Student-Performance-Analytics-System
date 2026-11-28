package com.analytics.sps.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * A row in the student list. The prediction fields are null until
 * predictions have been run for this student.
 */
public record StudentDto(
        Long id,
        String rollNo,
        String name,
        String branch,
        Integer semester,
        BigDecimal prevCgpa,
        Integer backlogs,
        Integer studyHoursPerWeek,
        double attendancePercent,
        double avgInternal,
        String riskLevel,
        BigDecimal probability,
        List<RiskFactor> topFactors,
        String predictionSource) {
}
