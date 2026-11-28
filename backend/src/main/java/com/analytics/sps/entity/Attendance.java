package com.analytics.sps.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Attendance for one student in one subject so far this semester. */
@Entity
@Table(name = "attendance",
        uniqueConstraints = @UniqueConstraint(name = "uk_attendance_student_subject",
                columnNames = {"student_id", "subject_id"}))
public class Attendance {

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

    @NotNull
    @Min(0)
    @Column(name = "classes_held", nullable = false)
    private Integer classesHeld = 0;

    // "attended <= held" is a cross-field rule, so it's checked in the CSV
    // importer rather than with an annotation here.
    @NotNull
    @Min(0)
    @Column(name = "classes_attended", nullable = false)
    private Integer classesAttended = 0;

    public Attendance() {
    }

    public Attendance(Student student, Subject subject, int classesHeld, int classesAttended) {
        this.student = student;
        this.subject = subject;
        this.classesHeld = classesHeld;
        this.classesAttended = classesAttended;
    }

    public Long getId() { return id; }

    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }

    public Subject getSubject() { return subject; }
    public void setSubject(Subject subject) { this.subject = subject; }

    public Integer getClassesHeld() { return classesHeld; }
    public void setClassesHeld(Integer classesHeld) { this.classesHeld = classesHeld; }

    public Integer getClassesAttended() { return classesAttended; }
    public void setClassesAttended(Integer classesAttended) { this.classesAttended = classesAttended; }
}
