package com.smarttimetable.faculty.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "period_interchange_requests", indexes = {
    @Index(name = "idx_pir_date_status", columnList = "interchange_date, status"),
    @Index(name = "idx_pir_target_teacher", columnList = "target_teacher_id, status"),
    @Index(name = "idx_pir_req_teacher", columnList = "requester_teacher_id, status")
})
public class PeriodInterchangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "interchange_date", nullable = false)
    private LocalDate date;

    @Column(name = "day_of_week", length = 30)
    private String day;

    @Column(name = "section_name", nullable = false, length = 120)
    private String sectionName;

    @Column(name = "requester_teacher_id")
    private Long requesterTeacherId;

    @Column(name = "requester_faculty_name", nullable = false, length = 150)
    private String requesterFacultyName;

    @Column(name = "requester_period_index", nullable = false)
    private Integer requesterPeriodIndex;

    @Column(name = "requester_subject", length = 180)
    private String requesterSubject;

    @Column(name = "requester_venue", length = 120)
    private String requesterVenue;

    @Column(name = "target_teacher_id")
    private Long targetTeacherId;

    @Column(name = "target_faculty_name", nullable = false, length = 150)
    private String targetFacultyName;

    @Column(name = "target_period_index", nullable = false)
    private Integer targetPeriodIndex;

    @Column(name = "target_subject", length = 180)
    private String targetSubject;

    @Column(name = "target_venue", length = 120)
    private String targetVenue;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "status", nullable = false, length = 30)
    private String status = "PENDING";

    @Column(name = "requested_by", length = 120)
    private String requestedBy;

    @Column(name = "responded_by", length = 120)
    private String respondedBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    public PeriodInterchangeRequest() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public String getDay() { return day; }
    public void setDay(String day) { this.day = day; }

    public String getSectionName() { return sectionName; }
    public void setSectionName(String sectionName) { this.sectionName = sectionName; }

    public Long getRequesterTeacherId() { return requesterTeacherId; }
    public void setRequesterTeacherId(Long requesterTeacherId) { this.requesterTeacherId = requesterTeacherId; }

    public String getRequesterFacultyName() { return requesterFacultyName; }
    public void setRequesterFacultyName(String requesterFacultyName) { this.requesterFacultyName = requesterFacultyName; }

    public Integer getRequesterPeriodIndex() { return requesterPeriodIndex; }
    public void setRequesterPeriodIndex(Integer requesterPeriodIndex) { this.requesterPeriodIndex = requesterPeriodIndex; }

    public String getRequesterSubject() { return requesterSubject; }
    public void setRequesterSubject(String requesterSubject) { this.requesterSubject = requesterSubject; }

    public String getRequesterVenue() { return requesterVenue; }
    public void setRequesterVenue(String requesterVenue) { this.requesterVenue = requesterVenue; }

    public Long getTargetTeacherId() { return targetTeacherId; }
    public void setTargetTeacherId(Long targetTeacherId) { this.targetTeacherId = targetTeacherId; }

    public String getTargetFacultyName() { return targetFacultyName; }
    public void setTargetFacultyName(String targetFacultyName) { this.targetFacultyName = targetFacultyName; }

    public Integer getTargetPeriodIndex() { return targetPeriodIndex; }
    public void setTargetPeriodIndex(Integer targetPeriodIndex) { this.targetPeriodIndex = targetPeriodIndex; }

    public String getTargetSubject() { return targetSubject; }
    public void setTargetSubject(String targetSubject) { this.targetSubject = targetSubject; }

    public String getTargetVenue() { return targetVenue; }
    public void setTargetVenue(String targetVenue) { this.targetVenue = targetVenue; }

    public String getReason() { return reason; }
    public void setReason(String reason) {
        this.reason = (reason != null && reason.length() > 500) ? reason.substring(0, 500) : reason;
    }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getRequestedBy() { return requestedBy; }
    public void setRequestedBy(String requestedBy) { this.requestedBy = requestedBy; }

    public String getRespondedBy() { return respondedBy; }
    public void setRespondedBy(String respondedBy) { this.respondedBy = respondedBy; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getRespondedAt() { return respondedAt; }
    public void setRespondedAt(LocalDateTime respondedAt) { this.respondedAt = respondedAt; }
}
