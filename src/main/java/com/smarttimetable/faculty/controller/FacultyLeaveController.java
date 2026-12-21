package com.smarttimetable.faculty.controller;

import com.smarttimetable.admin.service.AcademicCalendarService;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.advisor.service.TimetableOperationsService;
import com.smarttimetable.faculty.entity.CoverageRequest;
import com.smarttimetable.faculty.entity.FacultyLeave;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.faculty.entity.Substitution;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.faculty.repository.CoverageRequestRepository;
import com.smarttimetable.faculty.repository.FacultyLeaveRepository;
import com.smarttimetable.faculty.repository.SubstitutionRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.common.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/faculty-leaves")
@CrossOrigin(origins = "*")
public class FacultyLeaveController {

    private final FacultyLeaveRepository leaveRepository;
    private final TeacherRepository teacherRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private SubstitutionRepository substitutionRepository;

    @Autowired(required = false)
    private CoverageRequestRepository coverageRequestRepository;

    @Autowired(required = false)
    private PeriodNotificationRepository periodNotificationRepository;

    @Autowired(required = false)
    private TimetableOperationsService timetableOperationsService;

    @Autowired(required = false)
    private TimetableRepository timetableRepository;

    @Autowired(required = false)
    private AcademicCalendarService academicCalendarService;

    @Autowired(required = false)
    private com.smarttimetable.faculty.service.FacultyTimetableSyncService facultyTimetableSyncService;

    @org.springframework.beans.factory.annotation.Value("${app.timezone:Asia/Kolkata}")
    private String configuredTimezone = "Asia/Kolkata";

    private java.time.ZoneId resolveZone() {
        try {
            return (configuredTimezone != null && !configuredTimezone.isBlank())
                    ? java.time.ZoneId.of(configuredTimezone.trim())
                    : java.time.ZoneId.of("Asia/Kolkata");
        } catch (Exception ignored) {
            return java.time.ZoneId.of("Asia/Kolkata");
        }
    }

    public FacultyLeaveController(
            FacultyLeaveRepository leaveRepository,
            TeacherRepository teacherRepository,
            UserRepository userRepository) {
        this.leaveRepository = leaveRepository;
        this.teacherRepository = teacherRepository;
        this.userRepository = userRepository;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
    public List<Map<String, Object>> getLeaves(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) Long teacherId) {
        if (date != null) {
            return leaveRepository.findByDate(date).stream().map(this::toResponse).toList();
        }
        if (fromDate != null && toDate != null) {
            if (toDate.isBefore(fromDate)) {
                LocalDate tmp = fromDate;
                fromDate = toDate;
                toDate = tmp;
            }
            List<FacultyLeave> rows = teacherId != null
                    ? leaveRepository.findByTeacherIdAndDateBetweenOrderByDateAsc(teacherId, fromDate, toDate)
                    : leaveRepository.findByDateBetweenOrderByDateAsc(fromDate, toDate);
            return rows.stream().map(this::toResponse).toList();
        }
        if (teacherId != null) {
            return leaveRepository.findByTeacherIdOrderByDateAsc(teacherId).stream().map(this::toResponse).toList();
        }
        return leaveRepository.findAll().stream()
                .sorted(java.util.Comparator.comparing(FacultyLeave::getDate, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .map(this::toResponse)
                .toList();
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> markLeave(@RequestBody Map<String, Object> payload, Authentication authentication) {
        LocalDate date;
        Long teacherId;
        try {
            date = LocalDate.parse(String.valueOf(payload.get("date")));
            teacherId = Long.valueOf(String.valueOf(payload.get("teacherId")));
        } catch (DateTimeParseException | NumberFormatException ignored) {
            return ResponseEntity.badRequest().body(Map.of("error", "A valid leave date and teacherId are required."));
        }
        Teacher teacher = teacherRepository.findById(teacherId).orElse(null);
        if (teacher == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faculty profile not found."));
        }

        User actor = authentication != null ? userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null) : null;
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Authenticated user not found."));
        }
        if (actor.getRole() == Role.ROLE_FACULTY
                && (teacher.getUser() == null || !teacher.getUser().getId().equals(actor.getId()))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Faculty can only submit leave for their own account."));
        }

        LocalDate today = LocalDate.now(resolveZone());
        if (actor.getRole() == Role.ROLE_FACULTY && date.isBefore(today)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Past finished dates cannot be selected for leave. Faculty can only apply for leave on today or future working dates."));
        }

        String holidayReason = getAcademicHolidayReason(date, teacher);
        if (holidayReason != null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Leave / Mark Unavailable is disabled on " + holidayReason + " (" + date + ") per active Academic Calendar."));
        }

        FacultyLeave leave = saveOrUpdateLeave(teacher, date, payload.get("reason"), actor);
        return ResponseEntity.ok(toResponse(leave));
    }

    @PostMapping("/batch")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> markLongLeave(@RequestBody Map<String, Object> payload, Authentication authentication) {
        Long teacherId;
        try {
            teacherId = Long.valueOf(String.valueOf(payload.get("teacherId")));
        } catch (NumberFormatException ignored) {
            return ResponseEntity.badRequest().body(Map.of("error", "A valid teacherId is required."));
        }
        Teacher teacher = teacherRepository.findById(teacherId).orElse(null);
        if (teacher == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Faculty profile not found."));
        }

        User actor = authentication != null ? userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null) : null;
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Authenticated user not found."));
        }
        if (actor.getRole() == Role.ROLE_FACULTY
                && (teacher.getUser() == null || !teacher.getUser().getId().equals(actor.getId()))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Faculty can only submit leave for their own account."));
        }

