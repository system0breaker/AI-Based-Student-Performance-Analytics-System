package com.analytics.sps.repository;

import com.analytics.sps.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {

    Optional<Student> findByRollNo(String rollNo);

    List<Student> findBySemester(int semester);

    List<Student> findByBranch(String branch);

    List<Student> findBySemesterAndBranch(int semester, String branch);

    /** The student record linked to a login, if any. */
    Optional<Student> findByUserId(Long userId);
}
