package com.analytics.sps.service;

import com.analytics.sps.entity.Prediction;
import com.analytics.sps.entity.Student;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class FallbackRiskServiceTest {

    private FallbackRiskService fallbackRiskService;
    private Student dummyStudent;

    @BeforeEach
    void setUp() {
        fallbackRiskService = new FallbackRiskService();
        dummyStudent = new Student();
        dummyStudent.setId(1L);
        dummyStudent.setRollNo("TEST001");
        dummyStudent.setName("Test Student");
    }

    @Test
    @DisplayName("Boundary: attendance 74.9% triggers HIGH risk")
    void testAttendanceBelow75IsHigh() {
        // features: [attendance, i1, i2, i3, asg, lab, cgpa, backlogs, study_hours]
        // internals high (18, 18, 18 -> 90%), backlogs 0
        double[] features = new double[]{74.9, 18.0, 18.0, 18.0, 9.0, 18.0, 8.5, 0, 15};
        FallbackRiskService.Result result = fallbackRiskService.assess(features);

        assertEquals(Prediction.RiskLevel.HIGH, result.riskLevel());
        assertEquals(new BigDecimal("0.8000"), result.probability());
        assertTrue(fired(result).contains("attendance_percent"));
    }

    @Test
    @DisplayName("Boundary: attendance 75.0% does not trigger HIGH risk (evaluates to MEDIUM if < 85)")
    void testAttendance75IsMedium() {
        double[] features = new double[]{75.0, 18.0, 18.0, 18.0, 9.0, 18.0, 8.5, 0, 15};
        FallbackRiskService.Result result = fallbackRiskService.assess(features);

        assertEquals(Prediction.RiskLevel.MEDIUM, result.riskLevel());
        assertEquals(new BigDecimal("0.5000"), result.probability());
        assertTrue(fired(result).contains("attendance_percent"));
    }

    @Test
    @DisplayName("Boundary: backlogs >= 2 triggers HIGH risk even with good attendance")
    void testBacklogsTwoOrMoreIsHigh() {
        double[] features = new double[]{90.0, 18.0, 18.0, 18.0, 9.0, 18.0, 8.5, 2, 15};
        FallbackRiskService.Result result = fallbackRiskService.assess(features);

        assertEquals(Prediction.RiskLevel.HIGH, result.riskLevel());
        assertTrue(fired(result).contains("backlogs"));
    }

    @Test
    @DisplayName("Boundary: backlogs == 1 triggers MEDIUM risk when attendance and marks are normal")
    void testBacklogsOneIsMedium() {
        double[] features = new double[]{90.0, 18.0, 18.0, 18.0, 9.0, 18.0, 8.5, 1, 15};
        FallbackRiskService.Result result = fallbackRiskService.assess(features);

        assertEquals(Prediction.RiskLevel.MEDIUM, result.riskLevel());
        assertTrue(fired(result).contains("backlogs"));
    }

    @Test
    @DisplayName("All parameters healthy evaluates to LOW risk")
    void testHealthyStudentIsLow() {
        // Attendance 90%, internals avg 18 (90%), backlogs 0
        double[] features = new double[]{90.0, 18.0, 18.0, 18.0, 9.0, 18.0, 8.5, 0, 15};
        FallbackRiskService.Result result = fallbackRiskService.assess(features);

        assertEquals(Prediction.RiskLevel.LOW, result.riskLevel());
        assertEquals(new BigDecimal("0.2000"), result.probability());
        assertTrue(result.topFactors().isEmpty());
    }

    private static java.util.List<String> fired(FallbackRiskService.Result result) {
        return result.topFactors().stream().map(com.analytics.sps.dto.RiskFactor::feature).toList();
    }
}
