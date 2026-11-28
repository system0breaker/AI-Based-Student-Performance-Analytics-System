package com.analytics.sps.repository;

import com.analytics.sps.entity.Prediction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PredictionRepository extends JpaRepository<Prediction, Long> {

    /** Oldest first - feeds the risk trend chart on the student page. */
    List<Prediction> findByStudentIdOrderByIdAsc(Long studentId);

    Optional<Prediction> findFirstByStudentIdOrderByIdDesc(Long studentId);

    // Predictions are append-only, so the highest id per student is always
    // the latest one. Going by id instead of predicted_at also avoids ties
    // when two runs land in the same instant.
    @Query("""
            select p from Prediction p
            where p.id in (select max(p2.id) from Prediction p2 group by p2.student.id)
            """)
    List<Prediction> findLatestPerStudent();

    @Query("select max(p.predictedAt) from Prediction p")
    LocalDateTime findLastPredictedAt();
}
