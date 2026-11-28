package com.analytics.sps.service;

import com.analytics.sps.entity.Attendance;
import com.analytics.sps.entity.Marks;
import com.analytics.sps.entity.Student;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Turns a student's records into the 9 numbers the model expects.
 *
 * The order of FEATURE_ORDER is a contract with the Python side
 * (ml-service/features.py and models/feature_names.json). Change one without
 * the other and the model silently reads attendance as marks - which is why
 * FeatureContractCheck compares them at startup and refuses to boot on a
 * mismatch.
 */
@Service
public class FeatureBuilderService {

    public static final List<String> FEATURE_ORDER = List.of(
            "attendance_percent",
            "internal1_avg",
            "internal2_avg",
            "internal3_avg",
            "assignment_avg",
            "lab_avg",
            "prev_cgpa",
            "backlogs",
            "study_hours_per_week");

    /** Upper bound of each feature, same order. Every lower bound is 0. */
    public static final List<Double> FEATURE_MAX = List.of(100.0, 20.0, 20.0, 20.0, 10.0, 20.0, 10.0, 10.0, 40.0);

    private final AttendanceRepository attendanceRepository;
    private final MarksRepository marksRepository;

    public FeatureBuilderService(AttendanceRepository attendanceRepository, MarksRepository marksRepository) {
        this.attendanceRepository = attendanceRepository;
        this.marksRepository = marksRepository;
    }

    public double[] buildFeatures(Student student) {
        return buildFeatures(student,
                attendanceRepository.findByStudentId(student.getId()),
                marksRepository.findByStudentId(student.getId()));
    }

    /**
     * Same as above, for callers that already loaded the records (e.g. a
     * whole cohort in one query). Missing data always becomes 0, never null
     * or NaN - the Python side rejects non-finite numbers.
     */
    public static double[] buildFeatures(Student student, List<Attendance> attendance, List<Marks> marks) {
        return new double[] {
                attendancePercent(attendance),
                averageOf(marks, Marks::getInternal1),
                averageOf(marks, Marks::getInternal2),
                averageOf(marks, Marks::getInternal3),
                averageOf(marks, Marks::getAssignment),
                averageOf(marks, Marks::getLabMarks),
                student.getPrevCgpa() == null ? 0 : student.getPrevCgpa().doubleValue(),
                student.getBacklogs() == null ? 0 : student.getBacklogs(),
                student.getStudyHoursPerWeek() == null ? 0 : student.getStudyHoursPerWeek()
        };
    }

    /**
     * Attendance % per subject, then averaged across subjects, so a 2-credit
     * lab with 20 classes counts as much as a theory subject with 40.
     * Subjects with no classes held yet are skipped. No attendance at all -> 0.
     */
    public static double attendancePercent(List<Attendance> attendance) {
        return attendance.stream()
                .filter(a -> a.getClassesHeld() != null && a.getClassesHeld() > 0)
                .mapToDouble(a -> 100.0 * a.getClassesAttended() / a.getClassesHeld())
                .average()
                .orElse(0);
    }

    /**
     * Average of one mark column across subjects, counting only subjects where
     * it was recorded. Null means "not held yet", so it must not drag the
     * average down. Nothing recorded at all -> 0, which is also how the
     * training data encodes an internal that hasn't happened.
     */
    public static double averageOf(List<Marks> marks, Function<Marks, BigDecimal> column) {
        return marks.stream()
                .map(column)
                .filter(Objects::nonNull)
                .mapToDouble(BigDecimal::doubleValue)
                .average()
                .orElse(0);
    }

    /** Mean of all internals that have been held, out of 20. Used for display, not by the model. */
    public static double averageInternal(List<Marks> marks) {
        return marks.stream()
                .flatMap(m -> Stream.of(m.getInternal1(), m.getInternal2(), m.getInternal3()))
                .filter(Objects::nonNull)
                .mapToDouble(BigDecimal::doubleValue)
                .average()
                .orElse(0);
    }
}
