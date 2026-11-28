package com.analytics.sps.dto;

import java.time.LocalDateTime;
import java.util.List;

public record DashboardStatsDto(
        long totalStudents,
        long highRiskCount,
        long mediumRiskCount,
        long lowRiskCount,
        long notPredictedCount,
        long belowAttendanceThresholdCount,
        double institutionAvgCgpa,
        LocalDateTime lastPredictionAt,
        List<SubjectAvgMarks> subjectAvgMarksList,
        List<AttendanceMarksPair> attendanceMarksPairs) {

    /** Averages are out of 20 and only include internals that have been held. */
    public record SubjectAvgMarks(
            String subjectCode,
            String subjectName,
            double avgInternal1,
            double avgInternal2,
            double avgInternal3,
            double avgInternal) {
    }

    /** One point on the attendance vs marks scatter plot. riskLevel is null if never predicted. */
    public record AttendanceMarksPair(
            Long studentId,
            String studentName,
            double attendancePercent,
            double avgMarks,
            String riskLevel) {
    }
}
