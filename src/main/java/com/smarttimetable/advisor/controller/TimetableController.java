package com.smarttimetable.advisor.controller;

import com.smarttimetable.admin.dto.ConflictReportDto;
import com.smarttimetable.admin.dto.TimetableEntryDto;
import com.smarttimetable.admin.dto.TimetableGenerateRequest;
import com.smarttimetable.admin.dto.TimetableResponse;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.admin.entity.Laboratory;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.common.util.AcademicYearUtils;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.admin.service.ConflictService;
import com.smarttimetable.admin.service.TimetableGeneratorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.entity.Student;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.web.multipart.MultipartFile;
import com.smarttimetable.admin.service.AiTimetableParserService;
@RestController
@RequestMapping("/api/timetable")
@CrossOrigin(origins = "*")
public class TimetableController {

    private static final Logger log = LoggerFactory.getLogger(TimetableController.class);

    @Autowired
    private TimetableGeneratorService timetableGeneratorService;

    @Autowired
    private TimetableRepository timetableRepository;
    
    @Autowired
    private AiTimetableParserService aiTimetableParserService;

    @Autowired
    private com.smarttimetable.admin.service.ExcelImportService excelImportService;

    @Autowired
    private com.smarttimetable.faculty.service.FacultyTimetableSyncService facultyTimetableSyncService;

    @Autowired(required = false)
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    private String extractLayoutJson(java.util.Map<String, Object> request) {
        if (request == null) return null;
        Object cols = request.get("columns");
        Object hdrs = request.get("headers");
        if (cols == null && hdrs == null) return null;
        try {
            java.util.Map<String, Object> layout = new java.util.LinkedHashMap<>();
            if (cols != null) layout.put("columns", cols);
            if (hdrs != null) layout.put("headers", hdrs);
            com.fasterxml.jackson.databind.ObjectMapper om = objectMapper != null
                    ? objectMapper
                    : new com.fasterxml.jackson.databind.ObjectMapper();
            return om.writeValueAsString(layout);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean parseOptionalBoolean(Object raw) {
        if (raw == null) return false;
        if (raw instanceof Boolean b) return b;
        String s = raw.toString().trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s) || "yes".equalsIgnoreCase(s);
    }

    private static Integer parseOptionalInteger(Object raw) {
        if (raw == null) return null;
        String s = raw.toString().trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return null;
        return Integer.valueOf(s);
    }

    @PostMapping("/upload-image")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> parseTimetableImage(@RequestParam("file") MultipartFile file) {
        try {
            return ResponseEntity.ok(aiTimetableParserService.parseTimetableFile(file));
        } catch (Exception e) {
            log.error("Timetable upload parsing failed", e);
            return ResponseEntity.badRequest().body(java.util.Map.of("error", e.getMessage() != null ? e.getMessage() : "Upload parsing failed"));
        }
    }

    @PostMapping("/assign-class")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> assignUploadedClassTimetable(@RequestBody java.util.Map<String, Object> request) {
        try {
            if (request == null) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Request body is required."));
            }
            String dept = safeString(request.get("department"));
            String year = safeString(request.get("year"));
            String sec = safeString(request.get("sectionCode"));
            String sectionName = safeString(request.get("sectionName"));
            String classAdvisor = safeString(request.get("classAdvisor"));
            Integer semester = parseOptionalInteger(request.get("semester"));
            String academicYear = safeString(request.get("academicYear"));
            Integer batchStartYear = null;
            try {
                batchStartYear = parseOptionalInteger(request.get("batchStartYear"));
            } catch (NumberFormatException ignored) { /* ignored */ }
            java.util.Map<String, java.util.Map<String, String>> gridData = safeGridMap(request.get("grid"));
            List<java.util.Map<String, Object>> courseCatalog = safeMapList(request.get("courseCatalog"));
            String layoutJson = extractLayoutJson(request);
            boolean allowConflictOverride = parseOptionalBoolean(request.get("allowConflictOverride"));
            List<java.util.Map<String, Object>> conflictResolutions = safeMapList(request.get("conflictResolutions"));
            return ResponseEntity.ok(excelImportService.assignUploadedClassTimetable(
                    dept, year, sec, sectionName, classAdvisor, semester, academicYear, batchStartYear,
                    gridData, layoutJson, courseCatalog, allowConflictOverride, conflictResolutions));
        } catch (com.smarttimetable.faculty.service.FacultyTimetableSyncService.FacultyConflictException conflictEx) {
            return ResponseEntity.status(409).body(java.util.Map.of(
                    "error", conflictEx.getMessage(),
                    "conflicts", conflictEx.getConflicts()));
        } catch (Exception e) {
            log.error("Class timetable assignment failed", e);
            return ResponseEntity.badRequest().body(java.util.Map.of("error", e.getMessage() != null ? e.getMessage() : "Class assignment failed"));
        }
    }

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private ClassroomRepository classroomRepository;

