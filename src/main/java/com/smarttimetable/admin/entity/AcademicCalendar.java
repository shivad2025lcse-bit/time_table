package com.smarttimetable.admin.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "academic_calendars")
public class AcademicCalendar {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "academic_year", length = 40)
    private String academicYear;

    @Column(name = "semester_type", length = 30)
    private String semesterType;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "first_third_sat_holiday", nullable = false)
    private boolean firstThirdSatHoliday = true;

    @Column(name = "all_saturdays_holiday", nullable = false)
    private boolean allSaturdaysHoliday = false;

    @Column(name = "sunday_holiday", nullable = false)
    private boolean sundayHoliday = true;

    @Lob
    @Column(name = "holidays_json", columnDefinition = "TEXT")
    private String holidaysJson = "[]";

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "content_type", length = 120)
    private String contentType;

    @Lob
    @JsonIgnore
    @Column(name = "file_data", length = 10485760)
    private byte[] fileData;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "uploaded_by", length = 120)
    private String uploadedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public AcademicCalendar() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getAcademicYear() { return academicYear; }
    public void setAcademicYear(String academicYear) { this.academicYear = academicYear; }

    public String getSemesterType() { return semesterType; }
    public void setSemesterType(String semesterType) { this.semesterType = semesterType; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    public boolean isFirstThirdSatHoliday() { return firstThirdSatHoliday; }
    public void setFirstThirdSatHoliday(boolean firstThirdSatHoliday) { this.firstThirdSatHoliday = firstThirdSatHoliday; }

    public boolean isAllSaturdaysHoliday() { return allSaturdaysHoliday; }
    public void setAllSaturdaysHoliday(boolean allSaturdaysHoliday) { this.allSaturdaysHoliday = allSaturdaysHoliday; }

    public boolean isSundayHoliday() { return sundayHoliday; }
    public void setSundayHoliday(boolean sundayHoliday) { this.sundayHoliday = sundayHoliday; }

    public String getHolidaysJson() { return holidaysJson; }
    public void setHolidaysJson(String holidaysJson) { this.holidaysJson = holidaysJson; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }

    public byte[] getFileData() { return fileData; }
    public void setFileData(byte[] fileData) { this.fileData = fileData; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public String getUploadedBy() { return uploadedBy; }
    public void setUploadedBy(String uploadedBy) { this.uploadedBy = uploadedBy; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
