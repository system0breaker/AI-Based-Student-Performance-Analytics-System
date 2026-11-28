package com.analytics.sps.service;

import com.analytics.sps.dto.CsvUploadResultDto;
import com.analytics.sps.entity.Student;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import com.analytics.sps.repository.StudentRepository;
import com.analytics.sps.repository.SubjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CsvIngestServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private SubjectRepository subjectRepository;

    @Mock
    private MarksRepository marksRepository;

    @Mock
    private AttendanceRepository attendanceRepository;

    @InjectMocks
    private CsvIngestService csvIngestService;

    @BeforeEach
    void setUp() {
        // By default, no existing student so they are treated as inserts
        when(studentRepository.findByRollNo(anyString())).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("CSV with 3 valid and 2 invalid rows inserts 3 and reports 2 errors with correct row numbers")
    void testCsvWithThreeValidAndTwoInvalidRows() {
        // Row 1: Header
        // Row 2: Valid student 1
        // Row 3: Valid student 2
        // Row 4: Invalid student (prev_cgpa = 14.50 exceeds max 10.00)
        // Row 5: Valid student 3
        // Row 6: Invalid student (semester = 12 exceeds max 8)
        String csvContent = """
                roll_no,name,branch,semester,prev_cgpa,backlogs,study_hours_per_week
                CS2021001,Student One,CSE,5,8.50,0,14
                CS2021002,Student Two,ECE,5,7.20,1,10
                CS2021003,Student Three,CSE,5,14.50,0,12
                CS2021004,Student Four,ME,5,6.80,0,8
                CS2021005,Student Five,CSE,12,7.00,0,10
                """;

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "students.csv",
                "text/csv",
                csvContent.getBytes(StandardCharsets.UTF_8)
        );

        when(studentRepository.save(any(Student.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CsvUploadResultDto result = csvIngestService.ingestStudents(file);

        assertNotNull(result);
        assertEquals(5, result.rowsProcessed(), "Total data rows processed should be 5");
        assertEquals(3, result.rowsInserted(), "Valid rows inserted should be 3");
        assertEquals(0, result.rowsUpdated(), "Updated rows should be 0");
        assertEquals(2, result.rowsFailed(), "Invalid rows failed should be 2");

        // Verify row numbers for the failed rows
        assertEquals(2, result.errors().size(), "There should be exactly 2 row errors");
        assertEquals(4, result.errors().get(0).rowNumber(), "First error should be at CSV row 4");
        assertEquals(6, result.errors().get(1).rowNumber(), "Second error should be at CSV row 6");

        // Verify save was called exactly 3 times for the valid rows
        verify(studentRepository, times(3)).save(any(Student.class));
    }
}

