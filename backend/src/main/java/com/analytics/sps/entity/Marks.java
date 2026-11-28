package com.analytics.sps.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Internal assessment marks for one student in one subject.
 * Every mark column is nullable: null means "not held yet", which is
 * different from a student scoring zero.
 */
@Entity
@Table(name = "marks",
        uniqueConstraints = @UniqueConstraint(name = "uk_marks_student_subject",
                columnNames = {"student_id", "subject_id"}))
public class Marks {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_id", nullable = false)
    private Subject subject;

    @DecimalMin("0") @DecimalMax("20")
    @Column(precision = 5, scale = 2)
    private BigDecimal internal1;

    @DecimalMin("0") @DecimalMax("20")
    @Column(precision = 5, scale = 2)
    private BigDecimal internal2;

    @DecimalMin("0") @DecimalMax("20")
    @Column(precision = 5, scale = 2)
    private BigDecimal internal3;

    @DecimalMin("0") @DecimalMax("10")
    @Column(precision = 5, scale = 2)
    private BigDecimal assignment;

    @DecimalMin("0") @DecimalMax("20")
    @Column(name = "lab_marks", precision = 5, scale = 2)
    private BigDecimal labMarks;

    public Marks() {
    }

    public Long getId() { return id; }

    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }

    public Subject getSubject() { return subject; }
    public void setSubject(Subject subject) { this.subject = subject; }

    public BigDecimal getInternal1() { return internal1; }
    public void setInternal1(BigDecimal internal1) { this.internal1 = internal1; }

    public BigDecimal getInternal2() { return internal2; }
    public void setInternal2(BigDecimal internal2) { this.internal2 = internal2; }

    public BigDecimal getInternal3() { return internal3; }
    public void setInternal3(BigDecimal internal3) { this.internal3 = internal3; }

    public BigDecimal getAssignment() { return assignment; }
    public void setAssignment(BigDecimal assignment) { this.assignment = assignment; }

    public BigDecimal getLabMarks() { return labMarks; }
    public void setLabMarks(BigDecimal labMarks) { this.labMarks = labMarks; }
}
