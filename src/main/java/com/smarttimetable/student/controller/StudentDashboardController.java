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

        List<TimeSlot> rawSlots = timeSlotRepository.findAll();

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

        List<TimeSlot> allSlots = selectActiveStudentSlots(rawSlots, todayEntries, effByPeriod);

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

    private List<TimeSlot> selectActiveStudentSlots(
            List<TimeSlot> rawSlots,
            List<TimetableEntry> todayEntries,
            Map<Integer, Map<String, Object>> effByPeriod) {
        if (rawSlots == null || rawSlots.isEmpty()) return Collections.emptyList();

        // Collect unique slots by slotNumber (1..7 always included as official college timetable grid)
        Map<Integer, TimeSlot> byNum = new LinkedHashMap<>();
        List<TimeSlot> sortedRaw = new ArrayList<>(rawSlots);
        sortedRaw.sort(Comparator.comparing(s -> s.getSlotNumber() != null ? s.getSlotNumber() : 999));

        List<TimeSlot> selected = new ArrayList<>();
        for (TimeSlot s : sortedRaw) {
            Integer num = s.getSlotNumber();
            if (num == null || byNum.containsKey(num)) continue;
            if (num >= 1 && num <= 7) {
                byNum.put(num, s);
                selected.add(s);
            }
        }

        // Only include extra slots (8 = ACT, 9+) if scheduled for this student today AND non-overlapping with P1..P7
        for (TimeSlot s : sortedRaw) {
            Integer num = s.getSlotNumber();
            if (num == null || num < 8 || byNum.containsKey(num)) continue;

            boolean hasScheduledClass = todayEntries.stream().anyMatch(e ->
                    e.getTimeSlot() != null && Objects.equals(e.getTimeSlot().getId(), s.getId())
                            && e.getSubject() != null
                            && !"FREE".equalsIgnoreCase(String.valueOf(e.getSubject().getSubjectName()).trim()));
            boolean hasTempOverride = effByPeriod != null && effByPeriod.containsKey(num)
                    && Boolean.TRUE.equals(effByPeriod.get(num).get("isTemporaryOverride"));
            if (!hasScheduledClass && !hasTempOverride) continue;

            LocalTime st = parseTime(s.getStartTime());
            LocalTime en = parseTime(s.getEndTime());
            boolean overlapsCore = selected.stream().anyMatch(core -> {
                LocalTime cst = parseTime(core.getStartTime());
                LocalTime cen = parseTime(core.getEndTime());
                return st.isBefore(cen) && en.isAfter(cst);
            });
            if (!overlapsCore) {
                byNum.put(num, s);
                selected.add(s);
            }
        }

        selected.sort(Comparator.comparing(slot -> parseTime(slot.getStartTime())));
        return selected;
    }

    private LocalTime parseTime(String timeStr) {
        if (timeStr == null) return LocalTime.MIN;
        String cleaned = timeStr.trim().replace(".", ":").toUpperCase(Locale.US);
        try {
            if (cleaned.contains("AM") || cleaned.contains("PM")) {
                DateTimeFormatter fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US);
                return LocalTime.parse(cleaned, fmt);
            } else {
                DateTimeFormatter fmt24 = DateTimeFormatter.ofPattern("H:mm", Locale.US);
                return LocalTime.parse(cleaned, fmt24);
            }
        } catch (DateTimeParseException e) {
            return LocalTime.MIN;
        }
    }

    private String formatDisplayTime(String rawTime) {
        LocalTime t = parseTime(rawTime);
        if (t.equals(LocalTime.MIN) && (rawTime == null || !rawTime.contains("00:00"))) {
            return rawTime != null ? rawTime : "--:--";
        }
        return t.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US));
    }

    private String slotDisplayName(TimeSlot slot) {
        if (slot == null || slot.getSlotNumber() == null) return "Period";
        if (slot.getSlotNumber() == 8) return "Activity (ACT)";
        return "Period " + slot.getSlotNumber();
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
            period.put("name", slotDisplayName(slot));
            period.put("startTime", formatDisplayTime(String.valueOf(eff.getOrDefault("startTime", slot.getStartTime()))));
            period.put("endTime", formatDisplayTime(String.valueOf(eff.getOrDefault("endTime", slot.getEndTime()))));
            period.put("subject", eff.getOrDefault("effectiveSubject", "FREE"));
            period.put("faculty", eff.getOrDefault("effectiveFaculty", "-"));
            period.put("room", eff.getOrDefault("effectiveVenue", "-"));
            period.put("badgeType", eff.getOrDefault("badgeType", "TEMPORARY CHANGE"));
            period.put("isTemporaryOverride", true);
            return period;
        }
        Map<String, Object> period = new HashMap<>();
        period.put("name", slotDisplayName(slot));
        period.put("startTime", formatDisplayTime(slot.getStartTime()));
        period.put("endTime", formatDisplayTime(slot.getEndTime()));
        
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
