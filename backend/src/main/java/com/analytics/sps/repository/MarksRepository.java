package com.analytics.sps.repository;

import com.analytics.sps.entity.Marks;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MarksRepository extends JpaRepository<Marks, Long> {

    @EntityGraph(attributePaths = "subject")
    List<Marks> findByStudentId(Long studentId);

    List<Marks> findBySubjectId(Long subjectId);

    // Loads a whole cohort in one query instead of one query per student.
    @EntityGraph(attributePaths = "subject")
    List<Marks> findByStudentIdIn(Collection<Long> studentIds);

    Optional<Marks> findByStudentIdAndSubjectId(Long studentId, Long subjectId);
}
