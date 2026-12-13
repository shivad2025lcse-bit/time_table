package com.smarttimetable.advisor.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "section_semester_timetables",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_sec_sem_ay", columnNames = {"section_id", "semester", "academic_year"})
    }
)
public class SectionSemesterTimetable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "section_id", nullable = false)
    private Section section;

    @Column(nullable = false)
    private Integer semester;

    @Column(name = "academic_year", nullable = false, length = 32)
    private String academicYear = "2026-2027";

    @Column(name = "year_level")
    private Integer yearLevel;

    @Column(name = "batch_start_year")
    private Integer batchStartYear;

    @Column(name = "timetable_layout_json", columnDefinition = "TEXT")
    private String timetableLayoutJson;

    @Column(name = "last_uploaded_at", nullable = false)
    private LocalDateTime lastUploadedAt = LocalDateTime.now();

    public SectionSemesterTimetable() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Section getSection() { return section; }
    public void setSection(Section section) { this.section = section; }

    public Integer getSemester() { return semester; }
    public void setSemester(Integer semester) { this.semester = semester; }

    public String getAcademicYear() { return academicYear; }
    public void setAcademicYear(String academicYear) { this.academicYear = academicYear; }

    public Integer getYearLevel() { return yearLevel; }
    public void setYearLevel(Integer yearLevel) { this.yearLevel = yearLevel; }

    public Integer getBatchStartYear() { return batchStartYear; }
    public void setBatchStartYear(Integer batchStartYear) { this.batchStartYear = batchStartYear; }

    public String getTimetableLayoutJson() { return timetableLayoutJson; }
    public void setTimetableLayoutJson(String timetableLayoutJson) { this.timetableLayoutJson = timetableLayoutJson; }

    public LocalDateTime getLastUploadedAt() { return lastUploadedAt; }
    public void setLastUploadedAt(LocalDateTime lastUploadedAt) { this.lastUploadedAt = lastUploadedAt; }
}
