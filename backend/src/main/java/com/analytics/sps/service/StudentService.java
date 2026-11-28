package com.analytics.sps.service;

import com.analytics.sps.dto.PageDto;
import com.analytics.sps.dto.StudentDetailDto;
import com.analytics.sps.dto.StudentDetailDto.AttendanceRow;
import com.analytics.sps.dto.StudentDetailDto.MarksRow;
import com.analytics.sps.dto.StudentDetailDto.PredictionRow;
import com.analytics.sps.dto.StudentDto;
import com.analytics.sps.entity.Attendance;
import com.analytics.sps.entity.Marks;
import com.analytics.sps.entity.Prediction;
import com.analytics.sps.entity.Student;
import com.analytics.sps.exception.ResourceNotFoundException;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import com.analytics.sps.repository.PredictionRepository;
import com.analytics.sps.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class StudentService {

    private final StudentRepository studentRepository;
    private final AttendanceRepository attendanceRepository;
    private final MarksRepository marksRepository;
    private final PredictionRepository predictionRepository;
    private final PredictionService predictionService;

    public StudentService(StudentRepository studentRepository,
                          AttendanceRepository attendanceRepository,
                          MarksRepository marksRepository,
                          PredictionRepository predictionRepository,
                          PredictionService predictionService) {
        this.studentRepository = studentRepository;
        this.attendanceRepository = attendanceRepository;
        this.marksRepository = marksRepository;
        this.predictionRepository = predictionRepository;
        this.predictionService = predictionService;
    }

    /**
     * Filtered, paged student list.
     *
     * Risk level isn't a column on students - it comes from each student's
     * latest prediction - so filtering and paging happen in memory after three
     * bulk queries. For a college (hundreds to a few thousand students) that's
     * cheaper and far simpler than the SQL it would take otherwise.
     */
    public PageDto<StudentDto> list(Integer semester, String branch, String riskLevel, int page, int size) {
        boolean hasBranch = branch != null && !branch.isBlank();
        List<Student> students;
        if (semester != null && hasBranch) {
            students = studentRepository.findBySemesterAndBranch(semester, branch);
        } else if (semester != null) {
            students = studentRepository.findBySemester(semester);
        } else if (hasBranch) {
            students = studentRepository.findByBranch(branch);
        } else {
            students = studentRepository.findAll();
        }

        List<StudentDto> rows = toDtos(students).stream()
                .filter(s -> riskLevel == null || riskLevel.isBlank() || riskLevel.equalsIgnoreCase(s.riskLevel()))
                .sorted(Comparator.comparing(StudentDto::rollNo))
                .toList();
        return PageDto.of(rows, page, size);
    }

    public StudentDetailDto detail(Long id) {
        Student student = find(id);
        List<Attendance> attendance = attendanceRepository.findByStudentId(id);
        List<Marks> marks = marksRepository.findByStudentId(id);
        Optional<Prediction> latest = predictionRepository.findFirstByStudentIdOrderByIdDesc(id);

        List<MarksRow> marksRows = marks.stream()
                .sorted(Comparator.comparing(m -> m.getSubject().getCode()))
                .map(m -> new MarksRow(m.getSubject().getCode(), m.getSubject().getName(),
                        m.getInternal1(), m.getInternal2(), m.getInternal3(), m.getAssignment(), m.getLabMarks()))
                .toList();
        List<AttendanceRow> attendanceRows = attendance.stream()
                .sorted(Comparator.comparing(a -> a.getSubject().getCode()))
                .map(a -> new AttendanceRow(a.getSubject().getCode(), a.getSubject().getName(),
                        a.getClassesHeld(), a.getClassesAttended(),
                        round1(FeatureBuilderService.attendancePercent(List.of(a)))))
                .toList();

        return new StudentDetailDto(toDto(student, attendance, marks, latest.orElse(null)),
                marksRows, attendanceRows, latest.map(this::toRow).orElse(null));
    }

    /** Oldest first, so it can go straight into a line chart. */
    public List<PredictionRow> predictionHistory(Long id) {
        find(id);
        return predictionRepository.findByStudentIdOrderByIdAsc(id).stream()
                .map(this::toRow)
                .toList();
    }

    public Optional<Long> studentIdForUser(Long userId) {
        return studentRepository.findByUserId(userId).map(Student::getId);
    }

    private Student find(Long id) {
        return studentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("No student with id " + id));
    }

    private List<StudentDto> toDtos(List<Student> students) {
        if (students.isEmpty()) {
            return List.of();
        }
        List<Long> ids = students.stream().map(Student::getId).toList();
        Map<Long, List<Attendance>> attendance = attendanceRepository.findByStudentIdIn(ids).stream()
                .collect(Collectors.groupingBy(a -> a.getStudent().getId()));
        Map<Long, List<Marks>> marks = marksRepository.findByStudentIdIn(ids).stream()
                .collect(Collectors.groupingBy(m -> m.getStudent().getId()));
        Map<Long, Prediction> latest = predictionRepository.findLatestPerStudent().stream()
                .collect(Collectors.toMap(p -> p.getStudent().getId(), Function.identity()));

        return students.stream()
                .map(s -> toDto(s,
                        attendance.getOrDefault(s.getId(), List.of()),
                        marks.getOrDefault(s.getId(), List.of()),
                        latest.get(s.getId())))
                .toList();
    }

    private StudentDto toDto(Student s, List<Attendance> attendance, List<Marks> marks, Prediction latest) {
        return new StudentDto(
                s.getId(), s.getRollNo(), s.getName(), s.getBranch(), s.getSemester(),
                s.getPrevCgpa(), s.getBacklogs(), s.getStudyHoursPerWeek(),
                round1(FeatureBuilderService.attendancePercent(attendance)),
                round1(FeatureBuilderService.averageInternal(marks)),
                latest == null ? null : latest.getRiskLevel().name(),
                latest == null ? null : latest.getProbability(),
                latest == null ? List.of() : predictionService.parseFactors(latest.getTopFactors()),
                latest == null ? null : latest.getSource().name());
    }

    private PredictionRow toRow(Prediction p) {
        return new PredictionRow(p.getId(), p.getRiskLevel().name(), p.getProbability(),
                predictionService.parseFactors(p.getTopFactors()), p.getSource().name(), p.getPredictedAt());
    }

    static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
