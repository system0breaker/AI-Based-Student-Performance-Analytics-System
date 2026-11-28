package com.analytics.sps.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

@Entity
@Table(name = "students")
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 30)
    @Column(name = "roll_no", nullable = false, unique = true, length = 30)
    private String rollNo;

    @NotBlank
    @Size(max = 120)
    @Column(nullable = false, length = 120)
    private String name;

    @NotBlank
    @Size(max = 60)
    @Column(nullable = false, length = 60)
    private String branch;

    @NotNull
    @Min(1) @Max(8)
    @Column(nullable = false)
    private Integer semester;

    @NotNull
    @DecimalMin("0.00") @DecimalMax("10.00")
    @Column(name = "prev_cgpa", nullable = false, precision = 4, scale = 2)
    private BigDecimal prevCgpa;

    @NotNull
    @Min(0) @Max(10)
    @Column(nullable = false)
    private Integer backlogs = 0;

    @NotNull
    @Min(0) @Max(40)
    @Column(name = "study_hours_per_week", nullable = false)
    private Integer studyHoursPerWeek = 0;

    // Only set for students who have a login. Most rows come from CSV
    // uploads and don't.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    public Student() {
        // for JPA and for the CSV importer, which fills fields one by one
    }

    public Student(String rollNo, String name, String branch, Integer semester,
                   BigDecimal prevCgpa, Integer backlogs, Integer studyHoursPerWeek, User user) {
        this.rollNo = rollNo;
        this.name = name;
        this.branch = branch;
        this.semester = semester;
        this.prevCgpa = prevCgpa;
        this.backlogs = backlogs == null ? 0 : backlogs;
        this.studyHoursPerWeek = studyHoursPerWeek == null ? 0 : studyHoursPerWeek;
        this.user = user;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getRollNo() { return rollNo; }
    public void setRollNo(String rollNo) { this.rollNo = rollNo; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public Integer getSemester() { return semester; }
    public void setSemester(Integer semester) { this.semester = semester; }

    public BigDecimal getPrevCgpa() { return prevCgpa; }
    public void setPrevCgpa(BigDecimal prevCgpa) { this.prevCgpa = prevCgpa; }

    public Integer getBacklogs() { return backlogs; }
    public void setBacklogs(Integer backlogs) { this.backlogs = backlogs; }

    public Integer getStudyHoursPerWeek() { return studyHoursPerWeek; }
    public void setStudyHoursPerWeek(Integer studyHoursPerWeek) { this.studyHoursPerWeek = studyHoursPerWeek; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
}
