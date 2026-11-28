package com.analytics.sps.service;

import com.analytics.sps.dto.PredictionRequestDto;
import com.analytics.sps.dto.PredictionResponseDto;
import com.analytics.sps.dto.PredictionResponseDto.StudentPrediction;
import com.analytics.sps.dto.RiskFactor;
import com.analytics.sps.dto.WhatIfDto;
import com.analytics.sps.entity.Attendance;
import com.analytics.sps.entity.Marks;
import com.analytics.sps.entity.Prediction;
import com.analytics.sps.entity.Prediction.RiskLevel;
import com.analytics.sps.entity.Prediction.Source;
import com.analytics.sps.entity.Student;
import com.analytics.sps.exception.BadRequestException;
import com.analytics.sps.exception.ResourceNotFoundException;
import com.analytics.sps.repository.AttendanceRepository;
import com.analytics.sps.repository.MarksRepository;
import com.analytics.sps.repository.PredictionRepository;
import com.analytics.sps.repository.StudentRepository;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Runs risk predictions for a group of students.
 *
 * The whole cohort goes to the ML service in a single request. If that call
 * fails for any reason - Flask not running, timeout, a 500, a response that
 * doesn't make sense - we log it and score everyone with the rule-based
 * fallback instead. Running predictions should never fail just because the
 * Python side is down.
 */
@Service
public class PredictionService {

    private static final Logger log = LoggerFactory.getLogger(PredictionService.class);
    private static final TypeReference<List<RiskFactor>> FACTOR_LIST = new TypeReference<>() {};

    private final StudentRepository studentRepository;
    private final AttendanceRepository attendanceRepository;
    private final MarksRepository marksRepository;
    private final PredictionRepository predictionRepository;
    private final FallbackRiskService fallbackRiskService;
    private final RestTemplate mlRestTemplate;
    private final ObjectMapper objectMapper;

    public PredictionService(StudentRepository studentRepository,
                             AttendanceRepository attendanceRepository,
                             MarksRepository marksRepository,
                             PredictionRepository predictionRepository,
                             FallbackRiskService fallbackRiskService,
                             RestTemplate mlRestTemplate,
                             ObjectMapper objectMapper) {
        this.studentRepository = studentRepository;
        this.attendanceRepository = attendanceRepository;
        this.marksRepository = marksRepository;
        this.predictionRepository = predictionRepository;
        this.fallbackRiskService = fallbackRiskService;
        this.mlRestTemplate = mlRestTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PredictionResponseDto run(PredictionRequestDto request) {
        List<Student> students = request.studentIds() != null && !request.studentIds().isEmpty()
                ? studentRepository.findAllById(request.studentIds())
                : studentRepository.findBySemester(request.semester());
        if (students.isEmpty()) {
            return new PredictionResponseDto(0, 0, 0, List.of());
        }

        Map<Long, double[]> features = buildFeatures(students);
        Map<Long, MlPrediction> fromModel = askModel(features);

        List<StudentPrediction> results = new ArrayList<>();
        int modelCount = 0;
        for (Student student : students) {
            MlPrediction ml = fromModel.get(student.getId());
            Prediction prediction;
            if (ml != null) {
                prediction = new Prediction(student, RiskLevel.valueOf(ml.riskLevel()),
                        BigDecimal.valueOf(ml.probability()).setScale(4, RoundingMode.HALF_UP),
                        toJson(ml.topFactors()), Source.MODEL);
                modelCount++;
            } else {
                FallbackRiskService.Result rule = fallbackRiskService.assess(features.get(student.getId()));
                prediction = new Prediction(student, rule.riskLevel(), rule.probability(),
                        toJson(rule.topFactors()), Source.FALLBACK);
            }
            // Always a new row - old predictions are kept for the risk trend.
            predictionRepository.save(prediction);
            results.add(toResult(prediction));
        }

        log.info("Predicted {} students: {} from the model, {} from fallback rules",
                students.size(), modelCount, students.size() - modelCount);
        return new PredictionResponseDto(students.size(), modelCount, students.size() - modelCount, results);
    }

    /**
     * Scores an imagined version of a student: their real features with some
     * values swapped out. Uses the model when it's up and the fallback rules
     * when it isn't, exactly like a real run - but nothing is saved, so
     * faculty (and students) can play with it freely.
     */
    @Transactional(readOnly = true)
    public WhatIfDto.Result whatIf(Long studentId, Map<String, Double> changes) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("No student with id " + studentId));
        double[] features = FeatureBuilderService.buildFeatures(student,
                attendanceRepository.findByStudentId(studentId),
                marksRepository.findByStudentId(studentId));

        if (changes != null) {
            changes.forEach((name, value) -> {
                int i = FeatureBuilderService.FEATURE_ORDER.indexOf(name);
                if (i < 0) {
                    throw new BadRequestException("Unknown feature '" + name + "'");
                }
                double max = FeatureBuilderService.FEATURE_MAX.get(i);
                if (value == null || !Double.isFinite(value) || value < 0 || value > max) {
                    throw new BadRequestException(name + " must be between 0 and " + (int) max);
                }
                features[i] = value;
            });
        }