    @Autowired
    private LaboratoryRepository laboratoryRepository;

    @Autowired
    private ConflictService conflictService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired(required = false)
    private SectionRepository sectionRepository;

    @Autowired(required = false)
    private SectionSemesterTimetableRepository sectionSemesterTimetableRepository;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<TimetableEntryDto>> getAllTimetableEntries(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).build();
        }
        if (authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"))) {
            String username = authentication.getName();
            User user = userRepository.findByUsername(username)
                    .or(() -> userRepository.findAllByUsernameIgnoreCase(username).stream().findFirst())
                    .orElse(null);
            if (user != null) {
                Student student = studentRepository.findByUserId(user.getId()).orElse(null);
                if (student != null && student.getSection() != null) {
                    AcademicYearUtils.ResolvedSectionTarget resolved = AcademicYearUtils.resolveForSectionAndSemester(
                            student.getSection(),
                            student.getSemester(),
                            student.getAcademicYear(),
                            sectionSemesterTimetableRepository
                    );
                    Integer targetSem = resolved.semester();
                    String targetAy = resolved.academicYear();
                    List<TimetableEntry> entries = timetableRepository.findBySectionId(student.getSection().getId()).stream()
                            .filter(e -> targetSem == null || java.util.Objects.equals(e.getSemester(), targetSem))
                            .filter(e -> targetAy.isEmpty() || e.getAcademicYear() == null || e.getAcademicYear().isBlank()
                                    || AcademicYearUtils.academicYearMatches(e.getAcademicYear(), targetAy))
                            .collect(Collectors.toList());
                    return ResponseEntity.ok(entries.stream()
                            .map(timetableGeneratorService::convertToDto)
                            .collect(Collectors.toList()));
                }
            }
            return ResponseEntity.ok(java.util.Collections.emptyList());
        }
        
        if (authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_FACULTY"))) {
            String username = authentication.getName();
            User user = userRepository.findByUsername(username)
                    .or(() -> userRepository.findAllByUsernameIgnoreCase(username).stream().findFirst())
                    .orElse(null);
            if (user != null) {
                Teacher teacher = teacherRepository.findByUserId(user.getId()).orElse(null);
                if (teacher != null) {
                    List<TimetableEntry> entries = facultyTimetableSyncService.findActiveEntriesForTeacher(teacher);
                    return ResponseEntity.ok(entries.stream()
                            .map(timetableGeneratorService::convertToDto)
                            .collect(Collectors.toList()));
                }
            }
            return ResponseEntity.ok(java.util.Collections.emptyList());
        }
        
        List<TimetableEntry> entries = timetableRepository.findAll();
        return ResponseEntity.ok(entries.stream()
                .map(timetableGeneratorService::convertToDto)
                .collect(Collectors.toList()));
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @Transactional
    public ResponseEntity<TimetableResponse> generateTimetable(@RequestBody TimetableGenerateRequest request) {
        TimetableResponse response = timetableGeneratorService.generateTimetable(request);
        facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/regenerate")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @Transactional
    public ResponseEntity<TimetableResponse> regenerateTimetable(@RequestBody TimetableGenerateRequest request) {
        return generateTimetable(request);
    }

    // Faculty & Admin Period Update Access
    @PutMapping("/entry/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @Transactional
    public ResponseEntity<?> updatePeriodEntry(
            @PathVariable Long id,
            @RequestParam(required = false) Long teacherId,
            @RequestParam(required = false) Long classroomId,
            @RequestParam(required = false) Long laboratoryId,
            @RequestParam(required = false) String day
    ) {
        TimetableEntry entry = timetableRepository.findById(id).orElse(null);
        if (entry == null) {
            return ResponseEntity.notFound().build();
        }
        if (classroomId != null && laboratoryId != null) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Choose either a classroom or a laboratory, not both."));
        }
        Teacher targetTeacher = entry.getTeacher();
        if (teacherId != null) {
            targetTeacher = teacherRepository.findById(teacherId).orElse(null);
            if (targetTeacher == null) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Selected teacher was not found."));
            }
        }
        Classroom targetRoom = entry.getClassroom();
        Laboratory targetLab = entry.getLaboratory();
        if (classroomId != null) {
            targetRoom = classroomRepository.findById(classroomId).orElse(null);
            if (targetRoom == null) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Selected classroom was not found."));
            }
            targetLab = null;
        } else if (laboratoryId != null) {
            targetLab = laboratoryRepository.findById(laboratoryId).orElse(null);
            if (targetLab == null) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Selected laboratory was not found."));
            }
            targetRoom = null;
        }

        String rawDay = (day != null && !day.isBlank()) ? day.trim() : entry.getDay();
        String targetDay = normalizeDayTitleCase(rawDay);
        List<java.util.Map<String, Object>> conflicts = facultyTimetableSyncService.findSingleEntryConflicts(entry, targetTeacher, targetDay);
        if (!conflicts.isEmpty()) {
            return ResponseEntity.status(409).body(java.util.Map.of(
                    "error", String.valueOf(conflicts.get(0).get("message")),
                    "conflicts", conflicts));
        }
        if (entry.getTimeSlot() != null) {
            Integer slotNum = entry.getTimeSlot().getSlotNumber();
            for (TimetableEntry other : facultyTimetableSyncService.filterActiveSemesterEntries(timetableRepository.findAll())) {
                if (java.util.Objects.equals(other.getId(), entry.getId())) continue;
                if (entry.getSemester() != null && other.getSemester() != null
                        && !java.util.Objects.equals(entry.getSemester(), other.getSemester())) continue;
                if (other.getDay() == null || !other.getDay().trim().equalsIgnoreCase(targetDay)) continue;
                if (other.getTimeSlot() == null || !java.util.Objects.equals(other.getTimeSlot().getSlotNumber(), slotNum)) continue;
                if (entry.getSection() != null && other.getSection() != null
                        && java.util.Objects.equals(entry.getSection().getId(), other.getSection().getId())) {
                    return ResponseEntity.status(409).body(java.util.Map.of(
                            "error", "Section already has a class scheduled on " + targetDay + " Period " + slotNum + "."));
                }
                if (targetRoom != null && other.getClassroom() != null
                        && java.util.Objects.equals(targetRoom.getId(), other.getClassroom().getId())) {
                    return ResponseEntity.status(409).body(java.util.Map.of(
                            "error", "Classroom " + targetRoom.getRoomNumber() + " is already occupied on " + targetDay + " Period " + slotNum + "."));
                }
                if (targetLab != null && other.getLaboratory() != null
                        && java.util.Objects.equals(targetLab.getId(), other.getLaboratory().getId())) {
                    return ResponseEntity.status(409).body(java.util.Map.of(
                            "error", "Laboratory " + targetLab.getLabName() + " is already occupied on " + targetDay + " Period " + slotNum + "."));
                }
            }
        }

        if (teacherId != null && targetTeacher != null) {
            entry.setTeacher(targetTeacher);
            entry.setAssignedFaculty(targetTeacher.getDisplayName() != null && !targetTeacher.getDisplayName().isBlank()
                    ? targetTeacher.getDisplayName() : targetTeacher.getName());
        }
        if (classroomId != null && targetRoom != null) {
            entry.setClassroom(targetRoom);
            entry.setLaboratory(null);
            entry.setAssignedVenue(targetRoom.getRoomNumber());
        } else if (laboratoryId != null && targetLab != null) {
            entry.setLaboratory(targetLab);
            entry.setClassroom(null);
            entry.setAssignedVenue(targetLab.getLabName());
        }
        if (day != null && !day.isBlank()) {
            entry.setDay(targetDay);
        }
        TimetableEntry updated = timetableRepository.save(entry);
        facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables();
        return ResponseEntity.ok(timetableGeneratorService.convertToDto(updated));
    }

    @GetMapping("/conflicts")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<ConflictReportDto> getConflicts() {
        return ResponseEntity.ok(conflictService.checkConflicts(null));
    }

    @GetMapping("/teacher/{teacherId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<TimetableEntryDto>> getTeacherTimetable(@PathVariable Long teacherId) {
        Teacher teacher = teacherRepository.findById(teacherId).orElse(null);
        List<TimetableEntry> entries = teacher != null
                ? facultyTimetableSyncService.findActiveEntriesForTeacher(teacher)
                : java.util.Collections.emptyList();
        return ResponseEntity.ok(entries.stream()
                .map(timetableGeneratorService::convertToDto)
                .collect(Collectors.toList()));
    }

    @GetMapping("/section/{sectionId}")
    public ResponseEntity<List<TimetableEntryDto>> getSectionTimetable(
            @PathVariable Long sectionId,
            @RequestParam(required = false) Integer semester,
            @RequestParam(required = false) String academicYear,
            Authentication authentication) {
        Section sec = sectionRepository != null ? sectionRepository.findById(sectionId).orElse(null) : null;
        Integer studentSem = null;
        String studentAy = null;
        final boolean isStudentRole = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"));
        if (authentication != null && isStudentRole) {
            String username = authentication.getName();
            User user = userRepository.findByUsername(username)
                    .or(() -> userRepository.findAllByUsernameIgnoreCase(username).stream().findFirst())
                    .orElse(null);
            if (user == null) {
                return ResponseEntity.status(403).build();
            }
            Student student = studentRepository.findByUserId(user.getId()).orElse(null);
            if (student == null || student.getSection() == null || !student.getSection().getId().equals(sectionId)) {
                return ResponseEntity.status(403).build();
            }
            AcademicYearUtils.ResolvedSectionTarget resolved = AcademicYearUtils.resolveForSectionAndSemester(
                    student.getSection(), student.getSemester(), student.getAcademicYear(), sectionSemesterTimetableRepository);
            studentSem = resolved.semester();
            studentAy = resolved.academicYear();
        }
        final boolean strictAyRequested = isStudentRole || (academicYear != null && !academicYear.isBlank());
        final Integer filterSem;
        final String filterAy;
        if (studentSem != null) {
            filterSem = studentSem;
            filterAy = studentAy != null ? studentAy : "";
        } else if (semester != null || (academicYear != null && !academicYear.isBlank())) {
            AcademicYearUtils.ResolvedSectionTarget resolved = AcademicYearUtils.resolveForSectionAndSemester(
                    sec, semester, academicYear, sectionSemesterTimetableRepository);
            filterSem = resolved.semester();
            filterAy = academicYear != null && !academicYear.isBlank()
                    ? AcademicYearUtils.normalizeAcademicYear(academicYear)
                    : resolved.academicYear();
        } else {
            AcademicYearUtils.ResolvedSectionTarget latest = AcademicYearUtils.resolveLatestForSection(
                    sec, sectionSemesterTimetableRepository);
            filterSem = latest.semester();
            filterAy = latest.academicYear();
        }

        List<TimetableEntry> entries = timetableRepository.findBySectionId(sectionId);
        if (filterSem != null) {
            entries = entries.stream()
                    .filter(e -> java.util.Objects.equals(e.getSemester(), filterSem))
                    .collect(Collectors.toList());
        }
        if (filterAy != null && !filterAy.isEmpty()) {
            List<TimetableEntry> ayMatched = entries.stream()
                    .filter(e -> e.getAcademicYear() == null || e.getAcademicYear().isBlank()
                            || AcademicYearUtils.academicYearMatches(e.getAcademicYear(), filterAy))
                    .collect(Collectors.toList());
            if (!ayMatched.isEmpty() || strictAyRequested || entries.isEmpty()) {
                entries = ayMatched;
            } else {
                // Caller queried without an explicit academicYear (e.g. ?semester=3) while Section's active AY moved on;
                // fall back to the most recent academicYear actually present within that semester's rows.
                String fallbackEntryAy = null;
                for (int idx = entries.size() - 1; idx >= 0; idx--) {
                    String candAy = AcademicYearUtils.normalizeAcademicYear(entries.get(idx).getAcademicYear());
                    if (!candAy.isEmpty()) {
                        fallbackEntryAy = candAy;
                        break;
                    }
                }
                if (fallbackEntryAy != null) {
                    final String targetFallbackAy = fallbackEntryAy;
                    entries = entries.stream()
                            .filter(e -> e.getAcademicYear() == null || e.getAcademicYear().isBlank()
                                    || AcademicYearUtils.academicYearMatches(e.getAcademicYear(), targetFallbackAy))
                            .collect(Collectors.toList());
                }
            }
        }
        return ResponseEntity.ok(entries.stream()
                .map(timetableGeneratorService::convertToDto)
                .collect(Collectors.toList()));
    }

    @GetMapping("/room/{classroomId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<TimetableEntryDto>> getClassroomTimetable(@PathVariable Long classroomId) {
        List<TimetableEntry> entries = facultyTimetableSyncService.filterActiveSemesterEntries(timetableRepository.findByClassroomId(classroomId));
        return ResponseEntity.ok(entries.stream()
                .map(timetableGeneratorService::convertToDto)
                .collect(Collectors.toList()));
    }

    @GetMapping("/lab/{laboratoryId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<TimetableEntryDto>> getLaboratoryTimetable(@PathVariable Long laboratoryId) {
        List<TimetableEntry> entries = facultyTimetableSyncService.filterActiveSemesterEntries(timetableRepository.findByLaboratoryId(laboratoryId));
        return ResponseEntity.ok(entries.stream()
                .map(timetableGeneratorService::convertToDto)
                .collect(Collectors.toList()));
    }

    @DeleteMapping("/clear")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Transactional
    public ResponseEntity<Void> clearTimetable() {
        timetableRepository.deleteAll();
        facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables();
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @PostMapping("/import-excel")
    public ResponseEntity<?> importExcel(@RequestParam("file") MultipartFile file,
                                         @RequestParam("section") String sectionName,
                                         @RequestParam(value = "semester", required = false) Integer semester,
                                         @RequestParam(value = "academicYear", required = false) String academicYear) {
        try {
            java.util.Map<String, Object> result = excelImportService.importTimetableExcel(file, sectionName, semester, academicYear);
            return ResponseEntity.ok(result);
        } catch (com.smarttimetable.faculty.service.FacultyTimetableSyncService.FacultyConflictException conflictEx) {
            return ResponseEntity.status(409).body(java.util.Map.of(
                    "error", conflictEx.getMessage(),
                    "conflicts", conflictEx.getConflicts()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Excel import failed: " + e.getMessage()));
        }
    }

    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @PostMapping("/check-faculty-conflicts")
    public ResponseEntity<?> checkFacultyConflicts(@RequestBody java.util.Map<String, Object> request) {
        try {
            if (request == null) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Request body is required."));
            }
            String sectionName = safeString(request.get("section"));
            Integer semester = parseOptionalInteger(request.get("semester"));
            String academicYear = safeString(request.get("academicYear"));
            java.util.Map<String, java.util.Map<String, String>> gridData = safeGridMap(request.get("grid"));
            List<java.util.Map<String, Object>> conflicts = facultyTimetableSyncService.findGridFacultyConflicts(
                    sectionName, semester, academicYear, gridData);
            return ResponseEntity.ok(java.util.Map.of(
                    "hasConflicts", !conflicts.isEmpty(),
                    "conflicts", conflicts));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", e.getMessage() != null ? e.getMessage() : "Invalid conflict check payload."));
        }
    }

    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @PostMapping("/save-manual")
    public ResponseEntity<?> saveManualTimetable(@RequestBody java.util.Map<String, Object> request) {
        try {
            if (request == null) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Request body is required."));
            }
            String sectionName = safeString(request.get("section"));
            Integer semester = parseOptionalInteger(request.get("semester"));
            String academicYear = safeString(request.get("academicYear"));
            String rawYr = safeString(request.get("year"));
            Integer yearLevel = rawYr != null ? AcademicYearUtils.parseYearToInt(rawYr) : null;
            Integer batchStartYear = null;
            try {
                batchStartYear = parseOptionalInteger(request.get("batchStartYear"));
            } catch (NumberFormatException ignored) { /* ignored */ }
            java.util.Map<String, java.util.Map<String, String>> gridData = safeGridMap(request.get("grid"));
            List<java.util.Map<String, Object>> courseCatalog = safeMapList(request.get("courseCatalog"));
            String layoutJson = extractLayoutJson(request);
            boolean allowConflictOverride = parseOptionalBoolean(request.get("allowConflictOverride"));
            List<java.util.Map<String, Object>> conflictResolutions = safeMapList(request.get("conflictResolutions"));
            java.util.Map<String, Object> result = excelImportService.saveManualTimetable(
                    sectionName, semester, academicYear, yearLevel, batchStartYear, gridData, layoutJson, courseCatalog, allowConflictOverride, conflictResolutions);
            return ResponseEntity.ok(result);
        } catch (com.smarttimetable.faculty.service.FacultyTimetableSyncService.FacultyConflictException conflictEx) {
            return ResponseEntity.status(409).body(java.util.Map.of(
                    "error", conflictEx.getMessage(),
                    "conflicts", conflictEx.getConflicts()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Manual save failed: " + e.getMessage()));
        }
    }

    private static String safeString(Object raw) {
        return raw != null ? raw.toString() : null;
    }

    private static java.util.Map<String, java.util.Map<String, String>> safeGridMap(Object raw) {
        if (!(raw instanceof java.util.Map<?, ?> outer)) return null;
        java.util.Map<String, java.util.Map<String, String>> out = new java.util.LinkedHashMap<>();
        for (java.util.Map.Entry<?, ?> e : outer.entrySet()) {
            if (e.getKey() == null || !(e.getValue() instanceof java.util.Map<?, ?> inner)) continue;
            java.util.Map<String, String> row = new java.util.LinkedHashMap<>();
            for (java.util.Map.Entry<?, ?> ie : inner.entrySet()) {
                if (ie.getKey() != null && ie.getValue() != null) {
                    row.put(ie.getKey().toString(), ie.getValue().toString());
                }
            }
            out.put(e.getKey().toString(), row);
        }
        return out;
    }

    private static List<java.util.Map<String, Object>> safeMapList(Object raw) {
        if (!(raw instanceof List<?> items)) return null;
        List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (Object item : items) {
            if (item instanceof java.util.Map<?, ?> m) {
                java.util.Map<String, Object> copy = new java.util.LinkedHashMap<>();
                m.forEach((k, v) -> {
                    if (k != null) copy.put(k.toString(), v);
                });
                out.add(copy);
            }
        }
        return out;
    }

    private static String normalizeDayTitleCase(String rawDay) {
        if (rawDay == null) return null;
        String clean = rawDay.trim();
        if (clean.isEmpty()) return clean;
        return clean.substring(0, 1).toUpperCase(java.util.Locale.ROOT)
                + clean.substring(1).toLowerCase(java.util.Locale.ROOT);
    }
}
