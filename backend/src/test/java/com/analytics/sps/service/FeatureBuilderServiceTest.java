package com.analytics.sps.service;

import com.analytics.sps.entity.Attendance;
import com.analytics.sps.entity.Marks;
import com.analytics.sps.entity.Student;
import com.analytics.sps.entity.Subject;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import com.analytics.sps.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FeatureBuilderServiceTest {

    @Mock
    private AttendanceRepository attendanceRepository;

    @Mock
    private MarksRepository marksRepository;

    @Mock
    private StudentRepository studentRepository;

    @InjectMocks
    private FeatureBuilderService featureBuilderService;

    private Student testStudent;
    private Subject testSubject;

    @BeforeEach
    void setUp() {
        testStudent = new Student();
        testStudent.setId(10L);
        testStudent.setRollNo("CS2021001");
        testStudent.setName("Alice Test");
        testStudent.setBranch("CSE");
        testStudent.setSemester(5);
        testStudent.setPrevCgpa(new BigDecimal("8.50"));
        testStudent.setBacklogs(1);
        testStudent.setStudyHoursPerWeek(14);

        testSubject = new Subject();
        testSubject.setId(100L);
        testSubject.setCode("CS501");
        testSubject.setName("Database Systems");
    }

    @Test
    @DisplayName("Verify vector length is exactly 9 and ordering matches feature contract")
    void testVectorLengthAndOrder() {
        Attendance attendance = new Attendance(testStudent, testSubject, 40, 36); // 90% attendance
        Marks marks = new Marks();
        marks.setStudent(testStudent);
        marks.setSubject(testSubject);
        marks.setInternal1(new BigDecimal("16.0"));
        marks.setInternal2(new BigDecimal("14.0"));
        marks.setInternal3(new BigDecimal("18.0"));
        marks.setAssignment(new BigDecimal("8.5"));
        marks.setLabMarks(new BigDecimal("17.0"));

        when(attendanceRepository.findByStudentId(10L)).thenReturn(List.of(attendance));
        when(marksRepository.findByStudentId(10L)).thenReturn(List.of(marks));

        double[] features = featureBuilderService.buildFeatures(testStudent);

        assertNotNull(features);
        assertEquals(9, features.length, "Feature vector must contain exactly 9 features");

        // Check contract order:
        // 0: attendance_percent
        assertEquals(90.0, features[0], 0.001);
        // 1: internal1_avg
        assertEquals(16.0, features[1], 0.001);
        // 2: internal2_avg
        assertEquals(14.0, features[2], 0.001);
        // 3: internal3_avg
        assertEquals(18.0, features[3], 0.001);
        // 4: assignment_avg
        assertEquals(8.5, features[4], 0.001);
        // 5: lab_avg
        assertEquals(17.0, features[5], 0.001);
        // 6: prev_cgpa
        assertEquals(8.50, features[6], 0.001);
        // 7: backlogs
        assertEquals(1.0, features[7], 0.001);
        // 8: study_hours_per_week
        assertEquals(14.0, features[8], 0.001);
    }

    @Test
    @DisplayName("Missing attendance and missing internal 3 both produce 0 and not null/NaN")
    void testMissingAttendanceAndMissingInternal3ProduceZero() {
        // No attendance records
        when(attendanceRepository.findByStudentId(10L)).thenReturn(Collections.emptyList());

        // Marks with internal3 as null (internal 3 not yet conducted)
        Marks marks = new Marks();
        marks.setStudent(testStudent);
        marks.setSubject(testSubject);
        marks.setInternal1(new BigDecimal("15.0"));
        marks.setInternal2(new BigDecimal("13.0"));
        marks.setInternal3(null); // Null internal 3
        marks.setAssignment(new BigDecimal("7.0"));
        marks.setLabMarks(new BigDecimal("16.0"));

        when(marksRepository.findByStudentId(10L)).thenReturn(List.of(marks));

        double[] features = featureBuilderService.buildFeatures(testStudent);

        assertNotNull(features);
        assertEquals(9, features.length);

        // Attendance must be 0.0, not NaN
        assertEquals(0.0, features[0], 0.001);
        assertFalse(Double.isNaN(features[0]));

        // Internal 3 must be 0.0, not NaN
        assertEquals(0.0, features[3], 0.001);
        assertFalse(Double.isNaN(features[3]));

        // Check that no feature is NaN or Infinite
        for (int i = 0; i < features.length; i++) {
            assertFalse(Double.isNaN(features[i]), "Feature at index " + i + " must not be NaN");
            assertFalse(Double.isInfinite(features[i]), "Feature at index " + i + " must not be Infinite");
        }
    }
}