        MlPrediction ml = askModel(Map.of(studentId, features)).get(studentId);
        Map<String, Double> echoed = new LinkedHashMap<>();
        for (int i = 0; i < features.length; i++) {
            echoed.put(FeatureBuilderService.FEATURE_ORDER.get(i), features[i]);
        }
        if (ml != null) {
            return new WhatIfDto.Result(ml.riskLevel(),
                    BigDecimal.valueOf(ml.probability()).setScale(4, RoundingMode.HALF_UP),
                    ml.topFactors(), Source.MODEL.name(), echoed);
        }
        FallbackRiskService.Result rule = fallbackRiskService.assess(features);
        return new WhatIfDto.Result(rule.riskLevel().name(), rule.probability(), rule.topFactors(),
                Source.FALLBACK.name(), echoed);
    }

    /** What the dashboard badge shows. Never throws - "down" is a normal answer. */
    public Map<String, Object> mlHealth() {
        try {
            Map<?, ?> health = mlRestTemplate.getForObject("/health", Map.class);
            boolean loaded = health != null && Boolean.TRUE.equals(health.get("model_loaded"));
            return Map.of("status", loaded ? "UP" : "DEGRADED", "model_loaded", loaded);
        } catch (RuntimeException e) {
            return Map.of("status", "DOWN", "model_loaded", false);
        }
    }

    public List<RiskFactor> parseFactors(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, FACTOR_LIST);
        } catch (JsonProcessingException e) {
            log.warn("Unreadable top_factors in the database: {}", json);
            return List.of();
        }
    }

    public StudentPrediction toResult(Prediction p) {
        Student s = p.getStudent();
        return new StudentPrediction(s.getId(), s.getRollNo(), s.getName(), p.getRiskLevel().name(),
                p.getProbability(), parseFactors(p.getTopFactors()), p.getSource().name(), p.getPredictedAt());
    }

    private Map<Long, double[]> buildFeatures(List<Student> students) {
        List<Long> ids = students.stream().map(Student::getId).toList();
        Map<Long, List<Attendance>> attendance = attendanceRepository.findByStudentIdIn(ids).stream()
                .collect(Collectors.groupingBy(a -> a.getStudent().getId()));
        Map<Long, List<Marks>> marks = marksRepository.findByStudentIdIn(ids).stream()
                .collect(Collectors.groupingBy(m -> m.getStudent().getId()));

        Map<Long, double[]> features = new LinkedHashMap<>();
        for (Student s : students) {
            features.put(s.getId(), FeatureBuilderService.buildFeatures(s,
                    attendance.getOrDefault(s.getId(), List.of()),
                    marks.getOrDefault(s.getId(), List.of())));
        }
        return features;
    }

    /**
     * One request for the whole batch. Returns an empty map if anything goes
     * wrong, which makes every student fall through to the rules.
     */
    private Map<Long, MlPrediction> askModel(Map<Long, double[]> features) {
        List<MlStudent> batch = features.entrySet().stream()
                .map(e -> new MlStudent(e.getKey(), e.getValue()))
                .toList();
        try {
            MlResponse response = mlRestTemplate.postForObject("/predict", new MlRequest(batch), MlResponse.class);
            return checkResponse(response, features.keySet());
        } catch (RuntimeException e) {
            log.warn("ML service call failed, using fallback rules for {} students: {}", batch.size(), e.toString());
            return Map.of();
        }
    }

    /**
     * A 200 isn't enough - we only trust the response if every entry looks
     * sane. One bad entry means we don't trust any of it.
     */
    private static Map<Long, MlPrediction> checkResponse(MlResponse response, Set<Long> askedFor) {
        if (response == null || response.predictions() == null) {
            throw new IllegalStateException("response has no 'predictions' array");
        }
        Map<Long, MlPrediction> byStudent = new HashMap<>();
        for (MlPrediction p : response.predictions()) {
            if (p.studentId() == null || !askedFor.contains(p.studentId())) {
                throw new IllegalStateException("prediction for a student we didn't ask about: " + p.studentId());
            }
            if (p.probability() == null || p.probability() < 0 || p.probability() > 1) {
                throw new IllegalStateException("probability out of range for student " + p.studentId());
            }
            if (p.riskLevel() == null || Arrays.stream(RiskLevel.values()).noneMatch(r -> r.name().equals(p.riskLevel()))) {
                throw new IllegalStateException("unknown risk level '" + p.riskLevel() + "'");
            }
            byStudent.put(p.studentId(), p);
        }
        if (byStudent.size() < askedFor.size()) {
            // Not fatal: the missing ones just get the fallback rules.
            log.warn("ML service returned {} of {} predictions", byStudent.size(), askedFor.size());
        }
        return byStudent;
    }

    private String toJson(List<RiskFactor> factors) {
        try {
            return objectMapper.writeValueAsString(factors == null ? List.of() : factors);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Couldn't serialise risk factors", e); // can't happen for a list of records
        }
    }

    // Wire format of the Flask service - see ml-service/app.py.
    record MlRequest(List<MlStudent> students) {}

    record MlStudent(@JsonProperty("student_id") Long studentId, double[] features) {}

    record MlResponse(List<MlPrediction> predictions) {}

    record MlPrediction(@JsonProperty("student_id") Long studentId,
                        Double probability,
                        @JsonProperty("risk_level") String riskLevel,
                        @JsonProperty("top_factors") List<RiskFactor> topFactors) {}
}
