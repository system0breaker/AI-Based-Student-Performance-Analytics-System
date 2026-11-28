package com.analytics.sps.repository;

import com.analytics.sps.entity.Attendance;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    // Pull the subject in the same query - every caller shows its name.
    @EntityGraph(attributePaths = "subject")
    List<Attendance> findByStudentId(Long studentId);

    // Loads a whole cohort in one query instead of one query per student.
    @EntityGraph(attributePaths = "subject")
    List<Attendance> findByStudentIdIn(Collection<Long> studentIds);

    Optional<Attendance> findByStudentIdAndSubjectId(Long studentId, Long subjectId);
}
