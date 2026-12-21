package com.smarttimetable.faculty.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.admin.entity.Course;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.entity.Laboratory;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.entity.SubjectType;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.faculty.entity.FacultyTimetable;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.entity.SectionSemesterTimetable;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.common.util.AcademicYearUtils;
import com.smarttimetable.faculty.repository.FacultyTimetableRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class FacultyTimetableSyncService {

    private static final Logger log = LoggerFactory.getLogger(FacultyTimetableSyncService.class);
    private static final List<String> VALID_DAYS = List.of(
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"
    );
    private static final Pattern TITLE_PREFIX = Pattern.compile(
            "(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*"
    );
    private static final Pattern PURE_ROOM_CODE_PATTERN = Pattern.compile(
            "(?i)^(?:ff|sf|tf|gf|lh|cr|lab)\\s*-?\\s*\\d+[a-z]?$"
    );
    private static final Set<String> DEFAULT_CAMPUS_VENUES = Set.of(
            "fs lab", "full stack lab", "cloud lab", "cloud & devops lab",
            "intel ai lab", "coe lab", "1cloudhub", "library", "tba", "seminar hall", "auditorium"
    );

    @Autowired
    private TimetableRepository timetableRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private FacultyTimetableRepository facultyTimetableRepository;

    @Autowired(required = false)
    private com.smarttimetable.admin.repository.TimeSlotRepository timeSlotRepository;

    @Autowired(required = false)
    private SectionRepository sectionRepository;

    @Autowired(required = false)
    private DepartmentRepository departmentRepository;

    @Autowired(required = false)
    private CourseRepository courseRepository;

    @Autowired(required = false)
    private SubjectRepository subjectRepository;

    @Autowired(required = false)
    private ClassroomRepository classroomRepository;

    @Autowired(required = false)
    private LaboratoryRepository laboratoryRepository;

    @Autowired(required = false)
    private com.smarttimetable.admin.repository.CustomVenueRepository customVenueRepository;

    @Autowired(required = false)
    private com.smarttimetable.admin.repository.CustomSubjectRepository customSubjectRepository;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private TeacherService teacherService;

    @Autowired(required = false)
    private com.smarttimetable.student.repository.StudentRepository studentRepository;

    @Autowired(required = false)
    private SectionSemesterTimetableRepository sectionSemesterTimetableRepository;

    @Autowired(required = false)
    private ObjectMapper objectMapper;

    private ObjectMapper mapper() {
        return objectMapper != null ? objectMapper : new ObjectMapper();
    }

    /**
     * Backfill all existing Faculty Timetables from all persisted Student/Class Timetables on startup
     * and repair any overlapping slot 8 (ACT) timings seeded previously.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void syncExistingTimetablesOnStartup() {
        try {
            if (teacherService != null) {
                teacherService.alignFacultySchemaOnStartup();
                Map<String, Object> cleanup = teacherService.purgeMisplacedStudentTeachers();
                log.info("Startup student/faculty hygiene cleanup: {}", cleanup);
            }
            if (customSubjectRepository != null) {
                List<com.smarttimetable.admin.entity.CustomSubject> allCustom = new ArrayList<>(customSubjectRepository.findAll());
                Map<String, com.smarttimetable.admin.entity.CustomSubject> byShort = new LinkedHashMap<>();
                for (com.smarttimetable.admin.entity.CustomSubject cs : allCustom) {
                    if (cs.getShortName() != null && !cs.getShortName().isBlank()) {
                        byShort.putIfAbsent(cs.getShortName().trim().toUpperCase(Locale.ROOT), cs);
                    }
                }
                List<com.smarttimetable.admin.entity.CustomSubject> dirtyCustom = new ArrayList<>();
                for (com.smarttimetable.admin.entity.CustomSubject cs : allCustom) {
                    String sName = cs.getShortName() != null ? cs.getShortName().trim() : "";
                    String[] cleaned = com.smarttimetable.admin.service.ExcelImportService.sanitizeCourseCodeAndTitle(
                            sName, cs.getSubjectCode(), cs.getTitle());
                    String cleanCode = !cleaned[0].isEmpty() ? cleaned[0] : sName;
                    String cleanTitle = cleaned[1];
                    if (cleanTitle.isEmpty() && (sName.toUpperCase(Locale.ROOT).endsWith(" LAB") || sName.toUpperCase(Locale.ROOT).endsWith(" PROJECT"))) {
                        String baseShort = sName.replaceAll("(?i)\\s+(?:LAB|PROJECT)$", "").trim().toUpperCase(Locale.ROOT);
                        com.smarttimetable.admin.entity.CustomSubject parent = byShort.get(baseShort);
                        if (parent != null) {
                            String[] pCleaned = com.smarttimetable.admin.service.ExcelImportService.sanitizeCourseCodeAndTitle(
                                    baseShort, parent.getSubjectCode(), parent.getTitle());
                            if (!pCleaned[1].isEmpty()) {
                                cleanTitle = pCleaned[1] + (sName.toUpperCase(Locale.ROOT).endsWith(" PROJECT") ? " (Project)" : " (Laboratory)");
                            }
                        }
                    }
                    if (cleanTitle.isEmpty()) cleanTitle = sName;
                    if (!Objects.equals(cleanCode, cs.getSubjectCode()) || !Objects.equals(cleanTitle, cs.getTitle())) {
                        cs.setSubjectCode(cleanCode);
                        cs.setTitle(cleanTitle);
                        dirtyCustom.add(cs);
                    }
                }
                if (!dirtyCustom.isEmpty()) {
                    customSubjectRepository.saveAll(dirtyCustom);
                    log.info("Startup sanitized {} custom_subjects rows.", dirtyCustom.size());
                }
            }
            if (timeSlotRepository != null) {
                for (com.smarttimetable.admin.entity.TimeSlot ts : timeSlotRepository.findAll()) {
                    if (Objects.equals(ts.getSlotNumber(), 8)
                            && "14:40".equals(ts.getStartTime())
                            && "15:30".equals(ts.getEndTime())) {
                        ts.setStartTime("16:10");
                        ts.setEndTime("17:00");
                        timeSlotRepository.save(ts);
                    }
                }
            }
            Map<String, Object> summary = syncAllFacultyTimetablesFromStudentTimetables();
            log.info("Startup Faculty TT sync completed: {}", summary);
        } catch (Exception ex) {
            log.warn("Startup Faculty TT sync failed: {}", ex.getMessage());
        }
    }

    /**
     * Rebuilds auto-synced slots in every faculty member's persisted FacultyTimetable
     * from the current active-semester Student/Class Timetable entries while preserving manual slots.
     */
    @Transactional
    public Map<String, Object> syncAllFacultyTimetablesFromStudentTimetables() {
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<TimetableEntry> allEntries = timetableRepository.findAll();

        List<TimetableEntry> activeEntries = filterActiveSemesterEntries(allEntries);

        // username -> Day -> PeriodKey -> distinct formatted class strings
        Map<String, Map<String, Map<String, Set<String>>>> desiredByUser = new LinkedHashMap<>();
        Map<String, List<Section>> sectionsByUser = new LinkedHashMap<>();

        int matchedEntries = 0;
        for (TimetableEntry entry : activeEntries) {
            String day = normalizeDay(entry.getDay());
            Integer slotNum = entry.getTimeSlot() != null ? entry.getTimeSlot().getSlotNumber() : null;
            if (day == null || slotNum == null || slotNum < 1 || entry.getSubject() == null) {
                continue;
            }
            String subText = firstNonBlank(entry.getSubject().getSubjectName(), entry.getSubject().getSubjectCode(), "");
            if (subText.isEmpty() || subText.equalsIgnoreCase("FREE") || subText.equals("-")) {
                continue;
            }
            String secText = (entry.getSection() != null && entry.getSection().getSectionName() != null)
                    ? entry.getSection().getSectionName().trim() : "";
            String venueText = resolveVenueText(entry);
            String cellValue = joinNonBlank(", ", subText, secText, venueText);
            if (cellValue.isEmpty()) {
                continue;
            }

            List<Teacher> assignedTeachers = resolveTeachersForEntry(entry, allTeachers);
            if (assignedTeachers.isEmpty()) {
                continue;
            }

            String pKey = gridKeyForSlotNumber(slotNum);
            matchedEntries++;
            for (Teacher t : assignedTeachers) {
                String uname = resolveCanonicalUsername(t);
                if (uname == null) {
                    continue;
                }
                desiredByUser
                        .computeIfAbsent(uname, k -> new LinkedHashMap<>())
                        .computeIfAbsent(day, k -> new LinkedHashMap<>())
                        .computeIfAbsent(pKey, k -> new LinkedHashSet<>())
                        .add(cellValue);
                if (entry.getSection() != null) {
                    sectionsByUser.computeIfAbsent(uname, k -> new ArrayList<>()).add(entry.getSection());
                }
            }
        }

        Map<String, FacultyTimetable> existingByUser = new LinkedHashMap<>();
        for (FacultyTimetable ft : facultyTimetableRepository.findAll()) {
            if (ft.getUsername() != null && !ft.getUsername().isBlank()) {
                existingByUser.put(ft.getUsername().trim().toLowerCase(Locale.ROOT), ft);
            }
        }

        Set<String> allTargetUsers = new LinkedHashSet<>(existingByUser.keySet());
        allTargetUsers.addAll(desiredByUser.keySet());

        int updatedCount = 0;
        int syncedSlotsCount = 0;
        ObjectMapper jsonMapper = mapper();

        for (String uname : allTargetUsers) {
            FacultyTimetable existingFt = existingByUser.get(uname);
            Map<String, Map<String, Set<String>>> desiredForUser = desiredByUser.getOrDefault(uname, Collections.emptyMap());
            if (existingFt == null && desiredForUser.isEmpty()) {
                continue;
            }

            Map<String, Object> root = parseJsonMap(existingFt != null ? existingFt.getDataJson() : null, jsonMapper);
            Map<String, String> prevAutoSynced = extractAutoSyncedMap(root.get("_autoSynced"));
            Map<String, String> nextAutoSynced = new LinkedHashMap<>();

            boolean changed = (existingFt == null);

            // 1. Remove previously auto-synced slots that are no longer assigned in Student TT
            for (Map.Entry<String, String> prev : prevAutoSynced.entrySet()) {
                String slotKey = prev.getKey();
                int dot = slotKey.indexOf('.');
                if (dot <= 0 || dot >= slotKey.length() - 1) {
                    continue;
                }
                String dayName = slotKey.substring(0, dot);
                String pKey = slotKey.substring(dot + 1);

                boolean stillAssigned = desiredForUser.containsKey(dayName)
                        && desiredForUser.get(dayName).containsKey(pKey);
                if (!stillAssigned) {
                    Object dayObj = root.get(dayName);
                    if (dayObj instanceof Map<?, ?> rawDayMap) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> dayMap = (Map<String, Object>) rawDayMap;
                        Object currentVal = dayMap.get(pKey);
                        String currentStr = currentVal != null ? String.valueOf(currentVal).trim() : "";
                        String prevStr = prev.getValue() != null ? prev.getValue().trim() : "";
                        if (currentStr.equals(prevStr) || currentStr.isEmpty()) {
                            dayMap.put(pKey, "");
                            changed = true;
                        }
                    }
                }
            }

            // 2. Apply all active Student TT assignments for this faculty
            for (Map.Entry<String, Map<String, Set<String>>> dayEntry : desiredForUser.entrySet()) {
                String dayName = dayEntry.getKey();
                @SuppressWarnings("unchecked")
                Map<String, Object> dayMap = (root.get(dayName) instanceof Map<?, ?>)
                        ? (Map<String, Object>) root.get(dayName)
                        : new LinkedHashMap<>();
                root.put(dayName, dayMap);

                for (Map.Entry<String, Set<String>> periodEntry : dayEntry.getValue().entrySet()) {
                    String pKey = periodEntry.getKey();
                    String desiredVal = String.join(" | ", periodEntry.getValue());
                    Object existingObj = dayMap.get(pKey);
                    String existingVal = existingObj != null ? String.valueOf(existingObj).trim() : "";

                    if (!desiredVal.equals(existingVal)) {
                        dayMap.put(pKey, desiredVal);
                        changed = true;
                    }
                    nextAutoSynced.put(dayName + "." + pKey, desiredVal);
                    syncedSlotsCount++;
                }
            }

            if (nextAutoSynced.isEmpty()) {
                if (root.remove("_autoSynced") != null) {
                    changed = true;
                }
            } else if (!nextAutoSynced.equals(prevAutoSynced)) {
                root.put("_autoSynced", nextAutoSynced);
                changed = true;
            }

            // 3. Synchronize dynamic column order & period timings from the latest uploaded active section layout
            String resolvedLayoutJson = null;
            LocalDateTime bestLayoutTime = null;
            for (Section sec : sectionsByUser.getOrDefault(uname, Collections.emptyList())) {
                if (sec == null) continue;
                AcademicYearUtils.ResolvedSectionTarget latestTarget =
                        AcademicYearUtils.resolveLatestForSection(sec, sectionSemesterTimetableRepository);
                String candidateJson = (latestTarget.layoutJson() != null && !latestTarget.layoutJson().isBlank())
                        ? latestTarget.layoutJson()
                        : sec.getTimetableLayoutJson();
                if (candidateJson == null || candidateJson.isBlank()) continue;

                LocalDateTime secUploadedAt = null;
                if (sectionSemesterTimetableRepository != null && sec.getId() != null) {
                    List<SectionSemesterTimetable> list = sectionSemesterTimetableRepository.findBySectionIdOrderByLastUploadedAtDesc(sec.getId());
                    if (!list.isEmpty()) secUploadedAt = list.get(0).getLastUploadedAt();
                }
                if (resolvedLayoutJson == null || (secUploadedAt != null && (bestLayoutTime == null || secUploadedAt.isAfter(bestLayoutTime)))) {
                    resolvedLayoutJson = candidateJson;
                    bestLayoutTime = secUploadedAt;
                }
            }
            if (resolvedLayoutJson != null) {
                Map<String, Object> layoutMap = parseJsonMap(resolvedLayoutJson, jsonMapper);
                Object colsObj = layoutMap.get("columns");
                if (colsObj instanceof List<?> rawCols && !rawCols.isEmpty()) {
                    List<Map<String, Object>> normalizedCols = new ArrayList<>();
                    Set<String> colKeySet = new LinkedHashSet<>();
                    Map<String, String> nextHeaders = new LinkedHashMap<>();
                    Object rawHdrsObj = layoutMap.get("headers");
                    Map<?, ?> rawHdrs = (rawHdrsObj instanceof Map<?, ?> m) ? m : Collections.emptyMap();

                    for (Object cItem : rawCols) {
                        if (!(cItem instanceof Map<?, ?> cm)) continue;
                        Map<String, Object> cCopy = new LinkedHashMap<>();
                        for (Map.Entry<?, ?> e : cm.entrySet()) {
                            if (e.getKey() != null) cCopy.put(String.valueOf(e.getKey()), e.getValue());
                        }
                        String k = cCopy.get("key") != null ? String.valueOf(cCopy.get("key")).trim() : "";
                        if (k.isEmpty()) continue;
                        if ("ACT".equalsIgnoreCase(k) || "ACTIVITY".equalsIgnoreCase(k)) {
                            k = "ACT";
                            cCopy.put("key", "ACT");
                            cCopy.put("isBreak", false);
                        }
                        colKeySet.add(k);
                        Object hVal = rawHdrs.get(k);
                        if (hVal != null && !String.valueOf(hVal).trim().isEmpty()) {
                            String hv = String.valueOf(hVal).trim();
                            cCopy.put("defTime", hv);
                            nextHeaders.put(k, hv);
                        } else if (cCopy.get("defTime") != null) {
                            nextHeaders.put(k, String.valueOf(cCopy.get("defTime")));
                        }
                        normalizedCols.add(cCopy);
                    }
                    for (Map<String, Set<String>> dMap : desiredForUser.values()) {
                        for (String dk : dMap.keySet()) {
                            if (!colKeySet.contains(dk)) {
                                colKeySet.add(dk);
                                Map<String, Object> extraCol = new LinkedHashMap<>();
                                extraCol.put("key", dk);
                                extraCol.put("label", dk.startsWith("P") ? "Period " + dk.substring(1) : dk);
                                extraCol.put("isBreak", false);
                                extraCol.put("defTime", "Extra");
                                normalizedCols.add(extraCol);
                            }
                        }
                    }
                    if (!normalizedCols.isEmpty()) {
                        if (!normalizedCols.equals(root.get("_columns"))) {
                            root.put("_columns", normalizedCols);
                            changed = true;
                        }
                        if (!nextHeaders.equals(root.get("_headers"))) {
                            root.put("_headers", nextHeaders);
                            changed = true;
                        }
                    }
                }
            }

            if (changed) {
                FacultyTimetable target = existingFt != null ? existingFt : new FacultyTimetable();
                target.setUsername(uname);
                try {
                    target.setDataJson(jsonMapper.writeValueAsString(root));
                } catch (Exception ex) {
                    log.warn("Failed serializing FacultyTimetable for {}: {}", uname, ex.getMessage());
                    continue;
                }
                target.setUpdatedBy("student-tt-sync");
                target.setUpdatedAt(LocalDateTime.now());
                facultyTimetableRepository.save(target);
                updatedCount++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("facultyUpdated", updatedCount);
        summary.put("syncedSlots", syncedSlotsCount);
        summary.put("matchedEntries", matchedEntries);
        return summary;
    }

    /**
     * Atomically validates class-slot conflicts, saves the faculty personal timetable,
     * reverse-syncs assigned periods into Student/Class TimetableEntry rows, and refreshes _autoSynced.
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveAndSyncFacultyTimetable(String username, String dataJson, String updatedBy) {
        String normalized = username != null ? username.trim().toLowerCase(Locale.ROOT) : "";
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Faculty username is required.");
        }
        if (userRepository != null) {
            com.smarttimetable.common.entity.User u = userRepository.findByUsernameIgnoreCase(normalized).orElse(null);
            if (u != null && u.getRole() == com.smarttimetable.common.entity.Role.ROLE_STUDENT) {
                throw new IllegalArgumentException("Cannot save a Faculty Timetable for a Student account (" + normalized + ").");
            }
        }
        if (studentRepository != null && studentRepository.findByRegisterNumber(normalized).isPresent()) {
            throw new IllegalArgumentException("Cannot save a Faculty Timetable for Student Register Number '" + normalized + "'.");
        }
        String safeJson = (dataJson != null && !dataJson.isBlank()) ? dataJson : "{}";

        // Persist/stage user's submitted grid first inside this transaction (rolled back on 409 conflict)
        FacultyTimetable ft = facultyTimetableRepository.findByUsernameIgnoreCase(normalized)
                .orElseGet(FacultyTimetable::new);
        ft.setUsername(normalized);
        ft.setDataJson(safeJson);
        ft.setUpdatedBy(updatedBy);
        ft.setUpdatedAt(LocalDateTime.now());
        ft = facultyTimetableRepository.save(ft);

        Map<String, Object> studentSync = syncStudentTimetablesFromFacultyTimetable(normalized, safeJson);
        FacultyTimetable refreshed = facultyTimetableRepository.findByUsernameIgnoreCase(normalized).orElse(ft);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", refreshed.getUsername());
        out.put("dataJson", refreshed.getDataJson());
        out.put("updatedBy", refreshed.getUpdatedBy() != null ? refreshed.getUpdatedBy() : "");
        out.put("updatedAt", refreshed.getUpdatedAt() != null ? refreshed.getUpdatedAt().toString() : "");
        out.put("studentSync", studentSync);
        return out;
    }

    /**
     * Reverse sync: when a Faculty or Admin saves a Faculty Personal Timetable,
     * propagate assigned (Subject, Section, Venue) periods into Student/Class TimetableEntry rows,
     * detect class-slot conflicts if another faculty already owns that period, and preserve other teachers' slots.
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> syncStudentTimetablesFromFacultyTimetable(String username, String dataJson) {
        Map<String, Object> summary = new LinkedHashMap<>();
        if (sectionRepository == null || subjectRepository == null || timeSlotRepository == null) {
            summary.put("teacherFound", false);
            summary.put("entriesUpdated", 0);
            summary.put("entriesRemoved", 0);
            summary.put("affectedSections", Collections.emptyList());
            return summary;
        }

        List<Teacher> allTeachers = teacherRepository.findAll();
        Teacher actorTeacher = resolveTeacherByUsername(username, allTeachers);
        if (actorTeacher == null || actorTeacher.getId() == null) {
            summary.put("teacherFound", false);
            summary.put("entriesUpdated", 0);
            summary.put("entriesRemoved", 0);
            summary.put("affectedSections", Collections.emptyList());
            return summary;
        }

        ObjectMapper jsonMapper = mapper();
        Map<String, Object> root = parseJsonMap(dataJson, jsonMapper);
        List<Section> allSections = new ArrayList<>(sectionRepository.findAll());
        Map<String, Section> sectionByLowerName = new LinkedHashMap<>();
        for (Section s : allSections) {
            if (s.getSectionName() != null && !s.getSectionName().isBlank()) {
                sectionByLowerName.put(s.getSectionName().trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT), s);
            }
        }

        record DesiredFacultySlot(String sectionName, String day, int slotNum, String subjectText, String venueText) {}
        Map<String, DesiredFacultySlot> desiredByKey = new LinkedHashMap<>();

        List<Classroom> preloadRooms = classroomRepository != null ? classroomRepository.findAll() : Collections.emptyList();
        List<Laboratory> preloadLabs = laboratoryRepository != null ? laboratoryRepository.findAll() : Collections.emptyList();
        List<Subject> preloadSubjects = subjectRepository.findAll();
        Set<String> knownVenuesLower = buildKnownVenuesLower(preloadRooms, preloadLabs);
        Set<String> knownAcademicSubjectsLower = buildKnownAcademicSubjectsLower(preloadSubjects);
        List<String> skippedMissingSubject = new ArrayList<>();

        for (Map.Entry<String, Object> dayObjEntry : root.entrySet()) {
            String day = normalizeDay(dayObjEntry.getKey());
            if (day == null || !(dayObjEntry.getValue() instanceof Map<?, ?> rawPeriods)) {
                continue;
            }
            for (Map.Entry<?, ?> cell : rawPeriods.entrySet()) {
                if (cell.getKey() == null || cell.getValue() == null) continue;
                Integer slotNum = resolveSlotNumberForGridKey(String.valueOf(cell.getKey()));
                if (slotNum == null) continue;

                String rawCellVal = String.valueOf(cell.getValue()).trim();
                if (rawCellVal.isEmpty() || rawCellVal.equalsIgnoreCase("FREE")
                        || rawCellVal.equalsIgnoreCase("BREAK") || rawCellVal.equalsIgnoreCase("TEA BREAK")
                        || rawCellVal.equalsIgnoreCase("LUNCH BREAK") || rawCellVal.equals("-")) {
                    continue;
                }

                for (String segment : splitFacultyCellSegments(rawCellVal, sectionByLowerName, knownVenuesLower, knownAcademicSubjectsLower)) {
                    ParsedFacultyCell parsed = parseFacultyCellSegment(segment, sectionByLowerName, knownVenuesLower, knownAcademicSubjectsLower);
                    if (parsed == null || parsed.sectionName().isEmpty()) {
                        continue;
                    }
                    if (parsed.subjectText().isEmpty()) {
                        skippedMissingSubject.add(day + " Period " + slotNum + " (" + rawCellVal + ")");
                        continue;
                    }
                    String normalizedSec = canonicalizeSectionLabel(parsed.sectionName(), sectionByLowerName);
                    String key = normalizedSec.toUpperCase(Locale.ROOT) + "|" + day + "|" + slotNum;
                    desiredByKey.putIfAbsent(key, new DesiredFacultySlot(normalizedSec, day, slotNum, parsed.subjectText(), parsed.venueText()));
                }
            }
        }

        List<TimetableEntry> allEntries = timetableRepository.findAll();
        List<TimetableEntry> activeEntries = filterActiveSemesterEntries(allEntries);

        // Build lookup of active Student TT entries by (SECTION_UPPER|Day|Slot)
        Map<String, List<TimetableEntry>> activeBySecDaySlot = new LinkedHashMap<>();
        List<TimetableEntry> actorOwnedEntries = new ArrayList<>();
        for (TimetableEntry existing : activeEntries) {
            if (existing.getSection() == null || existing.getSection().getSectionName() == null) continue;
            String day = normalizeDay(existing.getDay());
            Integer slotNum = existing.getTimeSlot() != null ? existing.getTimeSlot().getSlotNumber() : null;
            if (day == null || slotNum == null) continue;
            String secName = existing.getSection().getSectionName().trim().replaceAll("\\s+", " ");
            String key = secName.toUpperCase(Locale.ROOT) + "|" + day + "|" + slotNum;
            activeBySecDaySlot.computeIfAbsent(key, k -> new ArrayList<>()).add(existing);

            boolean ownedByActor = (existing.getTeacher() != null && Objects.equals(existing.getTeacher().getId(), actorTeacher.getId()))
                    || resolveTeachersForEntry(existing, allTeachers).stream()
                            .anyMatch(t -> Objects.equals(t.getId(), actorTeacher.getId()));
            if (ownedByActor) {
                actorOwnedEntries.add(existing);
            }
        }

        // Conflict check: block if target class period is already occupied by a different faculty member
        List<Map<String, Object>> conflicts = new ArrayList<>();
        Set<String> dedupeConflicts = new HashSet<>();
        for (Map.Entry<String, DesiredFacultySlot> dEntry : desiredByKey.entrySet()) {
            List<TimetableEntry> slotEntries = activeBySecDaySlot.get(dEntry.getKey());
            if (slotEntries == null || slotEntries.isEmpty()) continue;

            for (TimetableEntry existing : slotEntries) {
                List<Teacher> owners = resolveTeachersForEntry(existing, allTeachers);
                boolean actorAlreadyOwns = owners.stream().anyMatch(t -> Objects.equals(t.getId(), actorTeacher.getId()))
                        || (existing.getTeacher() != null && Objects.equals(existing.getTeacher().getId(), actorTeacher.getId()));
                boolean isPlaceholderFac = existing.getAssignedFaculty() != null
                        && ("-".equals(existing.getAssignedFaculty().trim())
                                || "TBA".equalsIgnoreCase(existing.getAssignedFaculty().trim())
                                || "UNASSIGNED".equalsIgnoreCase(existing.getAssignedFaculty().trim()));
                Teacher conflictOwner = !owners.isEmpty() ? owners.get(0) : (!isPlaceholderFac ? existing.getTeacher() : null);
                if (!actorAlreadyOwns && conflictOwner != null) {
                    DesiredFacultySlot want = dEntry.getValue();
                    if (dedupeConflicts.add(dEntry.getKey())) {
                        Teacher other = conflictOwner;
                        String otherName = (other.getDisplayName() != null && !other.getDisplayName().isBlank())
                                ? other.getDisplayName().trim() : other.getName();
                        String existingSub = existing.getSubject() != null
                                ? firstNonBlank(existing.getSubject().getSubjectName(), existing.getSubject().getSubjectCode(), "")
                                : "";
                        String existingVenue = resolveVenueText(existing);
                        String details = joinNonBlank(", ", existingSub, existingVenue);
                        String slotLabel = want.slotNum() == 8 ? "Activity (ACT)" : ("Period " + want.slotNum());
                        String msg = want.sectionName() + " already has " + otherName
                                + (details.isEmpty() ? "" : " (" + details + ")")
                                + " on " + want.day() + " " + slotLabel + ".";
                        Map<String, Object> cMap = new LinkedHashMap<>();
                        cMap.put("day", want.day());
                        cMap.put("period", gridKeyForSlotNumber(want.slotNum()));
                        cMap.put("slotNumber", want.slotNum());
                        cMap.put("existingSection", want.sectionName());
                        cMap.put("faculty", otherName);
                        cMap.put("existingSubject", existingSub);
                        cMap.put("existingVenue", existingVenue);
                        cMap.put("message", msg);
                        conflicts.add(cMap);
                    }
                    break;
                }
            }
        }
        if (!conflicts.isEmpty()) {
            throw new FacultyConflictException(conflicts);
        }

        List<TimeSlot> allSlots = new ArrayList<>(timeSlotRepository.findAll());
        List<Subject> allSubjects = new ArrayList<>(subjectRepository.findAll());
        List<Classroom> allRooms = classroomRepository != null ? classroomRepository.findAll() : Collections.emptyList();
        List<Laboratory> allLabs = laboratoryRepository != null ? laboratoryRepository.findAll() : Collections.emptyList();

        int entriesUpdated = 0;
        int entriesRemoved = 0;
        Set<String> affectedSections = new LinkedHashSet<>();
        Set<String> handledKeys = new HashSet<>();
        String actorLabel = (actorTeacher.getDisplayName() != null && !actorTeacher.getDisplayName().isBlank())
                ? actorTeacher.getDisplayName().trim()
                : actorTeacher.getName().trim();

        // 1. Update existing actor-owned Student TT rows or delete removed slots
        for (TimetableEntry existing : actorOwnedEntries) {
            String day = normalizeDay(existing.getDay());
            Integer slotNum = existing.getTimeSlot() != null ? existing.getTimeSlot().getSlotNumber() : null;
            if (day == null || slotNum == null || existing.getSection() == null || existing.getSection().getSectionName() == null) {
                continue;
            }
            String secName = existing.getSection().getSectionName().trim().replaceAll("\\s+", " ");
            String key = secName.toUpperCase(Locale.ROOT) + "|" + day + "|" + slotNum;

            DesiredFacultySlot desired = desiredByKey.get(key);
            List<Teacher> slotOwners = resolveTeachersForEntry(existing, allTeachers);
            List<Teacher> remainingCoTeachers = slotOwners.stream()
                    .filter(t -> !Objects.equals(t.getId(), actorTeacher.getId()))
                    .toList();
            if (desired == null) {
                if (!remainingCoTeachers.isEmpty()) {
                    String remLabels = remainingCoTeachers.stream()
                            .map(t -> (t.getDisplayName() != null && !t.getDisplayName().isBlank()) ? t.getDisplayName().trim() : t.getName())
                            .distinct()
                            .collect(java.util.stream.Collectors.joining(" / "));
                    existing.setTeacher(remainingCoTeachers.get(0));
                    existing.setAssignedFaculty(remLabels);
                    timetableRepository.save(existing);
                    entriesUpdated++;
                } else {
                    timetableRepository.delete(existing);
                    entriesRemoved++;
                }
                affectedSections.add(secName);
                continue;
            }

            handledKeys.add(key);
            int targetSem = existing.getSemester() != null ? existing.getSemester()
                    : (existing.getSection().getSemester() != null ? existing.getSection().getSemester() : inferSemesterFromSectionName(secName));
            Department dept = (existing.getSection().getCourse() != null && existing.getSection().getCourse().getDepartment() != null)
                    ? existing.getSection().getCourse().getDepartment()
                    : actorTeacher.getDepartment();

            Subject nextSub = findOrCreateSubjectForReverseSync(desired.subjectText(), dept, targetSem, allSubjects);
            Classroom nextRoom = matchClassroomForReverseSync(desired.venueText(), allRooms);
            Laboratory nextLab = (nextRoom == null) ? matchLabForReverseSync(desired.venueText(), allLabs) : null;

            String desiredFacultyLabel = remainingCoTeachers.isEmpty()
                    ? actorLabel
                    : (actorLabel + " / " + remainingCoTeachers.stream()
                            .map(t -> (t.getDisplayName() != null && !t.getDisplayName().isBlank()) ? t.getDisplayName().trim() : t.getName())
                            .distinct().collect(java.util.stream.Collectors.joining(" / ")));

            String prevSub = existing.getSubject() != null
                    ? firstNonBlank(existing.getSubject().getSubjectName(), existing.getSubject().getSubjectCode(), "") : "";
            String prevVen = resolveVenueText(existing);
            String prevFac = existing.getAssignedFaculty() != null ? existing.getAssignedFaculty().trim() : "";

            boolean dirty = !prevSub.equalsIgnoreCase(desired.subjectText())
                    || !prevVen.equalsIgnoreCase(desired.venueText())
                    || (existing.getTeacher() == null || !Objects.equals(existing.getTeacher().getId(), actorTeacher.getId()))
                    || !prevFac.equalsIgnoreCase(desiredFacultyLabel);

            if (dirty && nextSub != null) {
                existing.setSubject(nextSub);
                existing.setTeacher(actorTeacher);
                existing.setAssignedFaculty(desiredFacultyLabel);
                existing.setClassroom(nextRoom);
                existing.setLaboratory(nextLab);
                existing.setAssignedVenue(desired.venueText());
                timetableRepository.save(existing);
                entriesUpdated++;
                affectedSections.add(secName);
            }
        }

        // 2. Insert new Student TT rows assigned in Faculty TT
        for (Map.Entry<String, DesiredFacultySlot> dEntry : desiredByKey.entrySet()) {
            if (handledKeys.contains(dEntry.getKey())) continue;
            DesiredFacultySlot want = dEntry.getValue();

            Section section = resolveOrCreateSectionForReverseSync(want.sectionName(), sectionByLowerName, actorTeacher.getDepartment());
            if (section == null) continue;

            AcademicYearUtils.ResolvedSectionTarget latestSec = AcademicYearUtils.resolveLatestForSection(section, sectionSemesterTimetableRepository);
            int semester = latestSec.semester() != null ? latestSec.semester()
                    : (section.getSemester() != null ? section.getSemester() : inferSemesterFromSectionName(section.getSectionName()));
            Department dept = (section.getCourse() != null && section.getCourse().getDepartment() != null)
                    ? section.getCourse().getDepartment()
                    : actorTeacher.getDepartment();

            TimeSlot timeSlot = ensureTimeSlotForReverseSync(allSlots, want.slotNum());
            Subject subject = findOrCreateSubjectForReverseSync(want.subjectText(), dept, semester, allSubjects);
            if (timeSlot == null || subject == null) continue;

            Classroom room = matchClassroomForReverseSync(want.venueText(), allRooms);
            Laboratory lab = (room == null) ? matchLabForReverseSync(want.venueText(), allLabs) : null;

            TimetableEntry entry = new TimetableEntry();
            entry.setDay(want.day());
            entry.setSection(section);
            entry.setTimeSlot(timeSlot);
            entry.setSubject(subject);
            entry.setTeacher(actorTeacher);
            entry.setAssignedFaculty(actorLabel);
            entry.setClassroom(room);
            entry.setLaboratory(lab);
            entry.setAssignedVenue(want.venueText());
            entry.setSemester(semester);
            String activeAy = !latestSec.academicYear().isEmpty()
                    ? latestSec.academicYear()
                    : AcademicYearUtils.normalizeAcademicYear(section.getActiveAcademicYear());
            entry.setAcademicYear(!activeAy.isEmpty() ? activeAy : AcademicYearUtils.DEFAULT_ACADEMIC_YEAR);
            timetableRepository.save(entry);
            entriesUpdated++;
            affectedSections.add(section.getSectionName());
        }

        timetableRepository.flush();
        syncAllFacultyTimetablesFromStudentTimetables();

        summary.put("teacherFound", true);
        summary.put("teacherUsername", resolveCanonicalUsername(actorTeacher));
        summary.put("entriesUpdated", entriesUpdated);
        summary.put("entriesRemoved", entriesRemoved);
        summary.put("affectedSections", new ArrayList<>(affectedSections));
        summary.put("skippedMissingSubject", skippedMissingSubject);
        return summary;
    }

    private record ParsedFacultyCell(String sectionName, String subjectText, String venueText) {}

    private Teacher resolveTeacherByUsername(String username, List<Teacher> allTeachers) {
        if (username == null || username.isBlank()) return null;
        String clean = username.trim();
        if (userRepository != null) {
            var userOpt = userRepository.findByUsernameIgnoreCase(clean);
            if (userOpt.isPresent()) {
                var byUser = teacherRepository.findByUserId(userOpt.get().getId());
                if (byUser.isPresent()) return byUser.get();
            }
        }
        for (Teacher t : allTeachers) {
            if ((t.getUser() != null && t.getUser().getUsername() != null && t.getUser().getUsername().equalsIgnoreCase(clean))
                    || (t.getEmployeeId() != null && t.getEmployeeId().equalsIgnoreCase(clean))) {
                return t;
            }
        }
        return matchBestTeacher(clean, allTeachers);
    }

    private Set<String> buildKnownVenuesLower(List<Classroom> rooms, List<Laboratory> labs) {
        Set<String> venues = new HashSet<>(DEFAULT_CAMPUS_VENUES);
        if (rooms != null) {
            for (Classroom r : rooms) {
                if (r.getRoomNumber() != null && !r.getRoomNumber().isBlank()) {
                    venues.add(r.getRoomNumber().trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        if (labs != null) {
            for (Laboratory l : labs) {
                if (l.getLabName() != null && !l.getLabName().isBlank()) {
                    venues.add(l.getLabName().trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        if (customVenueRepository != null) {
            for (var cv : customVenueRepository.findAll()) {
                if (cv.getName() != null && !cv.getName().isBlank()) {
                    venues.add(cv.getName().trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return venues;
    }

    private Set<String> buildKnownAcademicSubjectsLower(List<Subject> subjects) {
        Set<String> subs = new HashSet<>();
        if (customSubjectRepository != null) {
            for (var cs : customSubjectRepository.findAll()) {
                if (cs.getShortName() != null && !cs.getShortName().isBlank()) {
                    subs.add(cs.getShortName().trim().toLowerCase(Locale.ROOT));
                }
                if (cs.getSubjectCode() != null && !cs.getSubjectCode().isBlank()) {
                    subs.add(cs.getSubjectCode().trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        if (subjects != null) {
            for (Subject s : subjects) {
                if (s.getSubjectName() != null && !s.getSubjectName().isBlank()) {
                    String n = s.getSubjectName().trim().toLowerCase(Locale.ROOT);
                    if (!PURE_ROOM_CODE_PATTERN.matcher(n).matches() && !DEFAULT_CAMPUS_VENUES.contains(n)) {
                        subs.add(n);
                    }
                }
                if (s.getSubjectCode() != null && !s.getSubjectCode().isBlank()) {
                    String c = s.getSubjectCode().trim().toLowerCase(Locale.ROOT);
                    if (!PURE_ROOM_CODE_PATTERN.matcher(c).matches() && !DEFAULT_CAMPUS_VENUES.contains(c)) {
                        subs.add(c);
                    }
                }
            }
        }
        return subs;
    }

    private static boolean looksLikeVenueToken(String token, Set<String> knownVenuesLower, Set<String> knownAcademicSubjectsLower) {
        if (token == null || token.trim().isEmpty()) return false;
        String t = token.trim().toLowerCase(Locale.ROOT);
        if (PURE_ROOM_CODE_PATTERN.matcher(t).matches()) return true;
        if (DEFAULT_CAMPUS_VENUES.contains(t) && !knownAcademicSubjectsLower.contains(t)) return true;
        if (knownVenuesLower != null && knownVenuesLower.contains(t)) {
            return knownAcademicSubjectsLower == null || !knownAcademicSubjectsLower.contains(t);
        }
        return false;
    }

    private static List<String> splitFacultyCellSegments(
            String rawCell,
            Map<String, Section> sectionByLowerName,
            Set<String> knownVenuesLower,
            Set<String> knownAcademicSubjectsLower) {
        if (!rawCell.contains("|")) return List.of(rawCell);
        String[] pieces = rawCell.split("\\s*\\|\\s*");
        if (pieces.length <= 1) return List.of(rawCell);
        List<String> validPieces = new ArrayList<>();
        for (String p : pieces) {
            if (parseFacultyCellSegment(p, sectionByLowerName, knownVenuesLower, knownAcademicSubjectsLower) != null) {
                validPieces.add(p);
            }
        }
        return !validPieces.isEmpty() ? validPieces : List.of(rawCell);
    }

    private static ParsedFacultyCell parseFacultyCellSegment(
            String segment,
            Map<String, Section> sectionByLowerName,
            Set<String> knownVenuesLower,
            Set<String> knownAcademicSubjectsLower) {
        if (segment == null || segment.trim().isEmpty()) return null;
        String[] rawParts = segment.split(",");
        List<String> parts = new ArrayList<>();
        for (String rp : rawParts) {
            String trimmed = rp.trim().replaceAll("\\s+", " ");
            if (!trimmed.isEmpty()) parts.add(trimmed);
        }
        if (parts.size() < 2) return null;

        int secIdx = -1;
        for (int i = 0; i < parts.size(); i++) {
            if (looksLikeSection(parts.get(i), sectionByLowerName)) {
                secIdx = i;
                break;
            }
        }
        if (secIdx < 0) return null;

        String secToken = parts.get(secIdx);
        List<String> rem = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            if (i != secIdx) rem.add(parts.get(i));
        }

        if (rem.size() == 1) {
            String only = rem.get(0);
            if (looksLikeVenueToken(only, knownVenuesLower, knownAcademicSubjectsLower)) {
                return new ParsedFacultyCell(secToken, "", only);
            }
            return new ParsedFacultyCell(secToken, only, "");
        }

        String r0 = rem.get(0);
        String r1 = rem.get(1);
        boolean r0IsVenue = looksLikeVenueToken(r0, knownVenuesLower, knownAcademicSubjectsLower);
        boolean r1IsVenue = looksLikeVenueToken(r1, knownVenuesLower, knownAcademicSubjectsLower);
        if (r0IsVenue && !r1IsVenue) {
            String extraVenue = rem.size() > 2 ? r0 + ", " + String.join(", ", rem.subList(2, rem.size())) : r0;
            return new ParsedFacultyCell(secToken, r1, extraVenue);
        }
        String venue = String.join(", ", rem.subList(1, rem.size()));
        return new ParsedFacultyCell(secToken, r0, venue);
    }

    private static boolean looksLikeSection(String token, Map<String, Section> sectionByLowerName) {
        if (token == null || token.isBlank()) return false;
        String norm = token.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (sectionByLowerName.containsKey(norm)) return true;
        return norm.matches("^(i|ii|iii|iv|[1-4])\\s+[a-z&.-]{2,10}\\s+[a-z0-9]{1,4}$");
    }

    private static String canonicalizeSectionLabel(String rawSection, Map<String, Section> sectionByLowerName) {
        String clean = rawSection.trim().replaceAll("\\s+", " ");
        Section existing = sectionByLowerName.get(clean.toLowerCase(Locale.ROOT));
        if (existing != null && existing.getSectionName() != null) {
            return existing.getSectionName().trim().replaceAll("\\s+", " ");
        }
        String[] tok = clean.split("\\s+");
        if (tok.length >= 3) {
            String yr = switch (tok[0].toUpperCase(Locale.ROOT)) {
                case "1", "I" -> "I";
                case "2", "II" -> "II";
                case "3", "III" -> "III";
                case "4", "IV" -> "IV";
                default -> tok[0].toUpperCase(Locale.ROOT);
            };
            String canon = yr + " " + tok[1].toUpperCase(Locale.ROOT) + " " + tok[2].toUpperCase(Locale.ROOT);
            Section matchedCanon = sectionByLowerName.get(canon.toLowerCase(Locale.ROOT));
            return matchedCanon != null ? matchedCanon.getSectionName() : canon;
        }
        return clean;
    }

    private static int inferSemesterFromSectionName(String secName) {
        if (secName == null || secName.isBlank()) return 3;
        String first = secName.trim().split("\\s+")[0].toUpperCase(Locale.ROOT);
        return switch (first) {
            case "I", "1" -> 1;
            case "II", "2" -> 3;
            case "III", "3" -> 5;
            case "IV", "4" -> 7;
            default -> 3;
        };
    }

    private Section resolveOrCreateSectionForReverseSync(
            String sectionName, Map<String, Section> sectionByLowerName, Department fallbackDept) {
        String clean = sectionName.trim().replaceAll("\\s+", " ");
        Section existing = sectionByLowerName.get(clean.toLowerCase(Locale.ROOT));
        if (existing != null) return existing;

        String[] tokens = clean.split("\\s+");
        String deptStr = tokens.length >= 2 ? tokens[1] : (fallbackDept != null ? fallbackDept.getCode() : "CSE");
        String secIdentifier = tokens.length >= 3 ? tokens[2].toUpperCase(Locale.ROOT) : "A";
        int semester = inferSemesterFromSectionName(clean);
        int yearInt = (semester + 1) / 2;

        Department dept = fallbackDept;
        if (departmentRepository != null) {
            dept = departmentRepository.findByCode(deptStr)
                    .or(() -> departmentRepository.findByCode(deptStr.toUpperCase(Locale.ROOT)))
                    .or(() -> departmentRepository.findByName(deptStr))
                    .or(() -> departmentRepository.findAll().stream()
                            .filter(d -> (d.getCode() != null && d.getCode().trim().equalsIgnoreCase(deptStr))
                                    || (d.getName() != null && d.getName().trim().equalsIgnoreCase(deptStr)))
                            .findFirst())
                    .orElseGet(() -> {
                        Department d = new Department();
                        d.setCode(deptStr.toUpperCase(Locale.ROOT));
                        d.setName(deptStr);
                        return departmentRepository.save(d);
                    });
        }

        Course course = null;
        if (courseRepository != null && dept != null) {
            course = com.smarttimetable.common.util.IndianDegreeUtils
                    .resolveOrCreateCourse(courseRepository, dept, null);
        }
        if (course == null) {
            return null;
        }

        Section created = new Section();
        created.setSectionName(clean);
        created.setCourse(course);
        created.setSemester(semester);
        created.setYear(yearInt);
        created.setSectionIdentifier(secIdentifier);
        created.setStudentCount(60);
        created = sectionRepository.save(created);
        sectionByLowerName.put(clean.toLowerCase(Locale.ROOT), created);
        return created;
    }

    private TimeSlot ensureTimeSlotForReverseSync(List<TimeSlot> slots, int periodIdx) {
        for (TimeSlot s : slots) {
            if (s.getSlotNumber() != null && s.getSlotNumber() == periodIdx) {
                return s;
            }
        }
        String start = periodIdx == 8 ? "16:10" : String.format("%02d:00", Math.min(20, 8 + periodIdx));
        String end = periodIdx == 8 ? "17:00" : String.format("%02d:50", Math.min(20, 8 + periodIdx));
        TimeSlot created = timeSlotRepository.save(new TimeSlot(periodIdx, start, end));
        slots.add(created);
        return created;
    }

    private Subject findOrCreateSubjectForReverseSync(
            String subText, Department dept, int semester, List<Subject> allSubjects) {
        String clean = subText.trim();
        for (Subject s : allSubjects) {
            if ((s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(clean))
                    || (s.getSubjectName() != null && s.getSubjectName().equalsIgnoreCase(clean))) {
                return s;
            }
        }
        String code = clean.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (code.isEmpty()) code = "SUB" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        if (code.length() > 16) code = code.substring(0, 16);
        final String baseCode = code;
        boolean codeTaken = allSubjects.stream().anyMatch(s -> s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(baseCode));
        if (codeTaken) {
            if (clean.length() <= 16) {
                for (Subject s : allSubjects) {
                    if (s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(baseCode)) {
                        return s;
                    }
                }
            } else {
                int suffix = 2;
                while (true) {
                    String cand = baseCode.substring(0, Math.min(13, baseCode.length())) + "_" + suffix;
                    final String targetCand = cand;
                    if (allSubjects.stream().noneMatch(s -> s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(targetCand))) {
                        code = cand;
                        break;
                    }
                    suffix++;
                }
            }
        }
        Department targetDept = dept;
        if (targetDept == null && departmentRepository != null) {
            targetDept = departmentRepository.findAll().stream().findFirst().orElseGet(() -> {
                Department d = new Department();
                d.setCode("CSE");
                d.setName("Computer Science and Engineering");
                return departmentRepository.save(d);
            });
        }
        Subject created = new Subject();
        created.setSubjectCode(code);
        created.setSubjectName(clean);
        created.setDepartment(targetDept);
        created.setSemester(semester);
        created.setType(clean.toUpperCase(Locale.ROOT).contains("LAB") ? SubjectType.LAB : SubjectType.THEORY);
        created = subjectRepository.save(created);
        allSubjects.add(created);
        return created;
    }

    private static Classroom matchClassroomForReverseSync(String venueText, List<Classroom> allRooms) {
        if (venueText == null || venueText.trim().isEmpty()) return null;
        String q = venueText.trim().toLowerCase(Locale.ROOT);
        return allRooms.stream()
                .filter(r -> r.getRoomNumber() != null && r.getRoomNumber().trim().equalsIgnoreCase(q))
                .findFirst().orElse(null);
    }

    private static Laboratory matchLabForReverseSync(String venueText, List<Laboratory> allLabs) {
        if (venueText == null || venueText.trim().isEmpty()) return null;
        String q = venueText.trim().toLowerCase(Locale.ROOT);
        return allLabs.stream()
                .filter(l -> l.getLabName() != null && l.getLabName().trim().equalsIgnoreCase(q))
                .findFirst()
                .orElseGet(() -> q.length() >= 4 ? allLabs.stream()
                        .filter(l -> l.getLabName() != null && l.getLabName().trim().toLowerCase(Locale.ROOT).contains(q))
                        .findFirst().orElse(null) : null);
    }

    public static class FacultyConflictException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient List<Map<String, Object>> conflicts;

        public FacultyConflictException(List<Map<String, Object>> conflicts) {
            super(buildSummaryMessage(conflicts));
            this.conflicts = conflicts != null ? conflicts : Collections.emptyList();
        }

        public List<Map<String, Object>> getConflicts() {
            return conflicts;
        }

        private static String buildSummaryMessage(List<Map<String, Object>> conflicts) {
            if (conflicts == null || conflicts.isEmpty()) {
                return "Faculty is already assigned to another class for this period.";
            }
            Object firstMsg = conflicts.get(0).get("message");
            if (conflicts.size() == 1) {
                return String.valueOf(firstMsg);
            }
            return firstMsg + " (and " + (conflicts.size() - 1) + " more conflict(s))";
        }
    }

    /**
     * Returns all active-semester faculty class assignments across all sections for UI conflict hints.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getActiveFacultyAssignments() {
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<TimetableEntry> activeEntries = filterActiveSemesterEntries(timetableRepository.findAll());
        List<Map<String, Object>> result = new ArrayList<>();

        for (TimetableEntry entry : activeEntries) {
            String day = normalizeDay(entry.getDay());
            Integer slotNum = entry.getTimeSlot() != null ? entry.getTimeSlot().getSlotNumber() : null;
            if (day == null || slotNum == null || entry.getSection() == null || entry.getSubject() == null) {
                continue;
            }
            String subText = firstNonBlank(entry.getSubject().getSubjectName(), entry.getSubject().getSubjectCode(), "");
            if (subText.isEmpty() || subText.equalsIgnoreCase("FREE") || subText.equals("-")) {
                continue;
            }
            String secName = entry.getSection().getSectionName() != null ? entry.getSection().getSectionName().trim() : "";
            String venue = resolveVenueText(entry);
            List<Teacher> owners = resolveTeachersForEntry(entry, allTeachers);
            for (Teacher t : owners) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("teacherId", t.getId());
                item.put("teacherUsername", resolveCanonicalUsername(t));
                item.put("teacherEmployeeId", t.getEmployeeId() != null ? t.getEmployeeId() : "");
                item.put("teacherName", t.getName());
                item.put("teacherDisplayName", (t.getDisplayName() != null && !t.getDisplayName().isBlank()) ? t.getDisplayName().trim() : t.getName());
                item.put("facultyText", entry.getAssignedFaculty() != null ? entry.getAssignedFaculty() : "");
                item.put("sectionName", secName);
                item.put("subjectName", subText);
                item.put("venue", venue);
                item.put("day", day);
                item.put("slotNumber", slotNum);
                item.put("period", gridKeyForSlotNumber(slotNum));
                item.put("semester", entry.getSemester() != null ? entry.getSemester() : entry.getSection().getSemester());
                item.put("academicYear", entry.getAcademicYear() != null ? entry.getAcademicYear() : entry.getSection().getActiveAcademicYear());
                result.add(item);
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> findGridFacultyConflicts(
            String targetSectionName,
            Integer targetSemester,
            Map<String, Map<String, String>> gridData) {
        return findGridFacultyConflicts(targetSectionName, targetSemester, null, gridData);
    }

    /**
     * Checks whether any cell in gridData assigns a faculty member who is already assigned
     * to another class/section in the same semester parity & academic year on the same day and period.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> findGridFacultyConflicts(
            String targetSectionName,
            Integer targetSemester,
            String targetAcademicYear,
            Map<String, Map<String, String>> gridData) {
        if (gridData == null || gridData.isEmpty()) {
            return Collections.emptyList();
        }
        String cleanTarget = targetSectionName != null ? targetSectionName.trim() : "";
        String normTargetAy = AcademicYearUtils.normalizeAcademicYear(targetAcademicYear);
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<TimetableEntry> activeEntries = filterActiveSemesterEntries(timetableRepository.findAll());

        // (teacherId + "|" + day + "|" + slotNumber) -> existing entry info
        Map<String, TimetableEntry> occupiedByTeacherSlot = new LinkedHashMap<>();
        for (TimetableEntry existing : activeEntries) {
            String secName = (existing.getSection() != null && existing.getSection().getSectionName() != null)
                    ? existing.getSection().getSectionName().trim() : "";
            if (!cleanTarget.isEmpty() && secName.equalsIgnoreCase(cleanTarget)) {
                continue;
            }
            Integer existingSem = existing.getSemester() != null ? existing.getSemester()
                    : (existing.getSection() != null ? existing.getSection().getSemester() : null);
            if (targetSemester != null && existingSem != null && (targetSemester % 2) != (existingSem % 2)) {
                continue;
            }
            String existingAy = AcademicYearUtils.normalizeAcademicYear(
                    existing.getAcademicYear() != null && !existing.getAcademicYear().isBlank()
                            ? existing.getAcademicYear()
                            : (existing.getSection() != null ? existing.getSection().getActiveAcademicYear() : ""));
            if (!normTargetAy.isEmpty() && !existingAy.isEmpty()
                    && !AcademicYearUtils.academicYearMatches(normTargetAy, existingAy)) {
                continue;
            }
            String day = normalizeDay(existing.getDay());
            Integer slotNum = existing.getTimeSlot() != null ? existing.getTimeSlot().getSlotNumber() : null;
            if (day == null || slotNum == null) continue;
            for (Teacher owner : resolveTeachersForEntry(existing, allTeachers)) {
                if (owner.getId() != null) {
                    occupiedByTeacherSlot.putIfAbsent(owner.getId() + "|" + day + "|" + slotNum, existing);
                }
            }
        }

        List<Map<String, Object>> conflicts = new ArrayList<>();
        Set<String> dedupeKeys = new HashSet<>();

        for (Map.Entry<String, Map<String, String>> dayEntry : gridData.entrySet()) {
            String day = normalizeDay(dayEntry.getKey());
            Map<String, String> periods = dayEntry.getValue();
            if (day == null || periods == null) continue;

            for (Map.Entry<String, String> cellEntry : periods.entrySet()) {
                Integer slotNum = resolveSlotNumberForGridKey(cellEntry.getKey());
                if (slotNum == null) continue;
                String cellVal = cellEntry.getValue();
                if (cellVal == null || cellVal.trim().isEmpty()) continue;
                for (String segment : cellVal.split("\\s*\\|\\s*")) {
                    if (segment.trim().isEmpty()) continue;
                    String[] parts = segment.split(",");
                    String subText = parts.length > 0 ? parts[0].trim() : "";
                    String facText = parts.length > 1 ? parts[1].trim() : "";
                    if (subText.isEmpty() || subText.equalsIgnoreCase("FREE") || facText.isEmpty()) continue;

                    List<Teacher> requestedTeachers = matchTeachers(facText, allTeachers);
                    for (Teacher reqTeacher : requestedTeachers) {
                        if (reqTeacher.getId() == null) continue;
                        TimetableEntry existing = occupiedByTeacherSlot.get(reqTeacher.getId() + "|" + day + "|" + slotNum);
                        if (existing != null) {
                            String conflictKey = reqTeacher.getId() + "|" + day + "|" + slotNum;
                            if (dedupeKeys.add(conflictKey)) {
                                conflicts.add(buildConflictMap(reqTeacher, facText, day, slotNum, existing));
                            }
                        }
                    }
                }
            }
        }
        return conflicts;
    }

    /**
     * Checks whether assigning targetTeacher on targetDay/slotNumber conflicts with another section.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> findSingleEntryConflicts(TimetableEntry entry, Teacher targetTeacher, String targetDay) {
        if (entry == null || targetTeacher == null || targetTeacher.getId() == null || entry.getTimeSlot() == null) {
            return Collections.emptyList();
        }
        String day = normalizeDay(targetDay != null && !targetDay.isBlank() ? targetDay : entry.getDay());
        Integer slotNum = entry.getTimeSlot().getSlotNumber();
        if (day == null || slotNum == null) {
            return Collections.emptyList();
        }
        String ownSection = (entry.getSection() != null && entry.getSection().getSectionName() != null)
                ? entry.getSection().getSectionName().trim() : "";
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<TimetableEntry> activeEntries = filterActiveSemesterEntries(timetableRepository.findAll());

        List<Map<String, Object>> conflicts = new ArrayList<>();
        for (TimetableEntry existing : activeEntries) {
            if (existing.getId() != null && existing.getId().equals(entry.getId())) continue;
            String existingSec = (existing.getSection() != null && existing.getSection().getSectionName() != null)
                    ? existing.getSection().getSectionName().trim() : "";
            if (!ownSection.isEmpty() && existingSec.equalsIgnoreCase(ownSection)) continue;
            if (!day.equalsIgnoreCase(normalizeDay(existing.getDay()))) continue;
            Integer exSlot = existing.getTimeSlot() != null ? existing.getTimeSlot().getSlotNumber() : null;
            if (!Objects.equals(slotNum, exSlot)) continue;

            for (Teacher owner : resolveTeachersForEntry(existing, allTeachers)) {
                if (owner.getId() != null && owner.getId().equals(targetTeacher.getId())) {
                    String facLabel = (targetTeacher.getDisplayName() != null && !targetTeacher.getDisplayName().isBlank())
                            ? targetTeacher.getDisplayName() : targetTeacher.getName();
                    conflicts.add(buildConflictMap(targetTeacher, facLabel, day, slotNum, existing));
                    break;
                }
            }
        }
        return conflicts;
    }

    private static Map<String, Object> buildConflictMap(Teacher teacher, String requestedLabel, String day, int slotNum, TimetableEntry existing) {
        String teacherLabel = (teacher.getDisplayName() != null && !teacher.getDisplayName().isBlank())
                ? teacher.getDisplayName().trim()
                : (teacher.getName() != null && !teacher.getName().isBlank() ? teacher.getName().trim() : requestedLabel);
        String existingSec = (existing.getSection() != null && existing.getSection().getSectionName() != null)
                ? existing.getSection().getSectionName().trim() : "another class";
        String existingSub = existing.getSubject() != null
                ? firstNonBlank(existing.getSubject().getSubjectName(), existing.getSubject().getSubjectCode(), "")
                : "";
        String existingVenue = resolveVenueText(existing);
        String details = joinNonBlank(", ", existingSub, existingVenue);
        String slotLabel = slotNum == 8 ? "Activity (ACT)" : ("Period " + slotNum);
        String message = teacherLabel + " is already assigned to " + existingSec
                + (details.isEmpty() ? "" : " (" + details + ")")
                + " on " + day + " " + slotLabel + ".";

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("day", day);
        map.put("period", gridKeyForSlotNumber(slotNum));
        map.put("slotNumber", slotNum);
        map.put("faculty", teacherLabel);
        map.put("teacherUsername", resolveCanonicalUsername(teacher));
        map.put("existingSection", existingSec);
        map.put("existingSubject", existingSub);
        map.put("existingVenue", existingVenue);
        map.put("message", message);
        return map;
    }

    public static String gridKeyForSlotNumber(int slotNumber) {
        return slotNumber == 8 ? "ACT" : ("P" + slotNumber);
    }

    public static Integer resolveSlotNumberForGridKey(String rawKey) {
        if (rawKey == null) return null;
        String k = rawKey.trim().toUpperCase(Locale.ROOT);
        if (k.isEmpty() || k.equals("TEA") || k.equals("LUNCH") || k.equals("_HEADERS") || k.equals("_COLUMNS")) {
            return null;
        }
        if (k.equals("ACT") || k.equals("ACTIVITY")) {
            return 8;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^P(\\d+)(?:_.*)?$").matcher(k);
        if (m.matches()) {
            int n = Integer.parseInt(m.group(1));
            return n >= 1 ? n : null;
        }
        return null;
    }

    /**
     * Resolves the best matching Teacher for a faculty string (used when persisting TimetableEntry or syncing).
     */
    public Teacher matchBestTeacher(String facText, List<Teacher> allTeachers) {
        List<Teacher> matched = matchTeachers(facText, allTeachers);
        return matched.isEmpty() ? null : matched.get(0);
    }

    /**
     * Resolves one or more Teachers from a faculty string (supports multiple faculty separated by '/' or '&').
     */
    public List<Teacher> matchTeachers(String facText, List<Teacher> allTeachers) {
        if (facText == null || facText.trim().isEmpty() || allTeachers == null || allTeachers.isEmpty()) {
            return Collections.emptyList();
        }
        String raw = facText.trim();
        if (raw.equals("-") || raw.equalsIgnoreCase("FREE") || raw.equalsIgnoreCase("TBA")) {
            return Collections.emptyList();
        }

        String[] segments = raw.split("[/&+]");
        List<Teacher> matched = new ArrayList<>();
        Set<Long> seenTeacherIds = new HashSet<>();

        for (String seg : segments) {
            Teacher t = matchSingleTeacher(seg, allTeachers);
            if (t != null && (t.getId() == null || seenTeacherIds.add(t.getId()))) {
                matched.add(t);
            }
        }
        if (matched.isEmpty() && segments.length > 1) {
            Teacher whole = matchSingleTeacher(raw, allTeachers);
            if (whole != null) {
                matched.add(whole);
            }
        }
        return matched;
    }

    private static Teacher matchSingleTeacher(String facText, List<Teacher> allTeachers) {
        if (facText == null) return null;
        String cleaned = facText.trim();
        int commaIdx = cleaned.indexOf(',');
        if (commaIdx > 0) {
            cleaned = cleaned.substring(0, commaIdx).trim();
        }
        if (cleaned.isEmpty() || cleaned.equals("-")) return null;

        String lowerRaw = cleaned.toLowerCase(Locale.ROOT);
        Teacher best = null;
        int bestScore = 0;

        for (Teacher t : allTeachers) {
            int score = scoreTeacherMatch(lowerRaw, cleaned, t);
            if (score > bestScore) {
                bestScore = score;
                best = t;
            }
        }
        return bestScore > 0 ? best : null;
    }

    private static int scoreTeacherMatch(String lowerRaw, String cleanedQuery, Teacher t) {
        if (t.getUser() != null && t.getUser().getUsername() != null
                && t.getUser().getUsername().trim().equalsIgnoreCase(lowerRaw)) {
            return 2000;
        }
        if (t.getEmployeeId() != null && t.getEmployeeId().trim().equalsIgnoreCase(lowerRaw)) {
            return 2000;
        }

        int qGender = detectTitleGender(cleanedQuery);
        String qCompact = compactNameWithoutTitle(cleanedQuery);
        List<String> qTokens = nameTokensWithoutTitle(cleanedQuery);
        if (qTokens.isEmpty()) return 0;

        List<String> qLong = qTokens.stream().filter(tok -> tok.length() >= 2).toList();
        List<String> qInitials = qTokens.stream().filter(tok -> tok.length() == 1).toList();
        List<String> qSorted = new ArrayList<>(qTokens);
        Collections.sort(qSorted);
        String qLongJoined = String.join("", qLong);
        String qPhonetic = phoneticKey(qLongJoined);

        int best = 0;
        for (String cand : teacherCandidateNames(t)) {
            int cGender = detectTitleGender(cand);
            if (qGender != 0 && cGender != 0 && qGender != cGender) {
                continue;
            }
            String cCompact = compactNameWithoutTitle(cand);
            List<String> cTokens = nameTokensWithoutTitle(cand);
            if (cTokens.isEmpty()) continue;

            if (!qCompact.isEmpty() && qCompact.equals(cCompact)) {
                best = Math.max(best, 1500);
                continue;
            }

            List<String> cSorted = new ArrayList<>(cTokens);
            Collections.sort(cSorted);
            if (qSorted.equals(cSorted)) {
                best = Math.max(best, 1300);
                continue;
            }

            List<String> cLong = cTokens.stream().filter(tok -> tok.length() >= 2).toList();
            List<String> cInitials = cTokens.stream().filter(tok -> tok.length() == 1).toList();
            String cLongJoined = String.join("", cLong);
            String cPhonetic = phoneticKey(cLongJoined);

            boolean initialsConflict = !qInitials.isEmpty() && !cInitials.isEmpty()
                    && qInitials.stream().noneMatch(cInitials::contains);
            if (initialsConflict) {
                continue;
            }

            // Extra full words in C not in Q must match an initial in Q (prevent "Karthick R" matching "Ms.Nithya Karthick")
            List<String> extraC = cLong.stream().filter(tok -> tok.length() >= 3 && !qLong.contains(tok)).toList();
            List<String> extraQ = qLong.stream().filter(tok -> tok.length() >= 3 && !cLong.contains(tok)).toList();
            boolean qInitCoversExtraC = extraC.stream().allMatch(ew -> qInitials.contains(ew.substring(0, 1)));
            boolean cInitCoversExtraQ = extraQ.stream().allMatch(qw -> cInitials.contains(qw.substring(0, 1)));
            boolean unmatchedExtraConflict = !extraC.isEmpty() && !qInitCoversExtraC
                    || (!extraQ.isEmpty() && !cInitCoversExtraQ);
            boolean longSubsetStrictOk = !unmatchedExtraConflict
                    && (extraC.isEmpty() || qInitials.stream().allMatch(qi ->
                        cInitials.contains(qi) || extraC.stream().anyMatch(ew -> ew.startsWith(qi))))
                    && (extraQ.isEmpty() || cInitials.stream().allMatch(ci ->
                        qInitials.contains(ci) || extraQ.stream().anyMatch(qw -> qw.startsWith(ci))));

            if (!qLongJoined.isEmpty() && qLongJoined.equals(cLongJoined) && (qInitials.isEmpty() || cInitials.isEmpty() || qInitials.stream().anyMatch(cInitials::contains))) {
                boolean initialsExact = !qInitials.isEmpty() && qInitials.equals(cInitials);
                best = Math.max(best, initialsExact ? 1150 : 950);
                continue;
            }
            if (qPhonetic.length() >= 4 && qPhonetic.equals(cPhonetic) && (qInitials.isEmpty() || cInitials.isEmpty() || qInitials.stream().anyMatch(cInitials::contains))) {
                boolean initialsExact = !qInitials.isEmpty() && qInitials.equals(cInitials);
                best = Math.max(best, initialsExact ? 1100 : 900);
                continue;
            }

            List<String> qMain = qTokens.stream().filter(tok -> tok.length() >= 3).toList();
            if (!qMain.isEmpty() && qMain.stream().allMatch(cTokens::contains) && longSubsetStrictOk) {
                boolean initialsExact = !qInitials.isEmpty() && qInitials.equals(cInitials);
                int s = 700 + (initialsExact ? 200 : 0) + qMain.size() * 20;
                best = Math.max(best, s);
                continue;
            }

            if (qPhonetic.length() >= 5 && cPhonetic.length() >= 5
                    && qPhonetic.equals(cPhonetic) && longSubsetStrictOk) {
                best = Math.max(best, 400);
            }
        }
        return best;
    }

    private static int detectTitleGender(String raw) {
        if (raw == null) return 0;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.matches("^(?:mr)\\.?\\s*.*")) return 1;
        if (s.matches("^(?:ms|mrs|miss|smt)\\.?\\s*.*")) return -1;
        return 0;
    }

    private static String phoneticKey(String s) {
        if (s == null) return "";
        String norm = s.toLowerCase(Locale.ROOT)
                .replace("ck", "k")
                .replace("ee", "i")
                .replace("oo", "u");
        if (norm.length() >= 6) {
            norm = norm.replace("rn", "m").replace("iy", "i").replace("y", "i");
        }
        return norm;
    }

    public List<Teacher> resolveTeachersForEntry(TimetableEntry entry, List<Teacher> allTeachers) {
        String assignedFac = entry.getAssignedFaculty();
        if (assignedFac != null && !assignedFac.trim().isEmpty()) {
            String trimmed = assignedFac.trim();
            if ("-".equals(trimmed) || "TBA".equalsIgnoreCase(trimmed) || "UNASSIGNED".equalsIgnoreCase(trimmed)) {
                return Collections.emptyList();
            }
            return matchTeachers(trimmed, allTeachers);
        }
        if (entry.getTeacher() != null) {
            return List.of(entry.getTeacher());
        }
        return Collections.emptyList();
    }

    @Transactional(readOnly = true)
    public List<TimetableEntry> findActiveEntriesForTeacher(Teacher teacher) {
        if (teacher == null || teacher.getId() == null) {
            return Collections.emptyList();
        }
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<TimetableEntry> activeEntries = filterActiveSemesterEntries(timetableRepository.findAll());
        List<TimetableEntry> out = new ArrayList<>();
        for (TimetableEntry entry : activeEntries) {
            String assignedFac = entry.getAssignedFaculty() != null ? entry.getAssignedFaculty().trim() : "";
            boolean matches;
            if (!assignedFac.isEmpty()) {
                if ("-".equals(assignedFac) || "TBA".equalsIgnoreCase(assignedFac) || "UNASSIGNED".equalsIgnoreCase(assignedFac)) {
                    matches = false;
                } else {
                    List<Teacher> resolved = resolveTeachersForEntry(entry, allTeachers);
                    matches = resolved.stream().anyMatch(t -> Objects.equals(t.getId(), teacher.getId()))
                            || (resolved.isEmpty() && entry.getTeacher() != null && Objects.equals(entry.getTeacher().getId(), teacher.getId()));
                }
            } else {
                matches = entry.getTeacher() != null && Objects.equals(entry.getTeacher().getId(), teacher.getId());
            }
            if (matches) {
                out.add(entry);
            }
        }
        return out;
    }

    public List<TimetableEntry> filterActiveSemesterEntries(List<TimetableEntry> allEntries) {
        Map<Long, List<TimetableEntry>> bySection = new LinkedHashMap<>();
        List<TimetableEntry> noSection = new ArrayList<>();
        for (TimetableEntry e : allEntries) {
            if (e.getSection() != null && e.getSection().getId() != null) {
                bySection.computeIfAbsent(e.getSection().getId(), k -> new ArrayList<>()).add(e);
            } else {
                noSection.add(e);
            }
        }

        List<TimetableEntry> result = new ArrayList<>(noSection);
        for (List<TimetableEntry> secEntries : bySection.values()) {
            if (secEntries.isEmpty()) continue;
            Section sec = secEntries.get(0).getSection();
            AcademicYearUtils.ResolvedSectionTarget latestTarget =
                    AcademicYearUtils.resolveLatestForSection(sec, sectionSemesterTimetableRepository);
            Integer activeSem = latestTarget.semester() != null ? latestTarget.semester() : sec.getSemester();
            String activeAy = !latestTarget.academicYear().isEmpty()
                    ? latestTarget.academicYear()
                    : AcademicYearUtils.normalizeAcademicYear(sec.getActiveAcademicYear());

            if (activeSem != null) {
                List<TimetableEntry> exactBoth = new ArrayList<>();
                List<TimetableEntry> semOnly = new ArrayList<>();
                for (TimetableEntry e : secEntries) {
                    if (e.getSemester() == null || Objects.equals(e.getSemester(), activeSem)) {
                        semOnly.add(e);
                        String eAy = AcademicYearUtils.normalizeAcademicYear(e.getAcademicYear());
                        if (activeAy.isEmpty() || eAy.isEmpty() || AcademicYearUtils.academicYearMatches(eAy, activeAy)) {
                            exactBoth.add(e);
                        }
                    }
                }
                if (!exactBoth.isEmpty()) {
                    result.addAll(exactBoth);
                    continue;
                }
                if (!semOnly.isEmpty()) {
                    result.addAll(semOnly);
                    continue;
                }
            }

            Integer maxSem = null;
            for (TimetableEntry e : secEntries) {
                if (e.getSemester() != null && (maxSem == null || e.getSemester() > maxSem)) {
                    maxSem = e.getSemester();
                }
            }
            for (TimetableEntry e : secEntries) {
                if (maxSem == null || e.getSemester() == null || Objects.equals(e.getSemester(), maxSem)) {
                    result.add(e);
                }
            }
        }
        return result;
    }

    private static List<String> teacherCandidateNames(Teacher t) {
        List<String> names = new ArrayList<>(3);
        if (t.getDisplayName() != null && !t.getDisplayName().isBlank()) {
            String d = t.getDisplayName().trim();
            int comma = d.indexOf(',');
            names.add(comma > 0 ? d.substring(0, comma).trim() : d);
        }
        String full = ((t.getFirstName() != null ? t.getFirstName() : "") + " "
                + (t.getLastName() != null ? t.getLastName() : "")).trim();
        if (!full.isEmpty()) {
            names.add(full);
        }
        return names;
    }

    private static String stripLeadingTitle(String input) {
        String s = input == null ? "" : input.trim();
        String prev;
        do {
            prev = s;
            s = TITLE_PREFIX.matcher(s).replaceFirst("").trim();
        } while (!s.equals(prev));
        return s;
    }

    private static String compactNameWithoutTitle(String input) {
        return stripLeadingTitle(input)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }

    private static List<String> nameTokensWithoutTitle(String input) {
        String s = stripLeadingTitle(input).toLowerCase(Locale.ROOT);
        String[] parts = s.split("[^a-z0-9]+");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    public static String resolveCanonicalUsername(Teacher t) {
        if (t == null) return null;
        if (t.getUser() != null && t.getUser().getUsername() != null && !t.getUser().getUsername().isBlank()) {
            return t.getUser().getUsername().trim().toLowerCase(Locale.ROOT);
        }
        if (t.getEmployeeId() != null && !t.getEmployeeId().isBlank()) {
            return t.getEmployeeId().trim().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static String resolveVenueText(TimetableEntry entry) {
        String v = firstNonBlank(
                entry.getAssignedVenue(),
                entry.getClassroom() != null ? entry.getClassroom().getRoomNumber() : null,
                entry.getLaboratory() != null ? entry.getLaboratory().getLabName() : null,
                ""
        );
        if (v.equals("-") || v.equalsIgnoreCase("FREE") || v.equalsIgnoreCase("TBA")) {
            return "";
        }
        return v;
    }

    private static String normalizeDay(String rawDay) {
        if (rawDay == null) return null;
        String clean = rawDay.trim();
        for (String d : VALID_DAYS) {
            if (d.equalsIgnoreCase(clean)) {
                return d;
            }
        }
        return null;
    }

    private static Map<String, Object> parseJsonMap(String dataJson, ObjectMapper jsonMapper) {
        if (dataJson == null || dataJson.trim().isEmpty() || dataJson.trim().equals("{}")) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> map = jsonMapper.readValue(dataJson, new TypeReference<LinkedHashMap<String, Object>>() {});
            return map != null ? map : new LinkedHashMap<>();
        } catch (Exception ignored) {
            return new LinkedHashMap<>();
        }
    }

    private static Map<String, String> extractAutoSyncedMap(Object obj) {
        Map<String, String> out = new LinkedHashMap<>();
        if (obj instanceof Map<?, ?> raw) {
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    out.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                }
            }
        }
        return out;
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) return "";
        for (String c : candidates) {
            if (c != null && !c.trim().isEmpty()) {
                return c.trim();
            }
        }
        return "";
    }

    private static String joinNonBlank(String sep, String... parts) {
        List<String> nonBlank = new ArrayList<>();
        for (String p : parts) {
            if (p != null && !p.trim().isEmpty()) {
                nonBlank.add(p.trim());
            }
        }
        return String.join(sep, nonBlank);
    }
}
