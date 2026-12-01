package com.smarttimetable.student.controller;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.admin.repository.TimeSlotRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.faculty.service.TemporaryTimetableService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/student/dashboard")
@CrossOrigin(origins = "*")
public class StudentDashboardController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TimetableRepository timetableRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private TemporaryTimetableService temporaryTimetableService;

    @GetMapping("/current")
    public ResponseEntity<?> getCurrentTimetable(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }

        String username = authentication.getName();
        User user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "User not found"));
        }

        Student student = studentRepository.findByUserId(user.getId()).orElse(null);
        if (student == null || student.getSection() == null) {
            return ResponseEntity.badRequest().body(Map.of(
                "status", "NO_PROFILE",
                "message", "Your academic class/section is not configured. Please contact the administrator."
            ));
        }

        Section section = student.getSection();
        
        LocalDate today = temporaryTimetableService.collegeToday();
        String currentDay = today.getDayOfWeek().name();
        String dayFormatted = currentDay.substring(0, 1).toUpperCase() + currentDay.substring(1).toLowerCase(); // e.g., "Monday"
        
        LocalTime currentTime = LocalTime.now(temporaryTimetableService.getCollegeZone());

        List<TimeSlot> allSlots = timeSlotRepository.findAll();
        // Sort by parsed start time
        allSlots.sort(Comparator.comparing(slot -> parseTime(slot.getStartTime())));

        Integer targetSem = student.getSemester() != null ? student.getSemester() : section.getSemester();
        List<TimetableEntry> sectionEntries = timetableRepository.findBySectionId(section.getId()).stream()
                .filter(e -> targetSem == null || Objects.equals(e.getSemester(), targetSem))
                .collect(Collectors.toList());
        List<TimetableEntry> todayEntries = sectionEntries.stream()
                .filter(e -> e.getDay().equalsIgnoreCase(dayFormatted))
                .collect(Collectors.toList());

        Map<String, Object> response = new HashMap<>();
        
        Map<String, Object> studentInfo = new HashMap<>();
        studentInfo.put("id", student.getId());
        studentInfo.put("year", resolveYearLabel(student, section));
        studentInfo.put("semester", targetSem);
        String deptCode = (student.getDepartment() != null && student.getDepartment().getCode() != null)
                ? student.getDepartment().getCode()
                : (section.getCourse() != null && section.getCourse().getDepartment() != null
                    ? section.getCourse().getDepartment().getCode()
                    : "CSE");
        studentInfo.put("department", deptCode);
        String secFull = section.getSectionName() != null ? section.getSectionName().trim() : "";
        studentInfo.put("section", secFull.contains(" ") ? secFull.substring(secFull.lastIndexOf(" ") + 1) : secFull);
        studentInfo.put("fullSectionName", secFull);
        response.put("student", studentInfo);
        response.put("awaitingTimetable", sectionEntries.isEmpty());
        
        response.put("date", today.toString());
        response.put("day", dayFormatted);

        Map<String, Object> effectiveToday = temporaryTimetableService.getEffectiveSectionTimetable(section.getId(), today, targetSem);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> effectiveSlots = (List<Map<String, Object>>) effectiveToday.getOrDefault("slots", List.of());
        Map<Integer, Map<String, Object>> effByPeriod = new HashMap<>();
        for (Map<String, Object> slotMap : effectiveSlots) {
            if (slotMap.get("periodNumber") != null) {
                effByPeriod.put(Integer.valueOf(slotMap.get("periodNumber").toString()), slotMap);
            }
        }
        response.put("effectiveSlots", effectiveSlots);
        response.put("upcomingTemporaryChanges", effectiveToday.getOrDefault("upcomingChanges", List.of()));
        response.put("overrideCount", effectiveToday.getOrDefault("overrideCount", 0));

        if (today.getDayOfWeek().name().equals("SUNDAY")) {
            response.put("status", "HOLIDAY");
            response.put("message", "HOLIDAY. No classes scheduled today.");
            return ResponseEntity.ok(response);
        }

        // Determine current period
        Map<String, Object> currentPeriod = null;
        Map<String, Object> nextPeriod = null;
        String status = "BEFORE_COLLEGE";

        if (allSlots.isEmpty()) {
             response.put("status", "HOLIDAY");
             return ResponseEntity.ok(response);
        }

        LocalTime firstStart = parseTime(allSlots.get(0).getStartTime());
        LocalTime lastEnd = parseTime(allSlots.get(allSlots.size() - 1).getEndTime());

        if (currentTime.isBefore(firstStart)) {
            status = "BEFORE_COLLEGE";
            nextPeriod = extractPeriodDetails(allSlots.get(0), todayEntries, effByPeriod);
        } else if (currentTime.isAfter(lastEnd) || currentTime.equals(lastEnd)) {
            status = "AFTER_COLLEGE";
        } else {
            // Find current active slot or break
            for (int i = 0; i < allSlots.size(); i++) {
                TimeSlot slot = allSlots.get(i);
                LocalTime start = parseTime(slot.getStartTime());
                LocalTime end = parseTime(slot.getEndTime());

                if ((currentTime.isAfter(start) || currentTime.equals(start)) && currentTime.isBefore(end)) {
                    currentPeriod = extractPeriodDetails(slot, todayEntries, effByPeriod);
                    status = currentPeriod.get("subject") == null || currentPeriod.get("subject").equals("FREE") 
                        ? "NO_CLASS" 
                        : "CURRENT_PERIOD";
                    
                    if (i + 1 < allSlots.size()) {
                        nextPeriod = extractPeriodDetails(allSlots.get(i + 1), todayEntries, effByPeriod);
                    }
                    break;
                } else if (currentTime.isAfter(end) && i + 1 < allSlots.size()) {
                    TimeSlot nextSlot = allSlots.get(i + 1);
                    LocalTime nextStart = parseTime(nextSlot.getStartTime());
                    if (currentTime.isBefore(nextStart)) {
                        // It's a break
                        status = determineBreakName(end, nextStart);
                        currentPeriod = new HashMap<>();
                        currentPeriod.put("name", status);
                        currentPeriod.put("startTime", slot.getEndTime());
                        currentPeriod.put("endTime", nextSlot.getStartTime());
                        currentPeriod.put("subject", status);
                        nextPeriod = extractPeriodDetails(nextSlot, todayEntries, effByPeriod);
                        break;
                    }
                }
            }
        }

        response.put("status", status);
        response.put("currentPeriod", currentPeriod);
        response.put("nextPeriod", nextPeriod);
        
        // Populate today's timetable
        List<Map<String, Object>> todaySchedule = new ArrayList<>();
        for (TimeSlot slot : allSlots) {
            todaySchedule.add(extractPeriodDetails(slot, todayEntries, effByPeriod));
        }
        response.put("todayTimetable", todaySchedule);

        return ResponseEntity.ok(response);
    }

    private LocalTime parseTime(String timeStr) {
        if (timeStr == null) return LocalTime.MIN;
        timeStr = timeStr.trim().replace(".", ":").toUpperCase();
        try {
            if (timeStr.contains("AM") || timeStr.contains("PM")) {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("hh:mm a", java.util.Locale.US);
                return LocalTime.parse(timeStr, formatter);
            } else {
                return LocalTime.parse(timeStr);
            }
        } catch (java.time.format.DateTimeParseException e) {
            return LocalTime.MIN;
        }
    }

    private String determineBreakName(LocalTime breakStart, LocalTime breakEnd) {
        if (breakStart.getHour() < 12) {
            return "TEA_BREAK";
        } else if (breakStart.getHour() == 12 || (breakStart.getHour() >= 13 && breakStart.getHour() < 15)) {
            return "LUNCH_BREAK";
        } else {
            return "ACTIVITY";
        }
    }

    private Map<String, Object> extractPeriodDetails(TimeSlot slot, List<TimetableEntry> entries, Map<Integer, Map<String, Object>> effByPeriod) {
        Map<String, Object> eff = effByPeriod != null ? effByPeriod.get(slot.getSlotNumber()) : null;
        if (eff != null && Boolean.TRUE.equals(eff.get("isTemporaryOverride"))) {
            Map<String, Object> period = new HashMap<>();
            period.put("name", "Period " + slot.getSlotNumber());
            period.put("startTime", eff.getOrDefault("startTime", slot.getStartTime()));
            period.put("endTime", eff.getOrDefault("endTime", slot.getEndTime()));
            period.put("subject", eff.getOrDefault("effectiveSubject", "FREE"));
            period.put("faculty", eff.getOrDefault("effectiveFaculty", "-"));
            period.put("room", eff.getOrDefault("effectiveVenue", "-"));
            period.put("badgeType", eff.getOrDefault("badgeType", "TEMPORARY CHANGE"));
            period.put("isTemporaryOverride", true);
            return period;
        }
        Map<String, Object> period = new HashMap<>();
        period.put("name", "Period " + slot.getSlotNumber());
        period.put("startTime", slot.getStartTime());
        period.put("endTime", slot.getEndTime());
        
        TimetableEntry entry = entries.stream()
            .filter(e -> e.getTimeSlot().getId().equals(slot.getId()))
            .findFirst()
            .orElse(null);
            
        if (entry != null && entry.getSubject() != null && !entry.getSubject().getSubjectName().equalsIgnoreCase("FREE")) {
            period.put("subject", entry.getSubject().getSubjectName());
            String fac = (entry.getAssignedFaculty() != null && !entry.getAssignedFaculty().trim().isEmpty())
                    ? entry.getAssignedFaculty().trim()
                    : (entry.getTeacher() != null ? entry.getTeacher().getName() : "TBA");
            String venue = (entry.getAssignedVenue() != null && !entry.getAssignedVenue().trim().isEmpty())
                    ? entry.getAssignedVenue().trim()
                    : (entry.getClassroom() != null ? entry.getClassroom().getRoomNumber()
                        : (entry.getLaboratory() != null ? entry.getLaboratory().getLabName() : "TBA"));
            period.put("faculty", fac);
            period.put("room", venue);
        } else {
            period.put("subject", "FREE");
        }
        return period;
    }

    private String resolveYearLabel(Student student, Section section) {
        Integer sem = student.getSemester() != null ? student.getSemester() : section.getSemester();
        if (section.getYear() != null) return String.valueOf(section.getYear());
        if (sem != null) return String.valueOf((sem + 1) / 2);
        if (section.getSectionName() != null) {
            String first = section.getSectionName().trim().split("\\s+")[0].toUpperCase();
            if (first.equals("I")) return "1";
            if (first.equals("II")) return "2";
            if (first.equals("III")) return "3";
            if (first.equals("IV")) return "4";
        }
        return "II";
    }
}
