package com.analytics.sps.service;

import com.analytics.sps.dto.CsvUploadResultDto;
import com.analytics.sps.dto.CsvUploadResultDto.RowError;
import com.analytics.sps.entity.Attendance;
import com.analytics.sps.entity.Marks;
import com.analytics.sps.entity.Student;
import com.analytics.sps.entity.Subject;
import com.analytics.sps.exception.CsvValidationException;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import com.analytics.sps.repository.StudentRepository;
import com.analytics.sps.repository.SubjectRepository;
import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.exceptions.CsvException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Imports the three kinds of CSV faculty upload: students, marks and attendance.
 *
 * How it behaves:
 *  - Columns are found by header name, so their order in the file doesn't matter.
 *  - A file-level problem (empty file, missing columns) rejects the whole upload
 *    with a 422 before anything is written.
 *  - A bad row is skipped and reported with its line number; the good rows are
 *    still imported. The user gets the full list of problems in one go instead
 *    of fixing them one upload at a time.
 *  - Uploading the same student (or student + subject) again updates the row.
 *  - Each upload is one transaction. If something unexpected breaks halfway
 *    (say the database goes away), nothing from that file is kept.
 */
@Service
public class CsvIngestService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal TEN = BigDecimal.TEN;
    private static final BigDecimal TWENTY = BigDecimal.valueOf(20);

    private final StudentRepository studentRepository;
    private final SubjectRepository subjectRepository;
    private final MarksRepository marksRepository;
    private final AttendanceRepository attendanceRepository;

    public CsvIngestService(StudentRepository studentRepository,
                            SubjectRepository subjectRepository,
                            MarksRepository marksRepository,
                            AttendanceRepository attendanceRepository) {
        this.studentRepository = studentRepository;
        this.subjectRepository = subjectRepository;
        this.marksRepository = marksRepository;
        this.attendanceRepository = attendanceRepository;
    }

    @Transactional
    public CsvUploadResultDto ingestStudents(MultipartFile file) {
        return ingest(file, List.of("roll_no", "name", "branch", "semester", "prev_cgpa", "backlogs", "study_hours_per_week"),
                row -> {
                    String rollNo = row.text("roll_no");
                    String name = row.text("name");
                    String branch = row.text("branch").toUpperCase(Locale.ROOT);
                    int semester = row.integer("semester", 1, 8);
                    BigDecimal cgpa = row.decimal("prev_cgpa", ZERO, TEN);
                    int backlogs = row.integer("backlogs", 0, 10);
                    int studyHours = row.integer("study_hours_per_week", 0, 40);
                    row.checkLength("roll_no", rollNo, 30);
                    row.checkLength("name", name, 120);
                    row.checkLength("branch", branch, 60);

                    Optional<Student> existing = studentRepository.findByRollNo(rollNo);
                    Student student = existing.orElseGet(Student::new);
                    student.setRollNo(rollNo);
                    student.setName(name);
                    student.setBranch(branch);
                    student.setSemester(semester);
                    student.setPrevCgpa(cgpa);
                    student.setBacklogs(backlogs);
                    student.setStudyHoursPerWeek(studyHours);
                    studentRepository.save(student);
                    return existing.isPresent();
                });
    }

    /** Blank mark cells are fine - they mean that assessment hasn't happened yet. */
    @Transactional
    public CsvUploadResultDto ingestMarks(MultipartFile file) {
        return ingest(file, List.of("roll_no", "subject_code", "internal1", "internal2", "internal3", "assignment", "lab_marks"),
                row -> {
                    Student student = row.student();
                    Subject subject = row.subject();
                    BigDecimal internal1 = row.optionalDecimal("internal1", ZERO, TWENTY);
                    BigDecimal internal2 = row.optionalDecimal("internal2", ZERO, TWENTY);
                    BigDecimal internal3 = row.optionalDecimal("internal3", ZERO, TWENTY);
                    BigDecimal assignment = row.optionalDecimal("assignment", ZERO, TEN);
                    BigDecimal lab = row.optionalDecimal("lab_marks", ZERO, TWENTY);

                    Optional<Marks> existing = marksRepository.findByStudentIdAndSubjectId(student.getId(), subject.getId());
                    Marks marks = existing.orElseGet(Marks::new);
                    marks.setStudent(student);
                    marks.setSubject(subject);
                    marks.setInternal1(internal1);
                    marks.setInternal2(internal2);
                    marks.setInternal3(internal3);
                    marks.setAssignment(assignment);
                    marks.setLabMarks(lab);
                    marksRepository.save(marks);
                    return existing.isPresent();
                });
    }

    @Transactional
    public CsvUploadResultDto ingestAttendance(MultipartFile file) {
        return ingest(file, List.of("roll_no", "subject_code", "classes_held", "classes_attended"),
                row -> {
                    Student student = row.student();
                    Subject subject = row.subject();
                    int held = row.integer("classes_held", 0, 500);
                    int attended = row.integer("classes_attended", 0, 500);
                    if (attended > held) {
                        throw new BadRow("classes_attended (" + attended + ") is more than classes_held (" + held + ")");
                    }

                    Optional<Attendance> existing =
                            attendanceRepository.findByStudentIdAndSubjectId(student.getId(), subject.getId());
                    Attendance attendance = existing.orElseGet(Attendance::new);
                    attendance.setStudent(student);
                    attendance.setSubject(subject);
                    attendance.setClassesHeld(held);
                    attendance.setClassesAttended(attended);
                    attendanceRepository.save(attendance);
                    return existing.isPresent();
                });
    }

    /** Handles one data row. Returns true if it updated an existing record, false if it inserted one. */
    @FunctionalInterface
    private interface RowHandler {
        boolean apply(Row row);
    }

    private CsvUploadResultDto ingest(MultipartFile file, List<String> requiredColumns, RowHandler handler) {
        int inserted = 0;
        int updated = 0;
        List<RowError> errors = new ArrayList<>();

        try (CSVReader reader = new CSVReaderBuilder(utf8Reader(file)).build()) {
            Map<String, Integer> columns = readHeader(reader, requiredColumns);

            String[] cells;
            long lineNumber = reader.getLinesRead();
            while ((cells = reader.readNext()) != null) {
                // getLinesRead() is the line the row *ended* on. We want where it
                // started, which only differs for quoted values containing newlines.
                long rowStart = lineNumber + 1;
                lineNumber = reader.getLinesRead();
                if (isBlank(cells)) {
                    continue; // e.g. the empty last line Excel likes to add
                }
                try {
                    if (handler.apply(new Row(cells, columns))) {
                        updated++;
                    } else {
                        inserted++;
                    }
                } catch (BadRow e) {
                    errors.add(new RowError(rowStart, e.getMessage()));
                }
            }
        } catch (IOException | CsvException e) {
            throw new CsvValidationException("Couldn't read the file as CSV: " + e.getMessage(), List.of());
        }

        return new CsvUploadResultDto(inserted + updated + errors.size(), inserted, updated, errors.size(), errors);
    }

    private static Reader utf8Reader(MultipartFile file) throws IOException {
        return new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
    }

    private static Map<String, Integer> readHeader(CSVReader reader, List<String> required)
            throws IOException, CsvException {
        String[] header = reader.readNext();
        if (header == null || isBlank(header)) {
            throw new CsvValidationException("The file is empty - expected a header row with: "
                    + String.join(", ", required), List.of());
        }

        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < header.length; i++) {
            // Excel's "CSV UTF-8" puts a byte-order mark in front of the first
            // header, which would otherwise turn "roll_no" into "﻿roll_no".
            String name = header[i].replace("﻿", "").trim().toLowerCase(Locale.ROOT);
            columns.put(name, i);
        }

        List<String> missing = required.stream().filter(c -> !columns.containsKey(c)).toList();
        if (!missing.isEmpty()) {
            List<RowError> errors = missing.stream()
                    .map(c -> new RowError(1, "missing column '" + c + "'"))
                    .toList();
            throw new CsvValidationException("The header row is missing: " + String.join(", ", missing), errors);
        }
        return columns;
    }

    private static boolean isBlank(String[] cells) {
        return Arrays.stream(cells).allMatch(c -> c == null || c.isBlank());
    }

    /** A problem with a single row. Caught per row - never escapes the import. */
    private static class BadRow extends RuntimeException {
        BadRow(String message) {
            super(message);
        }
    }

    /** One data row, with typed and range-checked access by column name. */
    private class Row {
        private final String[] cells;
        private final Map<String, Integer> columns;

        Row(String[] cells, Map<String, Integer> columns) {
            this.cells = cells;
            this.columns = columns;
        }

        String raw(String column) {
            int index = columns.get(column);
            return index < cells.length && cells[index] != null ? cells[index].trim() : "";
        }

        String text(String column) {
            String value = raw(column);
            if (value.isEmpty()) {
                throw new BadRow(column + " is empty");
            }
            return value;
        }

        int integer(String column, int min, int max) {
            String value = text(column);
            int number;
            try {
                number = Integer.parseInt(value);
            } catch (NumberFormatException e) {
                throw new BadRow(column + " should be a whole number, got '" + value + "'");
            }
            if (number < min || number > max) {
                throw new BadRow(column + " should be between " + min + " and " + max + ", got " + number);
            }
            return number;
        }

        BigDecimal decimal(String column, BigDecimal min, BigDecimal max) {
            BigDecimal number = optionalDecimal(column, min, max);
            if (number == null) {
                throw new BadRow(column + " is empty");
            }
            return number;
        }

        BigDecimal optionalDecimal(String column, BigDecimal min, BigDecimal max) {
            String value = raw(column);
            if (value.isEmpty()) {
                return null;
            }
            BigDecimal number;
            try {
                number = new BigDecimal(value);
            } catch (NumberFormatException e) {
                throw new BadRow(column + " should be a number, got '" + value + "'");
            }
            if (number.compareTo(min) < 0 || number.compareTo(max) > 0) {
                throw new BadRow(column + " should be between " + min + " and " + max + ", got " + value);
            }
            return number;
        }

        void checkLength(String column, String value, int max) {
            if (value.length() > max) {
                throw new BadRow(column + " is longer than " + max + " characters");
            }
        }

        Student student() {
            String rollNo = text("roll_no");
            return studentRepository.findByRollNo(rollNo)
                    .orElseThrow(() -> new BadRow("no student with roll_no " + rollNo + " - upload them in the students file first"));
        }

        Subject subject() {
            String code = text("subject_code").toUpperCase(Locale.ROOT);
            return subjectRepository.findByCode(code)
                    .orElseThrow(() -> new BadRow("no subject with code " + code));
        }
    }
}
