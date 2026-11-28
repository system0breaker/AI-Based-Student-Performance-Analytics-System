package com.analytics.sps.service;

import com.analytics.sps.dto.DashboardStatsDto;
import com.analytics.sps.dto.DashboardStatsDto.AttendanceMarksPair;
import com.analytics.sps.dto.DashboardStatsDto.SubjectAvgMarks;
import com.analytics.sps.entity.Attendance;
import com.analytics.sps.entity.Marks;
import com.analytics.sps.entity.Prediction;
import com.analytics.sps.entity.Prediction.RiskLevel;
import com.analytics.sps.entity.Student;
import com.analytics.sps.entity.Subject;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import com.analytics.sps.repository.PredictionRepository;
import com.analytics.sps.repository.StudentRepository;
import com.analytics.sps.repository.SubjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.analytics.sps.service.FeatureBuilderService.attendancePercent;
import static com.analytics.sps.service.FeatureBuilderService.averageInternal;
import static com.analytics.sps.service.FeatureBuilderService.averageOf;

/**
 * Numbers for the dashboard. Loads everything in five queries and works it
 * out in memory - fine for one college, and easy to follow.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    private static final double ATTENDANCE_THRESHOLD = 75.0;

    private final StudentRepository studentRepository;
    private final SubjectRepository subjectRepository;
    private final AttendanceRepository attendanceRepository;
    private final MarksRepository marksRepository;
    private final PredictionRepository predictionRepository;

    public AnalyticsService(StudentRepository studentRepository,
                            SubjectRepository subjectRepository,
                            AttendanceRepository attendanceRepository,
                            MarksRepository marksRepository,
                            PredictionRepository predictionRepository) {
        this.studentRepository = studentRepository;
        this.subjectRepository = subjectRepository;
        this.attendanceRepository = attendanceRepository;
        this.marksRepository = marksRepository;
        this.predictionRepository = predictionRepository;
    }

    public DashboardStatsDto dashboard() {
        List<Student> students = studentRepository.findAll();
        List<Marks> allMarks = marksRepository.findAll();

        Map<Long, List<Attendance>> attendanceByStudent = attendanceRepository.findAll().stream()
                .collect(Collectors.groupingBy(a -> a.getStudent().getId()));
        Map<Long, List<Marks>> marksByStudent = allMarks.stream()
                .collect(Collectors.groupingBy(m -> m.getStudent().getId()));
        Map<Long, List<Marks>> marksBySubject = allMarks.stream()
                .collect(Collectors.groupingBy(m -> m.getSubject().getId()));
        Map<Long, RiskLevel> riskByStudent = predictionRepository.findLatestPerStudent().stream()
                .collect(Collectors.toMap(p -> p.getStudent().getId(), Prediction::getRiskLevel));

        Map<RiskLevel, Long> riskCounts = riskByStudent.values().stream()
                .collect(Collectors.groupingBy(r -> r, Collectors.counting()));

        // Only students with attendance on record count - a student with no
        // rows yet isn't "below 75%", we just don't know.
        long lowAttendance = attendanceByStudent.values().stream()
                .filter(rows -> attendancePercent(rows) < ATTENDANCE_THRESHOLD)
                .count();

        double avgCgpa = students.stream()
                .filter(s -> s.getPrevCgpa() != null)
                .mapToDouble(s -> s.getPrevCgpa().doubleValue())
                .average()
                .orElse(0);

        List<SubjectAvgMarks> subjects = subjectRepository.findAll().stream()
                .sorted(Comparator.comparing(Subject::getCode))
                .map(sub -> {
                    List<Marks> rows = marksBySubject.getOrDefault(sub.getId(), List.of());
                    return new SubjectAvgMarks(sub.getCode(), sub.getName(),
                            round2(averageOf(rows, Marks::getInternal1)),
                            round2(averageOf(rows, Marks::getInternal2)),
                            round2(averageOf(rows, Marks::getInternal3)),
                            round2(averageInternal(rows)));
                })
                .toList();

        List<AttendanceMarksPair> scatter = students.stream()
                .filter(s -> attendanceByStudent.containsKey(s.getId()) && marksByStudent.containsKey(s.getId()))
                .map(s -> {
                    RiskLevel risk = riskByStudent.get(s.getId());
                    return new AttendanceMarksPair(s.getId(), s.getName(),
                            StudentService.round1(attendancePercent(attendanceByStudent.get(s.getId()))),
                            StudentService.round1(averageInternal(marksByStudent.get(s.getId()))),
                            risk == null ? null : risk.name());
                })
                .toList();

        long high = riskCounts.getOrDefault(RiskLevel.HIGH, 0L);
        long medium = riskCounts.getOrDefault(RiskLevel.MEDIUM, 0L);
        long low = riskCounts.getOrDefault(RiskLevel.LOW, 0L);

        return new DashboardStatsDto(
                students.size(), high, medium, low,
                students.size() - riskByStudent.size(),
                lowAttendance,
                round2(avgCgpa),
                predictionRepository.findLastPredictedAt(),
                subjects,
                scatter);
    }

    private static double round2(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