        LocalDate today = LocalDate.now(resolveZone());
        java.util.Set<LocalDate> targetDates = new java.util.LinkedHashSet<>();
        java.util.List<String> skippedHolidayReasons = new java.util.ArrayList<>();
        Object datesObj = payload.get("dates");
        if (datesObj instanceof List<?> rawDates && !rawDates.isEmpty()) {
            for (Object d : rawDates) {
                try {
                    LocalDate parsed = LocalDate.parse(String.valueOf(d).trim());
                    if (actor.getRole() == Role.ROLE_FACULTY && parsed.isBefore(today)) {
                        return ResponseEntity.badRequest()
                                .body(Map.of("error", "Past finished dates cannot be selected for leave. Faculty can only apply for leave on today or future working dates."));
                    }
                    String holReason = getAcademicHolidayReason(parsed, teacher);
                    if (holReason != null) {
                        skippedHolidayReasons.add(parsed + ": " + holReason);
                    } else {
                        targetDates.add(parsed);
                    }
                } catch (DateTimeParseException ignored) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Invalid leave date in dates list: " + d));
                }
            }
        } else {
            LocalDate fromDate;
            LocalDate toDate;
            try {
                fromDate = LocalDate.parse(String.valueOf(payload.get("fromDate")));
                toDate = payload.get("toDate") != null && !String.valueOf(payload.get("toDate")).isBlank()
                        ? LocalDate.parse(String.valueOf(payload.get("toDate")))
                        : fromDate;
            } catch (DateTimeParseException ignored) {
                return ResponseEntity.badRequest().body(Map.of("error", "Valid fromDate/toDate or dates list are required."));
            }
            if (toDate.isBefore(fromDate)) {
                return ResponseEntity.badRequest().body(Map.of("error", "To Date cannot be earlier than From Date."));
            }
            if (actor.getRole() == Role.ROLE_FACULTY && fromDate.isBefore(today)) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Past finished dates cannot be selected for leave. Faculty can only apply for leave on today or future working dates."));
            }
            if (java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) > 60) {
                return ResponseEntity.badRequest().body(Map.of("error", "Leave range cannot exceed 60 days at once."));
            }
            for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
                String holReason = getAcademicHolidayReason(d, teacher);
                if (holReason != null) {
                    skippedHolidayReasons.add(d + ": " + holReason);
                } else {
                    targetDates.add(d);
                }
            }
        }

        if (targetDates.isEmpty()) {
            String errMsg = skippedHolidayReasons.isEmpty()
                    ? "No valid working dates selected for leave."
                    : "Selected date(s) fall on Academic Calendar holiday (" + skippedHolidayReasons.get(0) + "). Leave / Mark Unavailable is disabled on holidays.";
            return ResponseEntity.badRequest().body(Map.of("error", errMsg));
        }

        Object reasonObj = payload.get("reason");
        List<Map<String, Object>> saved = new java.util.ArrayList<>();
        for (LocalDate d : targetDates) {
            saved.add(toResponse(saveOrUpdateLeave(teacher, d, reasonObj, actor)));
        }
        return ResponseEntity.ok(Map.of("count", saved.size(), "leaves", saved));
    }

    private java.util.Set<Integer> resolveTeacherTaughtYears(Teacher teacher, LocalDate date) {
        java.util.Set<Integer> years = new java.util.LinkedHashSet<>();
        if (teacher == null || academicCalendarService == null || timetableRepository == null) {
            return years;
        }
        String dayName = date != null
                ? date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                : "";
        List<TimetableEntry> allEntries = timetableRepository.findAll();
        for (TimetableEntry e : allEntries) {
            if (e == null || e.getSection() == null || e.getSection().getSectionName() == null) continue;
            boolean matchesTeacher = (e.getTeacher() != null && Objects.equals(e.getTeacher().getId(), teacher.getId()))
                    || (e.getAssignedFaculty() != null && teacher.getDisplayName() != null
                            && e.getAssignedFaculty().trim().equalsIgnoreCase(teacher.getDisplayName().trim()))
                    || (e.getAssignedFaculty() != null && teacher.getFirstName() != null
                            && e.getAssignedFaculty().trim().equalsIgnoreCase(teacher.getFirstName().trim()));
            if (!matchesTeacher) continue;
            if (!dayName.isEmpty() && e.getDay() != null && !dayName.equalsIgnoreCase(e.getDay().trim())) continue;
            Integer yr = AcademicCalendarService.extractStudyYearFromSection(e.getSection().getSectionName());
            if (yr != null) years.add(yr);
        }
        if (years.isEmpty() && !dayName.isEmpty()) {
            for (TimetableEntry e : allEntries) {
                if (e == null || e.getSection() == null || e.getSection().getSectionName() == null) continue;
                boolean matchesTeacher = (e.getTeacher() != null && Objects.equals(e.getTeacher().getId(), teacher.getId()))
                        || (e.getAssignedFaculty() != null && teacher.getDisplayName() != null
                                && e.getAssignedFaculty().trim().equalsIgnoreCase(teacher.getDisplayName().trim()));
                if (!matchesTeacher) continue;
                Integer yr = AcademicCalendarService.extractStudyYearFromSection(e.getSection().getSectionName());
                if (yr != null) years.add(yr);
            }
        }
        return years;
    }

    private String getAcademicHolidayReason(LocalDate date, Teacher teacher) {
        if (date == null) return null;
        if (academicCalendarService != null) {
            var activeCal = academicCalendarService.getActiveCalendar().orElse(null);
            if (activeCal != null) {
                java.util.Set<Integer> taughtYears = resolveTeacherTaughtYears(teacher, date);
                Map<String, Object> eval = academicCalendarService.evaluateWorkingDayForTeacherYears(activeCal, date, taughtYears);
                if (!Boolean.TRUE.equals(eval.get("workingDay"))) {
                    return String.valueOf(eval.getOrDefault("reason", "Holiday"));
                }
                return null;
            }
        }
        if (date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) {
            return "Sunday Holiday";
        }
        return null;
    }

    private FacultyLeave saveOrUpdateLeave(Teacher teacher, LocalDate date, Object reasonObj, User actor) {
        FacultyLeave leave = leaveRepository.findByDateAndTeacherId(date, teacher.getId())
                .orElseGet(FacultyLeave::new);
        leave.setTeacher(teacher);
        leave.setDate(date);
        leave.setReason(reasonObj != null ? reasonObj.toString().trim() : "");
        leave.setCreatedBy(actor.getUsername());
        if (leave.getCreatedAt() == null) {
            leave.setCreatedAt(LocalDateTime.now());
        }
        if (actor.getRole() == Role.ROLE_ADMIN) {
            leave.setApprovalStatus("APPROVED");
            leave.setApprovedBy(actor.getUsername());
            leave.setApprovedAt(LocalDateTime.now());
            leave.setApprovalRemarks("");
        } else {
            leave.setApprovalStatus("PENDING");
            leave.setApprovedBy(null);
            leave.setApprovedAt(null);
            leave.setApprovalRemarks("");
        }
        return leaveRepository.save(leave);
    }

    @PostMapping("/approve")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> approveLeaves(@RequestBody Map<String, Object> payload, Authentication authentication) {
        return handleApprovalDecision(payload, authentication, "APPROVED");
    }

    @PostMapping("/reject")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> rejectLeaves(@RequestBody Map<String, Object> payload, Authentication authentication) {
        return handleApprovalDecision(payload, authentication, "REJECTED");
    }

    private ResponseEntity<?> handleApprovalDecision(
            Map<String, Object> payload,
            Authentication authentication,
            String targetStatus) {
        String adminUsername = authentication != null ? authentication.getName() : "admin";
        String remarks = payload.get("remarks") != null ? payload.get("remarks").toString().trim() : "";

        java.util.Set<Long> leaveIdSet = parseIdSet(payload.get("leaveIds"));
        if (payload.get("leaveId") != null) {
            try { leaveIdSet.add(Long.valueOf(String.valueOf(payload.get("leaveId")))); } catch (NumberFormatException ignored) { /* ignored */ }
        }
        java.util.Set<Long> subIdSet = parseIdSet(payload.get("substitutionIds"));

        Long teacherId = null;
        if (payload.get("teacherId") != null && !String.valueOf(payload.get("teacherId")).isBlank()) {
            try { teacherId = Long.valueOf(String.valueOf(payload.get("teacherId"))); } catch (NumberFormatException ignored) { /* ignored */ }
        }

        List<FacultyLeave> leavesToUpdate = new java.util.ArrayList<>();
        if (!leaveIdSet.isEmpty()) {
            leavesToUpdate.addAll(leaveRepository.findAllById(leaveIdSet));
        } else if (teacherId != null) {
            leavesToUpdate.addAll(leaveRepository.findByTeacherIdOrderByDateAsc(teacherId));
        }

        Object datesObj = payload.get("dates");
        if (datesObj instanceof List<?> rawDates && !rawDates.isEmpty()) {
            java.util.Set<LocalDate> filterDates = new java.util.HashSet<>();
            for (Object d : rawDates) {
                try { filterDates.add(LocalDate.parse(String.valueOf(d).trim())); } catch (DateTimeParseException ignored) { /* ignored */ }
            }
            if (!filterDates.isEmpty()) {
                leavesToUpdate.removeIf(lv -> lv.getDate() == null || !filterDates.contains(lv.getDate()));
            }
        }

        LocalDateTime now = LocalDateTime.now();
        List<Map<String, Object>> updatedLeaves = new java.util.ArrayList<>();
        java.util.Map<Long, Teacher> teachersById = new java.util.LinkedHashMap<>();
        java.util.Map<Long, List<LocalDate>> datesByTeacherId = new java.util.LinkedHashMap<>();

        for (FacultyLeave lv : leavesToUpdate) {
            lv.setApprovalStatus(targetStatus);
            lv.setApprovedBy(adminUsername);
            lv.setApprovedAt(now);
            lv.setApprovalRemarks(remarks);
            FacultyLeave saved = leaveRepository.save(lv);
            updatedLeaves.add(toResponse(saved));
            if (saved.getTeacher() != null && saved.getTeacher().getId() != null && saved.getDate() != null) {
                Long tid = saved.getTeacher().getId();
                teachersById.putIfAbsent(tid, saved.getTeacher());
                datesByTeacherId.computeIfAbsent(tid, k -> new java.util.ArrayList<>()).add(saved.getDate());
            }
        }

        // Approve or reject associated Substitution records as well
        int updatedSubsCount = 0;
        if (substitutionRepository != null) {
            List<Substitution> allSubs = substitutionRepository.findAll();
            java.util.Set<String> processedApprovedSlots = new java.util.HashSet<>();
            for (Substitution sub : allSubs) {
                if (sub.getId() != null && !substitutionRepository.existsById(sub.getId())) {
                    continue;
                }
                boolean explicitMatch = subIdSet.contains(sub.getId());
                boolean implicitMatch = false;
                String curStatus = sub.getApprovalStatus() != null ? sub.getApprovalStatus().trim().toUpperCase(Locale.ROOT) : "PENDING";
                boolean isPendingLike = curStatus.isEmpty() || "PENDING".equals(curStatus);
                if (!explicitMatch && isPendingLike && sub.getDate() != null) {
                    for (Map.Entry<Long, List<LocalDate>> entry : datesByTeacherId.entrySet()) {
                        Teacher dtTeacher = teachersById.get(entry.getKey());
                        if (dtTeacher != null && entry.getValue().contains(sub.getDate())
                                && matchesTeacherName(dtTeacher, sub.getOriginalFaculty())) {
                            implicitMatch = true;
                            break;
                        }
                    }
                }
                if (explicitMatch || implicitMatch) {
                    String slotKey = (sub.getDate() != null ? sub.getDate().toString() : "")
                            + "|" + (sub.getSectionName() != null ? sub.getSectionName().trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ") : "")
                            + "|" + String.valueOf(sub.getPeriodIndex());
                    if ("APPROVED".equals(targetStatus) && !explicitMatch && processedApprovedSlots.contains(slotKey)) {
                        continue;
                    }
                    sub.setApprovalStatus(targetStatus);
                    sub.setApprovedBy(adminUsername);
                    sub.setApprovedAt(now);
                    sub.setApprovalRemarks(remarks);
                    Substitution savedSub = substitutionRepository.save(sub);
                    updatedSubsCount++;
                    if ("APPROVED".equals(targetStatus)) {
                        processedApprovedSlots.add(slotKey);
                    }
                    if (timetableOperationsService != null && "APPROVED".equals(targetStatus)) {
                        timetableOperationsService.dismissCompetingCoverageAndSubstitutions(
                                savedSub.getDate(),
                                savedSub.getSectionName(),
                                savedSub.getPeriodIndex(),
                                null,
                                savedSub.getId(),
                                savedSub.getSubstituteFaculty());
                    }
                    if (periodNotificationRepository != null && "APPROVED".equals(targetStatus)
                            && savedSub.getDate() != null && savedSub.getOriginalFaculty() != null) {
                        int pNum = savedSub.getPeriodIndex() != null ? savedSub.getPeriodIndex() + 1 : 0;
                        String subSec = savedSub.getSectionName() != null ? savedSub.getSectionName().trim() : "";
                        // Replace any stale OPEN/leave period notification for this slot with the approved substitution alert
                        if (pNum > 0 && !subSec.isEmpty()) {
                            for (PeriodNotification existingNotif : periodNotificationRepository.findAll()) {
                                if (savedSub.getDate().equals(existingNotif.getDate())
                                        && "leave".equalsIgnoreCase(String.valueOf(existingNotif.getSource()))
                                        && existingNotif.getPeriodIndex() != null
                                        && existingNotif.getPeriodIndex() == pNum
                                        && existingNotif.getSectionName() != null
                                        && subSec.equalsIgnoreCase(existingNotif.getSectionName().trim())) {
                                    periodNotificationRepository.delete(existingNotif);
                                }
                            }
                        }
                        // Ensure the substitute faculty also gets an explicit approval notification (expires after date ends)
                        String subStaffName = savedSub.getSubstituteFaculty();
                        if (subStaffName != null && !subStaffName.isBlank()) {
                            PeriodNotification subAppNotif = new PeriodNotification();
                            subAppNotif.setDate(savedSub.getDate());
                            subAppNotif.setDay(savedSub.getDay() != null ? savedSub.getDay()
                                    : savedSub.getDate().getDayOfWeek().name().charAt(0) + savedSub.getDate().getDayOfWeek().name().substring(1).toLowerCase(Locale.ROOT));
                            subAppNotif.setPeriodIndex(pNum);
                            subAppNotif.setSectionName(subSec);
                            subAppNotif.setOriginalFaculty(savedSub.getOriginalFaculty());
                            subAppNotif.setStaff(subStaffName);
                            subAppNotif.setReason("Your coverage for Period " + (pNum > 0 ? pNum : 1)
                                    + (subSec.isEmpty() ? "" : " (" + subSec + ")")
                                    + " on " + savedSub.getDate() + " is approved by Admin.");
                            subAppNotif.setSource("sub_approved");
                            periodNotificationRepository.save(subAppNotif);
                        }
                    }
                    if (periodNotificationRepository != null && explicitMatch && datesByTeacherId.isEmpty() && sub.getOriginalFaculty() != null) {
                        LocalDate d = sub.getDate();
                        saveApprovalNotification(sub.getOriginalFaculty(), d, d, targetStatus, remarks);
                    }
                }
            }
        }

        // Persist return notification for the applied faculty alone (expires automatically after max leave date)
        if (periodNotificationRepository != null) {
            for (Map.Entry<Long, List<LocalDate>> entry : datesByTeacherId.entrySet()) {
                Teacher t = teachersById.get(entry.getKey());
                if (t == null) continue;
                List<LocalDate> dList = entry.getValue().stream().sorted().toList();
                LocalDate minDate = dList.get(0);
                LocalDate maxDate = dList.get(dList.size() - 1);
                String staffName = t.getDisplayName() != null && !t.getDisplayName().isBlank()
                        ? t.getDisplayName()
                        : (t.getName() != null ? t.getName() : "");
                saveApprovalNotification(staffName, minDate, maxDate, targetStatus, remarks);
            }
        }

        return ResponseEntity.ok(Map.of(
                "approvalStatus", targetStatus,
                "updatedLeavesCount", updatedLeaves.size(),
                "updatedSubstitutionsCount", updatedSubsCount,
                "leaves", updatedLeaves
        ));
    }

    private void saveApprovalNotification(
            String facultyName,
            LocalDate fromDate,
            LocalDate toDate,
            String targetStatus,
            String remarks) {
        if (periodNotificationRepository == null || facultyName == null || facultyName.isBlank() || toDate == null) return;
        LocalDate effectiveStart = fromDate != null ? fromDate : toDate;
        boolean hadPriorApproval = timetableOperationsService != null
                && timetableOperationsService.replaceLeaveDecisionNotifications(effectiveStart, toDate, facultyName);
        String dateSummary = fromDate != null && !fromDate.equals(toDate)
                ? fromDate + " to " + toDate
                : toDate.toString();
        String msg = "APPROVED".equals(targetStatus)
                ? ((hadPriorApproval
                        ? "Your Leave / Sub Form approved by Admin (" + dateSummary + ") has been updated."
                        : "Your leave (" + dateSummary + ") is approved by Admin.")
                    + (remarks != null && !remarks.isBlank() ? " Note: " + remarks : ""))
                : ("Your leave (" + dateSummary + ") was declined by Admin." + (remarks != null && !remarks.isBlank() ? " Reason: " + remarks : ""));

        PeriodNotification notif = new PeriodNotification();
        notif.setDate(toDate);
        notif.setDay(toDate.getDayOfWeek().name().charAt(0) + toDate.getDayOfWeek().name().substring(1).toLowerCase(Locale.ROOT));
        notif.setPeriodIndex(0);
        notif.setSectionName("");
        notif.setOriginalFaculty(facultyName);
        notif.setStaff(facultyName);
        notif.setReason(msg);
        notif.setSource("APPROVED".equals(targetStatus) ? "leave_approved" : "leave_rejected");
        periodNotificationRepository.save(notif);
    }

    private static java.util.Set<Long> parseIdSet(Object rawObj) {
        java.util.Set<Long> set = new java.util.LinkedHashSet<>();
        if (rawObj instanceof List<?> list) {
            for (Object o : list) {
                try { set.add(Long.valueOf(String.valueOf(o).trim())); } catch (NumberFormatException ignored) { /* ignored */ }
            }
        }
        return set;
    }

    private static boolean exactOrTokenMatchName(String a, String b) {
        String na = (a == null ? "" : a).trim().toLowerCase(Locale.ROOT)
                .replaceAll("^(dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s+", "")
                .replace(".", " ")
                .replaceAll("\\s+", " ").trim();
        String nb = (b == null ? "" : b).trim().toLowerCase(Locale.ROOT)
                .replaceAll("^(dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s+", "")
                .replace(".", " ")
                .replaceAll("\\s+", " ").trim();
        if (na.isEmpty() || nb.isEmpty()) return false;
        if (na.equals(nb)) return true;
        String[] ta = na.split(" ");
        String[] tb = nb.split(" ");
        if (ta.length == tb.length && ta.length >= 2) {
            java.util.Arrays.sort(ta);
            java.util.Arrays.sort(tb);
            return java.util.Arrays.equals(ta, tb);
        }
        return false;
    }

    private static boolean matchesTeacherName(Teacher teacher, String candidate) {
        if (teacher == null || candidate == null || candidate.isBlank()) return false;
        String cRaw = candidate.trim();
        String cNorm = cRaw.toLowerCase(Locale.ROOT).replaceAll("^(dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s+", "").replaceAll("\\s+", " ");
        String full = (((teacher.getFirstName() != null ? teacher.getFirstName() : "") + " "
                + (teacher.getLastName() != null && !".".equals(teacher.getLastName().trim()) ? teacher.getLastName() : "")).trim()).toLowerCase(Locale.ROOT)
                .replaceAll("^(dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s+", "").replaceAll("\\s+", " ");
        String disp = (teacher.getDisplayName() != null ? teacher.getDisplayName() : "").trim().toLowerCase(Locale.ROOT)
                .replaceAll("^(dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s+", "").replaceAll("\\s+", " ");
        if (!full.isEmpty() && (cNorm.equals(full) || exactOrTokenMatchName(cRaw, full))) return true;
        if (!disp.isEmpty() && (cNorm.equals(disp) || exactOrTokenMatchName(cRaw, disp))) return true;
        return teacher.getEmployeeId() != null && cRaw.equalsIgnoreCase(teacher.getEmployeeId().trim());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> cancelLeave(@PathVariable Long id, Authentication authentication) {
        FacultyLeave leave = leaveRepository.findById(id).orElse(null);
        if (leave == null) {
            return ResponseEntity.notFound().build();
        }
        User actor = authentication != null ? userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null) : null;
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Authenticated user not found."));
        }
        if (actor.getRole() == Role.ROLE_FACULTY
                && (leave.getTeacher() == null
                        || leave.getTeacher().getUser() == null
                        || !Objects.equals(leave.getTeacher().getUser().getId(), actor.getId()))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Faculty can only cancel their own leave."));
        }
        if (actor.getRole() == Role.ROLE_FACULTY && isLeaveCancellationExpired(leave)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Leave can no longer be cancelled once your scheduled period on this date has ended."));
        }
        Teacher leaveTeacher = leave.getTeacher();
        LocalDate leaveDate = leave.getDate();
        if (leaveTeacher != null && leaveDate != null) {
            if (substitutionRepository != null) {
                for (Substitution sub : substitutionRepository.findAll()) {
                    if (leaveDate.equals(sub.getDate()) && matchesTeacherName(leaveTeacher, sub.getOriginalFaculty())) {
                        substitutionRepository.delete(sub);
                    }
                }
            }
            if (coverageRequestRepository != null) {
                for (CoverageRequest req : coverageRequestRepository.findAll()) {
                    if (leaveDate.equals(req.getDate()) && matchesTeacherName(leaveTeacher, req.getAbsentStaff())) {
                        coverageRequestRepository.delete(req);
                    }
                }
            }
            if (periodNotificationRepository != null) {
                for (PeriodNotification n : periodNotificationRepository.findAll()) {
                    if (leaveDate.equals(n.getDate()) && n.getSource() != null) {
                        String src = n.getSource().trim().toLowerCase(Locale.ROOT);
                        if (("leave".equals(src) || "substitution".equals(src)
                                || "leave_approved".equals(src) || "leave_rejected".equals(src)
                                || "sub_approved".equals(src))
                                && matchesTeacherName(leaveTeacher, n.getOriginalFaculty())) {
                            periodNotificationRepository.delete(n);
                        }
                    }
                }
            }
        }
        leaveRepository.delete(leave);
        return ResponseEntity.noContent().build();
    }

    boolean isLeaveCancellationExpired(FacultyLeave leave) {
        java.time.ZoneId zone = resolveZone();
        return isLeaveCancellationExpiredAt(leave, LocalDate.now(zone), LocalTime.now(zone));
    }

    boolean isLeaveCancellationExpiredAt(FacultyLeave leave, LocalDate currentDate, LocalTime currentTime) {
        if (leave == null || leave.getDate() == null) return false;
        if (leave.getDate().isBefore(currentDate)) return true;
        if (leave.getDate().isAfter(currentDate) || leave.getTeacher() == null) return false;

        List<LocalTime> periodEndTimes = new java.util.ArrayList<>();
        String dayName = currentDate.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        List<TimetableEntry> teacherEntries = facultyTimetableSyncService != null
                ? facultyTimetableSyncService.findActiveEntriesForTeacher(leave.getTeacher())
                : (timetableRepository != null ? timetableRepository.findByTeacherId(leave.getTeacher().getId()) : List.of());
        teacherEntries.stream()
                .filter(entry -> entry.getDay() != null && dayName.equalsIgnoreCase(entry.getDay().trim()))
                .map(TimetableEntry::getTimeSlot)
                .filter(Objects::nonNull)
                .map(slot -> parsePeriodEndTime(slot.getEndTime()))
                .filter(Objects::nonNull)
                .forEach(periodEndTimes::add);
        LocalTime[] fallbackEndTimes = new LocalTime[] {
                LocalTime.of(9, 40),
                LocalTime.of(10, 40),
                LocalTime.of(12, 0),
                LocalTime.of(13, 0),
                LocalTime.of(14, 30),
                LocalTime.of(15, 20),
                LocalTime.of(16, 10)
        };
        if (substitutionRepository != null) {
            for (Substitution sub : substitutionRepository.findAll()) {
                if (leave.getDate().equals(sub.getDate())
                        && matchesTeacherName(leave.getTeacher(), sub.getOriginalFaculty())
                        && sub.getPeriodIndex() != null
                        && sub.getPeriodIndex() >= 0
                        && sub.getPeriodIndex() < fallbackEndTimes.length) {
                    periodEndTimes.add(fallbackEndTimes[sub.getPeriodIndex()]);
                }
            }
        }
        if (coverageRequestRepository != null) {
            for (CoverageRequest req : coverageRequestRepository.findAll()) {
                if (leave.getDate().equals(req.getDate())
                        && matchesTeacherName(leave.getTeacher(), req.getAbsentStaff())
                        && req.getPeriodIndex() != null
                        && req.getPeriodIndex() >= 0
                        && req.getPeriodIndex() < fallbackEndTimes.length) {
                    periodEndTimes.add(fallbackEndTimes[req.getPeriodIndex()]);
                }
            }
        }

        return periodEndTimes.stream()
                .min(LocalTime::compareTo)
                .map(endTime -> !currentTime.isBefore(endTime))
                .orElse(false);
    }

    private static LocalTime parsePeriodEndTime(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().replace('.', ':').toUpperCase(Locale.ENGLISH);
        boolean hasMeridiem = normalized.endsWith("AM") || normalized.endsWith("PM");
        for (DateTimeFormatter formatter : List.of(
                DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH),
                DateTimeFormatter.ofPattern("H:mm", Locale.ENGLISH),
                DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH))) {
            try {
                LocalTime parsed = LocalTime.parse(normalized, formatter);
                if (!hasMeridiem && parsed.getHour() >= 1 && parsed.getHour() <= 7) {
                    return parsed.plusHours(12);
                }
                return parsed;
            } catch (DateTimeParseException ignored) {
                // Try the next supported timetable time format.
            }
        }
        return null;
    }

    private Map<String, Object> toResponse(FacultyLeave leave) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", leave.getId());
        Teacher t = leave.getTeacher();
        response.put("teacherId", t != null ? t.getId() : null);
        response.put("staffName", t != null
                ? (t.getDisplayName() != null ? t.getDisplayName() : t.getName())
                : "");
        response.put("date", leave.getDate());
        response.put("reason", leave.getReason() != null ? leave.getReason() : "");
        response.put("createdBy", leave.getCreatedBy() != null ? leave.getCreatedBy() : "");
        response.put("createdAt", leave.getCreatedAt());
        response.put("approvalStatus", leave.getApprovalStatus() != null ? leave.getApprovalStatus() : "APPROVED");
        response.put("approvedBy", leave.getApprovedBy() != null ? leave.getApprovedBy() : "");
        response.put("approvedAt", leave.getApprovedAt());
        response.put("approvalRemarks", leave.getApprovalRemarks() != null ? leave.getApprovalRemarks() : "");
        return response;
    }
}
