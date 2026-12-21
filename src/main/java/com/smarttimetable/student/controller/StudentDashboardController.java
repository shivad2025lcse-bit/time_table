package com.smarttimetable.student.controller;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.common.util.AcademicYearUtils;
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

    @Autowired(required = false)
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @Autowired(required = false)
    private SectionSemesterTimetableRepository sectionSemesterTimetableRepository;

    @Autowired(required = false)
    private com.smarttimetable.faculty.repository.TeacherRepository teacherRepository;

    @GetMapping("/current")
    public ResponseEntity<?> getCurrentTimetable(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }

        String username = authentication.getName();
        User user = userRepository.findByUsername(username)
                .or(() -> userRepository.findByUsernameIgnoreCase(username))
                .orElse(null);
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
        String dayFormatted = currentDay.substring(0, 1).toUpperCase(Locale.ROOT) + currentDay.substring(1).toLowerCase(Locale.ROOT); // e.g., "Monday"
        
        LocalTime currentTime = LocalTime.now(temporaryTimetableService.getCollegeZone());

        List<TimeSlot> rawSlots = timeSlotRepository.findAll();

        AcademicYearUtils.ResolvedSectionTarget resolvedTarget = AcademicYearUtils.resolveForSectionAndSemester(
                section,
                student.getSemester(),
                student.getAcademicYear(),
                sectionSemesterTimetableRepository
        );
        Integer targetSem = resolvedTarget.semester();
        String targetAy = resolvedTarget.academicYear();
        Integer effBatchStart = student.getBatchStartYear() != null
                ? student.getBatchStartYear()
                : (section.getBatchStartYear() != null
                    ? section.getBatchStartYear()
                    : AcademicYearUtils.batchStartYearFromAcademicYearAndSemester(targetAy, targetSem));
        if (effBatchStart == null && student.getEnrollmentDate() != null) {
            effBatchStart = AcademicYearUtils.deriveBatchStartYear(
                    student.getEnrollmentDate(),
                    AcademicYearUtils.yearOfStudyForSemester(targetSem, section));
        }
        if ((targetAy == null || targetAy.isBlank()) && effBatchStart != null && targetSem != null) {
            targetAy = AcademicYearUtils.academicYearForBatchAndSemester(effBatchStart, targetSem);
        }
        final String effectiveAyFilter = targetAy != null ? targetAy : "";
        List<TimetableEntry> sectionEntries = timetableRepository.findBySectionId(section.getId()).stream()
                .filter(e -> targetSem == null || Objects.equals(e.getSemester(), targetSem))
                .filter(e -> effectiveAyFilter.isEmpty() || e.getAcademicYear() == null || e.getAcademicYear().isBlank()
                        || AcademicYearUtils.academicYearMatches(e.getAcademicYear(), effectiveAyFilter))
                .collect(Collectors.toList());
        List<TimetableEntry> todayEntries = sectionEntries.stream()
                .filter(e -> e.getDay() != null && e.getDay().equalsIgnoreCase(dayFormatted))
                .collect(Collectors.toList());

        Map<String, Object> response = new HashMap<>();
        
        Map<String, Object> studentInfo = new HashMap<>();
        studentInfo.put("id", student.getId());
        studentInfo.put("year", resolveYearLabel(student, section));
        studentInfo.put("semester", targetSem);
        studentInfo.put("academicYear", targetAy);
        if (effBatchStart != null) {
            studentInfo.put("batchStartYear", effBatchStart);
            studentInfo.put("batchEndYear", effBatchStart + 4);
        }
        studentInfo.put("entryType", student.getEntryType() != null ? student.getEntryType() : "REGULAR");
        if (student.getEnrollmentDate() != null) {
            studentInfo.put("enrollmentDate", student.getEnrollmentDate().toString());
        }
        String deptCode = (student.getDepartment() != null && student.getDepartment().getCode() != null)
                ? student.getDepartment().getCode()
                : (section.getCourse() != null && section.getCourse().getDepartment() != null
                    ? section.getCourse().getDepartment().getCode()
                    : "CSE");
        studentInfo.put("department", deptCode);
        String secFull = section.getSectionName() != null ? section.getSectionName().trim() : "";
        studentInfo.put("section", secFull.contains(" ") ? secFull.substring(secFull.lastIndexOf(" ") + 1) : secFull);
        studentInfo.put("fullSectionName", secFull);
        int classStrength = (int) studentRepository.countBySectionId(section.getId());
        studentInfo.put("classStrength", classStrength);
        if (teacherRepository != null && !secFull.isEmpty()) {
            String secNorm = secFull.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
            String classAdvisor = "";
            List<String> classTutors = new ArrayList<>();
            for (com.smarttimetable.faculty.entity.Teacher t : teacherRepository.findAll()) {
                if (t == null) continue;
                String baseName = t.getName() != null ? t.getName().trim() : "";
                if (baseName.isEmpty()) continue;
                String desig = t.getDesignation() != null ? t.getDesignation().trim() : "";
                String formatted = (!desig.isEmpty() && !baseName.contains(desig)) ? (baseName + ", " + desig) : baseName;
                if (classAdvisor.isEmpty() && t.getClassAdvisorFor() != null
                        && t.getClassAdvisorFor().replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT).equals(secNorm)) {
                    classAdvisor = formatted;
                }
                if (t.getTutorFor() != null && !t.getTutorFor().isBlank()) {
                    for (String part : t.getTutorFor().split("[,;|]+")) {
                        if (part.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT).equals(secNorm)) {
                            classTutors.add(formatted);
                            break;
                        }
                    }
                }
            }
            if (!classAdvisor.isEmpty()) studentInfo.put("classAdvisor", classAdvisor);
            if (!classTutors.isEmpty()) studentInfo.put("classTutors", classTutors);
        }
        response.put("student", studentInfo);
        response.put("classStrength", classStrength);
        response.put("semester", targetSem);
        response.put("academicYear", targetAy);
        response.put("awaitingTimetable", sectionEntries.isEmpty());
        
        response.put("date", today.toString());
        response.put("day", dayFormatted);

        Map<String, Object> effectiveToday = temporaryTimetableService.getEffectiveSectionTimetable(section.getId(), today, targetSem, targetAy);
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

        Map<String, Object> layoutPayload = parseSectionLayout(resolvedTarget.layoutJson());
        if (layoutPayload != null) {
            if (layoutPayload.get("columns") != null) response.put("columns", layoutPayload.get("columns"));
            if (layoutPayload.get("headers") != null) response.put("headers", layoutPayload.get("headers"));
        }

        boolean isCalendarHoliday = today.getDayOfWeek().name().equals("SUNDAY")
                || Boolean.TRUE.equals(effectiveToday.get("isHoliday"));
        if (effectiveToday.get("holidayReason") != null) {
            response.put("holidayReason", effectiveToday.get("holidayReason"));
        }
        if (isCalendarHoliday) {
            String hReason = effectiveToday.get("holidayReason") != null
                    ? String.valueOf(effectiveToday.get("holidayReason"))
                    : "HOLIDAY";
            response.put("status", "HOLIDAY");
            response.put("message", hReason + ". No classes scheduled today.");
            response.put("todayTimetable", Collections.emptyList());
            return ResponseEntity.ok(response);
        }

        List<LayoutSlotWindow> dynamicWindows = buildDynamicLayoutWindows(layoutPayload, rawSlots, todayEntries, effByPeriod);
        if (!dynamicWindows.isEmpty()) {
            evaluateDynamicDashboardSchedule(dynamicWindows, currentTime, todayEntries, effByPeriod, response);
            return ResponseEntity.ok(response);
        }

        List<TimeSlot> allSlots = selectActiveStudentSlots(rawSlots, todayEntries, effByPeriod);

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
                    String subjStr = currentPeriod.get("subject") != null ? String.valueOf(currentPeriod.get("subject")).trim() : "";
                    String tempStatus = currentPeriod.get("tempStatus") != null ? String.valueOf(currentPeriod.get("tempStatus")).trim() : "";
                    status = (subjStr.isEmpty() || "FREE".equalsIgnoreCase(subjStr) || "CANCELLED".equalsIgnoreCase(tempStatus))
                        ? "NO_CLASS"
                        : "CURRENT_PERIOD";
                    
                    if (i + 1 < allSlots.size()) {
                        nextPeriod = extractPeriodDetails(allSlots.get(i + 1), todayEntries, effByPeriod);
                    }
                    break;
                } else if (!currentTime.isBefore(end) && i + 1 < allSlots.size()) {
                    TimeSlot nextSlot = allSlots.get(i + 1);
                    LocalTime nextStart = parseTime(nextSlot.getStartTime());
                    if (currentTime.isBefore(nextStart)) {
                        // It's a break
                        status = determineBreakName(end);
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

    private static List<TimeSlot> selectActiveStudentSlots(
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

    private static LocalTime parseTime(String timeStr) {
        if (timeStr == null) return LocalTime.MIN;
        String cleaned = timeStr.trim().replace(".", ":").toUpperCase(Locale.US);
        try {
            if (cleaned.contains("AM") || cleaned.contains("PM")) {
                DateTimeFormatter fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US);
                return LocalTime.parse(cleaned, fmt);
            }
            DateTimeFormatter fmt24 = DateTimeFormatter.ofPattern("H:mm", Locale.US);
            LocalTime t = LocalTime.parse(cleaned, fmt24);
            if (t.getHour() >= 1 && t.getHour() <= 6) {
                return t.plusHours(12);
            }
            return t;
        } catch (DateTimeParseException ignored) {
            return LocalTime.MIN;
        }
    }

    private static String formatDisplayTime(String rawTime) {
        LocalTime t = parseTime(rawTime);
        if (t.equals(LocalTime.MIN) && (rawTime == null || !rawTime.contains("00:00"))) {
            return rawTime != null ? rawTime : "--:--";
        }
        return t.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US));
    }

    private static String slotDisplayName(TimeSlot slot) {
        if (slot == null || slot.getSlotNumber() == null) return "Period";
        if (slot.getSlotNumber() == 8) return "Activity (ACT)";
        return "Period " + slot.getSlotNumber();
    }

    private static String determineBreakName(LocalTime breakStart) {
        if (breakStart.getHour() < 12) {
            return "TEA_BREAK";
        } else if (breakStart.getHour() == 12 || (breakStart.getHour() >= 13 && breakStart.getHour() < 15)) {
            return "LUNCH_BREAK";
        } else {
            return "ACTIVITY";
        }
    }

    private static Map<String, Object> extractPeriodDetails(TimeSlot slot, List<TimetableEntry> entries, Map<Integer, Map<String, Object>> effByPeriod) {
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
            .filter(e -> e.getTimeSlot() != null
                    && (Objects.equals(e.getTimeSlot().getId(), slot.getId())
                            || (slot.getSlotNumber() != null && Objects.equals(e.getTimeSlot().getSlotNumber(), slot.getSlotNumber()))))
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

    private static String resolveYearLabel(Student student, Section section) {
        if (student.getSemester() != null) return String.valueOf((student.getSemester() + 1) / 2);
        if (section.getYear() != null) return String.valueOf(section.getYear());
        Integer sem = section.getSemester();
        if (sem != null) return String.valueOf((sem + 1) / 2);
        if (section.getSectionName() != null) {
            String first = section.getSectionName().trim().split("\\s+")[0].toUpperCase(Locale.ROOT);
            if (first.equals("I")) return "1";
            if (first.equals("II")) return "2";
            if (first.equals("III")) return "3";
            if (first.equals("IV")) return "4";
        }
        return "II";
    }

    private record LayoutSlotWindow(String key, String label, boolean breakSlot, String breakStatus, Integer slotNumber, LocalTime start, LocalTime end, TimeSlot matchedSlot) {}

    private Map<String, Object> parseSectionLayout(String layoutJson) {
        if (layoutJson == null || layoutJson.isBlank()) return null;
        try {
            com.fasterxml.jackson.databind.ObjectMapper om = objectMapper != null
                    ? objectMapper
                    : new com.fasterxml.jackson.databind.ObjectMapper();
            return om.readValue(layoutJson, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<LayoutSlotWindow> buildDynamicLayoutWindows(
            Map<String, Object> layoutPayload,
            List<TimeSlot> rawSlots,
            List<TimetableEntry> todayEntries,
            Map<Integer, Map<String, Object>> effByPeriod) {
        if (layoutPayload == null) return Collections.emptyList();
        Object colsObj = layoutPayload.get("columns");
        if (!(colsObj instanceof List<?> rawCols) || rawCols.isEmpty()) return Collections.emptyList();
        Map<?, ?> rawHdrs = (layoutPayload.get("headers") instanceof Map<?, ?> m) ? m : Collections.emptyMap();

        Map<Integer, TimeSlot> slotByNum = new HashMap<>();
        if (rawSlots != null) {
            for (TimeSlot s : rawSlots) {
                if (s.getSlotNumber() != null) slotByNum.putIfAbsent(s.getSlotNumber(), s);
            }
        }

        List<LayoutSlotWindow> windows = new ArrayList<>();
        for (Object item : rawCols) {
            if (!(item instanceof Map<?, ?> col)) continue;
            String key = col.get("key") != null ? String.valueOf(col.get("key")).trim() : "";
            String label = col.get("label") != null ? String.valueOf(col.get("label")).trim() : key;
            boolean isBreakCol = Boolean.TRUE.equals(col.get("isBreak"));
            String hdrTime = rawHdrs.get(key) != null ? String.valueOf(rawHdrs.get(key)).trim() : "";
            String defTime = !hdrTime.isEmpty() ? hdrTime : (col.get("defTime") != null ? String.valueOf(col.get("defTime")).trim() : "");

            Integer slotNum = null;
            String upKey = key.toUpperCase(Locale.US);
            if ("ACT".equals(upKey) || "ACTIVITY".equals(upKey)) {
                slotNum = 8;
            } else if (upKey.matches("^P\\d+.*")) {
                String digits = upKey.replaceAll("^P(\\d+).*$", "$1");
                try { slotNum = Integer.valueOf(digits); } catch (NumberFormatException ignored) { /* ignored */ }
            }

            LocalTime[] range = parseCollegeTimeRange(defTime);
            if (range == null && slotNum != null && slotByNum.containsKey(slotNum)) {
                TimeSlot ts = slotByNum.get(slotNum);
                range = new LocalTime[] { parseTime(ts.getStartTime()), parseTime(ts.getEndTime()) };
            }
            if (range == null || range[0] == null || range[1] == null) continue;

            boolean hasActClass = false;
            if (Integer.valueOf(8).equals(slotNum)) {
                final Integer actNum = 8;
                hasActClass = todayEntries.stream().anyMatch(e ->
                        e.getTimeSlot() != null && Objects.equals(e.getTimeSlot().getSlotNumber(), actNum)
                                && e.getSubject() != null
                                && !"FREE".equalsIgnoreCase(String.valueOf(e.getSubject().getSubjectName()).trim()))
                        || (effByPeriod != null && effByPeriod.containsKey(actNum)
                        && Boolean.TRUE.equals(effByPeriod.get(actNum).get("isTemporaryOverride")));
            }

            boolean treatAsBreak = (isBreakCol && (!Integer.valueOf(8).equals(slotNum) || !hasActClass))
                    || upKey.equals("TEA") || upKey.equals("LUNCH")
                    || (upKey.equals("ACT") && !hasActClass);
            String breakStatus = upKey.equals("TEA") ? "TEA_BREAK"
                    : (upKey.equals("LUNCH") ? "LUNCH_BREAK"
                    : (upKey.equals("ACT") || label.toUpperCase(Locale.US).contains("ACT") ? "ACTIVITY" : "BREAK"));

            windows.add(new LayoutSlotWindow(
                    key,
                    label.isEmpty() ? key : label,
                    treatAsBreak,
                    breakStatus,
                    slotNum,
                    range[0],
                    range[1],
                    slotNum != null ? slotByNum.get(slotNum) : null));
        }
        windows.sort(Comparator.comparing(LayoutSlotWindow::start));
        return windows;
    }

    private static LocalTime[] parseCollegeTimeRange(String rawRange) {
        if (rawRange == null || rawRange.isBlank()) return null;
        String norm = rawRange.trim().replaceAll("\\s+to\\s+", " - ");
        String[] parts = norm.split("\\s*[-–—]\\s*");
        if (parts.length < 2) return null;
        LocalTime start = parseCollegeClockTime(parts[0]);
        LocalTime end = parseCollegeClockTime(parts[1]);
        if (start == null || end == null) return null;
        return new LocalTime[] { start, end };
    }

    private static LocalTime parseCollegeClockTime(String token) {
        if (token == null || token.isBlank()) return null;
        String cleaned = token.trim().replace(".", ":").toUpperCase(Locale.US);
        boolean hasAmPm = cleaned.contains("AM") || cleaned.contains("PM");
        if (hasAmPm) {
            cleaned = cleaned.replaceAll("\\s*(AM|PM)\\s*", " $1").trim();
            LocalTime t = parseTime(cleaned);
            return t.equals(LocalTime.MIN) && !cleaned.startsWith("0:") ? null : t;
        }
        String[] hm = cleaned.replaceAll("[^0-9:]", "").split(":");
        if (hm.length < 2) return null;
        try {
            int hr = Integer.parseInt(hm[0]);
            int min = Integer.parseInt(hm[1]);
            if (hr >= 1 && hr <= 6) hr += 12; // afternoon college slots 01:00..06:59
            return LocalTime.of(hr, min);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Map<String, Object> buildWindowPeriodMap(
            LayoutSlotWindow w,
            List<TimetableEntry> todayEntries,
            Map<Integer, Map<String, Object>> effByPeriod) {
        if (w.breakSlot()) {
            Map<String, Object> m = new HashMap<>();
            m.put("name", w.label());
            m.put("startTime", w.start().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US)));
            m.put("endTime", w.end().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US)));
            m.put("subject", w.breakStatus().replace("_", " "));
            return m;
        }
        if (w.matchedSlot() == null && w.slotNumber() == null) {
            Map<String, Object> empty = new HashMap<>();
            empty.put("name", w.label() != null ? w.label() : "Period");
            empty.put("startTime", w.start().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US)));
            empty.put("endTime", w.end().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US)));
            empty.put("subject", "FREE");
            return empty;
        }
        TimeSlot synthSlot = w.matchedSlot() != null ? w.matchedSlot()
                : new TimeSlot(w.slotNumber(),
                        w.start().format(DateTimeFormatter.ofPattern("HH:mm")),
                        w.end().format(DateTimeFormatter.ofPattern("HH:mm")));
        TimeSlot copySlot = new TimeSlot(synthSlot.getSlotNumber(),
                w.start().format(DateTimeFormatter.ofPattern("HH:mm")),
                w.end().format(DateTimeFormatter.ofPattern("HH:mm")));
        copySlot.setId(synthSlot.getId());
        Map<String, Object> m = extractPeriodDetails(copySlot, todayEntries, effByPeriod);
        if (w.label() != null && !w.label().isBlank()) m.put("name", w.label());
        return m;
    }

    private static void evaluateDynamicDashboardSchedule(
            List<LayoutSlotWindow> windows,
            LocalTime currentTime,
            List<TimetableEntry> todayEntries,
            Map<Integer, Map<String, Object>> effByPeriod,
            Map<String, Object> response) {
        LocalTime firstStart = windows.get(0).start();
        LocalTime lastEnd = windows.get(windows.size() - 1).end();

        String status = "BEFORE_COLLEGE";
        Map<String, Object> currentPeriod = null;
        Map<String, Object> nextPeriod = null;

        if (currentTime.isBefore(firstStart)) {
            status = "BEFORE_COLLEGE";
            nextPeriod = buildWindowPeriodMap(windows.get(0), todayEntries, effByPeriod);
        } else if (!currentTime.isBefore(lastEnd)) {
            status = "AFTER_COLLEGE";
        } else {
            for (int i = 0; i < windows.size(); i++) {
                LayoutSlotWindow w = windows.get(i);
                if (!currentTime.isBefore(w.start()) && currentTime.isBefore(w.end())) {
                    currentPeriod = buildWindowPeriodMap(w, todayEntries, effByPeriod);
                    if (w.breakSlot()) {
                        status = w.breakStatus();
                    } else {
                        Object subj = currentPeriod.get("subject");
                        status = (subj == null || "FREE".equalsIgnoreCase(String.valueOf(subj))) ? "NO_CLASS" : "CURRENT_PERIOD";
                    }
                    for (int j = i + 1; j < windows.size(); j++) {
                        if (!windows.get(j).breakSlot()) {
                            nextPeriod = buildWindowPeriodMap(windows.get(j), todayEntries, effByPeriod);
                            break;
                        }
                    }
                    if (nextPeriod == null && i + 1 < windows.size()) {
                        nextPeriod = buildWindowPeriodMap(windows.get(i + 1), todayEntries, effByPeriod);
                    }
                    break;
                } else if (!currentTime.isBefore(w.end()) && i + 1 < windows.size() && currentTime.isBefore(windows.get(i + 1).start())) {
                    LayoutSlotWindow nextW = windows.get(i + 1);
                    status = determineBreakName(w.end());
                    currentPeriod = new HashMap<>();
                    currentPeriod.put("name", status);
                    currentPeriod.put("startTime", w.end().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US)));
                    currentPeriod.put("endTime", nextW.start().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.US)));
                    currentPeriod.put("subject", status);
                    nextPeriod = buildWindowPeriodMap(nextW, todayEntries, effByPeriod);
                    break;
                }
            }
        }

        List<Map<String, Object>> todaySchedule = new ArrayList<>();
        for (LayoutSlotWindow w : windows) {
            todaySchedule.add(buildWindowPeriodMap(w, todayEntries, effByPeriod));
        }
        response.put("status", status);
        response.put("currentPeriod", currentPeriod);
        response.put("nextPeriod", nextPeriod);
        response.put("todayTimetable", todaySchedule);
    }
}
