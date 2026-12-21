package com.smarttimetable.admin.service;


import com.smarttimetable.faculty.service.FacultyTimetableSyncService;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.admin.entity.Course;
import com.smarttimetable.admin.entity.CustomSubject;
import com.smarttimetable.admin.entity.CustomVenue;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.entity.Laboratory;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.entity.SectionSemesterTimetable;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.entity.SubjectType;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.admin.repository.AcademicYearRepository;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.admin.repository.CustomSubjectRepository;
import com.smarttimetable.admin.repository.CustomVenueRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.repository.TimeSlotRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.common.util.AcademicYearUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;

@Service
public class ExcelImportService {

    @Autowired
    private TimetableRepository timetableRepository;
    @Autowired
    private TimeSlotRepository timeSlotRepository;
    @Autowired
    private SubjectRepository subjectRepository;
    @Autowired
    private TeacherRepository teacherRepository;
    @Autowired
    private SectionRepository sectionRepository;
    @Autowired
    private DepartmentRepository departmentRepository;
    @Autowired
    private CourseRepository courseRepository;
    @Autowired
    private ClassroomRepository classroomRepository;
    @Autowired
    private LaboratoryRepository laboratoryRepository;
    @Autowired
    private FacultyTimetableSyncService facultyTimetableSyncService;
    @Autowired(required = false)
    private com.smarttimetable.faculty.service.TeacherService teacherService;
    @Autowired(required = false)
    private CustomSubjectRepository customSubjectRepository;
    @Autowired(required = false)
    private CustomVenueRepository customVenueRepository;
    @Autowired(required = false)
    private StudentRepository studentRepository;
    @Autowired(required = false)
    private SectionSemesterTimetableRepository sectionSemesterTimetableRepository;
    @Autowired(required = false)
    private AcademicYearRepository academicYearRepository;
    @Autowired(required = false)
    private PeriodNotificationRepository periodNotificationRepository;

    private String resolveTargetAcademicYear(String explicitAcademicYear, Section section) {
        String norm = AcademicYearUtils.normalizeAcademicYear(explicitAcademicYear);
        if (!norm.isEmpty()) return norm;
        if (section != null) {
            String secAy = AcademicYearUtils.normalizeAcademicYear(section.getActiveAcademicYear());
            if (!secAy.isEmpty()) return secAy;
        }
        if (academicYearRepository != null) {
            String activeAy = academicYearRepository.findAll().stream()
                    .filter(com.smarttimetable.admin.entity.AcademicYear::isActive)
                    .map(com.smarttimetable.admin.entity.AcademicYear::getYearName)
                    .map(AcademicYearUtils::normalizeAcademicYear)
                    .filter(s -> !s.isEmpty())
                    .findFirst()
                    .orElse("");
            if (!activeAy.isEmpty()) return activeAy;
        }
        return AcademicYearUtils.DEFAULT_ACADEMIC_YEAR;
    }

    private void upsertSectionSemesterSnapshot(
            Section section,
            int semester,
            String academicYear,
            Integer yearLevel,
            Integer batchStartYear,
            String layoutJson) {
        if (section == null || section.getId() == null || sectionSemesterTimetableRepository == null) return;
        String normAy = resolveTargetAcademicYear(academicYear, section);
        SectionSemesterTimetable record = sectionSemesterTimetableRepository
                .findFirstBySectionIdAndSemesterAndAcademicYearOrderByLastUploadedAtDesc(section.getId(), semester, normAy)
                .orElseGet(() -> {
                    SectionSemesterTimetable created = new SectionSemesterTimetable();
                    created.setSection(section);
                    created.setSemester(semester);
                    created.setAcademicYear(normAy);
                    return created;
                });
        if (yearLevel != null) record.setYearLevel(yearLevel);
        else if (record.getYearLevel() == null) record.setYearLevel((semester + 1) / 2);
        if (batchStartYear != null) record.setBatchStartYear(batchStartYear);
        else if (section.getBatchStartYear() != null) record.setBatchStartYear(section.getBatchStartYear());
        if (layoutJson != null && !layoutJson.isBlank()) {
            record.setTimetableLayoutJson(layoutJson);
        }
        record.setLastUploadedAt(LocalDateTime.now());
        sectionSemesterTimetableRepository.save(record);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importTimetableExcel(MultipartFile file, String sectionName) throws Exception {
        return importTimetableExcel(file, sectionName, null);
    }

    private static final Set<String> FOREIGN_TIMETABLE_HEADERS = Set.of(
            "employeeid", "facultyid", "empid", "facultyname", "subjecthandling",
            "registernumber", "regno", "rollno", "registerno", "regnum", "studentname",
            "parent1mobile", "parentphone1", "parentmobile1", "residenttype", "hostelblock",
            "venuename", "venuetype", "capacity", "seats",
            "subjectcode", "coursecode", "subjecttitle", "subjectname", "shortname", "facultyincharge",
            "personalemail", "collegeemail", "officialemail"
    );

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importTimetableExcel(MultipartFile file, String sectionName, Integer explicitSemester) throws Exception {
        return importTimetableExcel(file, sectionName, explicitSemester, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importTimetableExcel(MultipartFile file, String sectionName, Integer explicitSemester, String explicitAcademicYear) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Excel/CSV file is empty");
        }
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        if (!(originalFilename.endsWith(".xlsx") || originalFilename.endsWith(".xls") || originalFilename.endsWith(".csv"))) {
            throw new IllegalArgumentException("Invalid file uploaded for Timetable. Please upload a valid .xlsx, .xls, or .csv file.");
        }
        String cleanSection = sectionName != null ? sectionName.trim() : "";
        if (cleanSection.isEmpty()) {
            throw new IllegalArgumentException("Target section name is required");
        }

        Section section = sectionRepository.findBySectionName(cleanSection).orElse(null);
        if (section == null) {
            section = resolveOrCreateSectionByName(cleanSection, explicitSemester);
        }

        int semester = (explicitSemester != null && explicitSemester >= 1 && explicitSemester <= 8)
                ? explicitSemester
                : (section.getSemester() != null ? section.getSemester() : 3);
        String resolvedAcademicYear = resolveTargetAcademicYear(explicitAcademicYear, section);
        section.setSemester(semester);
        section.setActiveAcademicYear(resolvedAcademicYear);
        section = sectionRepository.save(section);
        upsertSectionSemesterSnapshot(section, semester, resolvedAcademicYear, section.getYear(), section.getBatchStartYear(), null);

        List<List<String>> rows = readTabularRows(file);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file has no readable rows");
        }

        // Reject spreadsheets belonging to Faculty, Students, Subjects, or Venues
        for (int r = 0; r < Math.min(rows.size(), 3); r++) {
            for (String cell : rows.get(r)) {
                String norm = cell == null ? "" : cell.replaceAll("[\\uFEFF*_:\\s-]+", "").toLowerCase(Locale.ROOT);
                if (FOREIGN_TIMETABLE_HEADERS.contains(norm)) {
                    throw new IllegalArgumentException(
                            "Invalid file uploaded for Timetable. Expected Day and Period columns (e.g., Day, Period 1..7), not a different sheet type.");
                }
            }
        }

        // Detect header row & map columns to periods P1..P7 (skipping Tea/Lunch Break/Activity columns)
        int headerIdx = 0;
        Map<Integer, Integer> colToPeriod = new LinkedHashMap<>();
        int dayCol = 0;
        for (int r = 0; r < Math.min(rows.size(), 5); r++) {
            List<String> candidate = rows.get(r);
            Map<Integer, Integer> parsed = parsePeriodColumnMap(candidate);
            if (!parsed.isEmpty()) {
                headerIdx = r + 1;
                colToPeriod = parsed;
                dayCol = findDayColumn(candidate);
                break;
            }
        }
        if (colToPeriod.isEmpty()) {
            boolean row0HasDayHeader = !rows.get(0).isEmpty() && rows.get(0).get(0).toLowerCase(Locale.ROOT).contains("day");
            boolean row0IsWeekday = !rows.get(0).isEmpty() && normalizeDayName(rows.get(0).get(0)) != null;
            if (!row0HasDayHeader && !row0IsWeekday) {
                throw new IllegalArgumentException(
                        "Invalid file uploaded for Timetable. Ensure columns include Day and Period 1..7 (or P1..P7).");
            }
            if (row0HasDayHeader) {
                headerIdx = 1;
            }
            for (int p = 1; p <= 7; p++) {
                colToPeriod.put(p, p);
            }
        }

        Map<String, Map<String, String>> gridData = new LinkedHashMap<>();
        Set<String> seenDaysInFile = new HashSet<>();
        int skippedDuplicates = 0;
        int nonEmptyCells = 0;
        for (int r = headerIdx; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (row == null || dayCol >= row.size()) continue;
            String day = normalizeDayName(row.get(dayCol));
            if (day == null) continue;

            if (!seenDaysInFile.add(day)) {
                for (Integer colIdx : colToPeriod.keySet()) {
                    String dupVal = colIdx < row.size() && row.get(colIdx) != null ? row.get(colIdx).trim() : "";
                    String dupUpper = dupVal.toUpperCase(Locale.ROOT);
                    if (!dupVal.isEmpty() && !dupUpper.equals("FREE") && !dupUpper.equals("BREAK")
                            && !dupUpper.equals("TEA BREAK") && !dupUpper.equals("LUNCH BREAK") && !dupVal.equals("-")) {
                        skippedDuplicates++;
                    }
                }
                continue;
            }

            Map<String, String> dayGrid = gridData.computeIfAbsent(day, k -> new LinkedHashMap<>());
            for (Map.Entry<Integer, Integer> mapping : colToPeriod.entrySet()) {
                int colIdx = mapping.getKey();
                int period = mapping.getValue();
                String cellVal = colIdx < row.size() && row.get(colIdx) != null ? row.get(colIdx).trim() : "";
                String upper = cellVal.toUpperCase(Locale.ROOT);
                if (cellVal.isEmpty() || upper.equals("FREE") || upper.equals("BREAK")
                        || upper.equals("TEA BREAK") || upper.equals("LUNCH BREAK") || cellVal.equals("-")) {
                    dayGrid.putIfAbsent("P" + period, "");
                    continue;
                }
                String formattedVal = normalizePeriodCellValue(cellVal);
                dayGrid.put("P" + period, formattedVal);
                if (!formattedVal.isEmpty()) {
                    nonEmptyCells++;
                }
            }
        }

        if (gridData.isEmpty() || (nonEmptyCells == 0 && skippedDuplicates == 0)) {
            throw new Exception("No valid timetable day/period entries found. Ensure columns include Day and P1..P7 (or Period 1..7).");
        }

        // Skip slots that already exist in DB for this section+semester+academicYear and upload only remaining new slots
        List<TimetableEntry> existingForSec = timetableRepository.findBySectionId(section.getId()).stream()
                .filter(e -> (e.getSemester() == null || Objects.equals(e.getSemester(), semester))
                        && (e.getAcademicYear() == null || e.getAcademicYear().isBlank()
                            || AcademicYearUtils.academicYearMatches(e.getAcademicYear(), resolvedAcademicYear)))
                .toList();
        Map<String, TimetableEntry> existingByDaySlot = new LinkedHashMap<>();
        for (TimetableEntry e : existingForSec) {
            String d = normalizeDayName(e.getDay());
            Integer sn = e.getTimeSlot() != null ? e.getTimeSlot().getSlotNumber() : null;
            if (d != null && sn != null) {
                existingByDaySlot.putIfAbsent(d + "|" + sn, e);
            }
        }

        int skippedExisting = 0;
        Map<String, Map<String, String>> newOnlyGrid = new LinkedHashMap<>();
        Map<String, Map<String, String>> effectiveGrid = new LinkedHashMap<>();

        for (Map.Entry<String, Map<String, String>> dayEntry : gridData.entrySet()) {
            String day = dayEntry.getKey();
            Map<String, String> periods = dayEntry.getValue();
            Map<String, String> effRow = effectiveGrid.computeIfAbsent(day, k -> new LinkedHashMap<>());
            Map<String, String> newRow = newOnlyGrid.computeIfAbsent(day, k -> new LinkedHashMap<>());
            for (Map.Entry<String, String> cellEntry : periods.entrySet()) {
                String pKey = cellEntry.getKey();
                String val = cellEntry.getValue();
                Integer sn = FacultyTimetableSyncService.resolveSlotNumberForGridKey(pKey);
                if (val == null || val.isEmpty() || sn == null) {
                    effRow.putIfAbsent(pKey, "");
                    continue;
                }
                TimetableEntry existingEntry = existingByDaySlot.get(day + "|" + sn);
                if (existingEntry != null) {
                    skippedExisting++;
                    effRow.put(pKey, formatTimetableEntryCell(existingEntry));
                } else {
                    newRow.put(pKey, val);
                    effRow.put(pKey, val);
                }
            }
        }
        for (Map.Entry<String, TimetableEntry> eEntry : existingByDaySlot.entrySet()) {
            TimetableEntry ex = eEntry.getValue();
            String d = normalizeDayName(ex.getDay());
            Integer sn = ex.getTimeSlot() != null ? ex.getTimeSlot().getSlotNumber() : null;
            if (d != null && sn != null) {
                String pKey = sn == 8 ? "ACT" : ("P" + sn);
                effectiveGrid.computeIfAbsent(d, k -> new LinkedHashMap<>())
                        .putIfAbsent(pKey, formatTimetableEntryCell(ex));
            }
        }

        int savedCount = insertSectionTimetableFromGrid(section, semester, resolvedAcademicYear, newOnlyGrid);

        Map<String, Object> response = new LinkedHashMap<>();
        int totalRemoved = skippedDuplicates + skippedExisting;
        String msg = "Imported " + savedCount + " new period(s) for " + section.getSectionName() + " (Sem " + semester + ", AY " + resolvedAcademicYear + ") into the database"
                + (totalRemoved > 0 ? " (removed/skipped " + skippedDuplicates + " duplicate and " + skippedExisting + " already-existing)." : ".");
        response.put("message", msg);
        response.put("entriesSaved", savedCount);
        response.put("skippedDuplicates", skippedDuplicates);
        response.put("skippedExisting", skippedExisting);
        response.put("sectionName", section.getSectionName());
        response.put("sectionId", section.getId());
        response.put("semester", semester);
        response.put("academicYear", resolvedAcademicYear);
        response.put("grid", effectiveGrid);
        return response;
    }

    private Section resolveOrCreateSectionByName(String sectionName, Integer explicitSemester) {
        String[] tokens = sectionName.trim().split("\\s+");
        String yearStr = "II";
        String deptStr = "CSE";
        String secStr = "A";
        if (tokens.length >= 3) {
            yearStr = tokens[0];
            deptStr = tokens[1];
            secStr = tokens[2];
        } else if (tokens.length == 2) {
            deptStr = tokens[0];
            secStr = tokens[1];
        }
        final String cleanDept = deptStr;
        final String cleanYear = yearStr;
        final String cleanSec = secStr.toUpperCase(Locale.ROOT);
        int yearInt = parseYearToInt(cleanYear);
        int semester = (explicitSemester != null && explicitSemester >= 1 && explicitSemester <= 8)
                ? explicitSemester
                : Math.max(1, Math.min(8, yearInt * 2 - 1));

        Department dept = departmentRepository.findByCode(cleanDept)
                .or(() -> departmentRepository.findByName(cleanDept))
                .orElseGet(() -> {
                    Department d = new Department();
                    d.setCode(cleanDept.toUpperCase(Locale.ROOT));
                    d.setName(cleanDept);
                    return departmentRepository.save(d);
                });

        Course course = com.smarttimetable.common.util.IndianDegreeUtils
                .resolveOrCreateCourse(courseRepository, dept, null);

        Section created = new Section();
        created.setSectionName(sectionName.trim());
        created.setCourse(course);
        created.setSemester(semester);
        created.setYear(yearInt);
        created.setSectionIdentifier(cleanSec);
        created.setStudentCount(60);
        return sectionRepository.save(created);
    }

    private static List<List<String>> readTabularRows(MultipartFile file) throws Exception {
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        if (filename.endsWith(".csv")) {
            try (InputStream is = file.getInputStream()) {
                return parseCsvRows(is);
            }
        }
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            if (workbook.getNumberOfSheets() == 0) {
                return Collections.emptyList();
            }
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter(Locale.ENGLISH);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            List<List<String>> rows = new ArrayList<>();
            int lastRow = sheet.getLastRowNum();
            for (int r = 0; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                int lastCol = Math.max(0, row.getLastCellNum());
                List<String> cols = new ArrayList<>(lastCol);
                boolean hasAny = false;
                for (int c = 0; c < lastCol; c++) {
                    Cell cell = row.getCell(c);
                    String val = cell == null ? "" : formatter.formatCellValue(cell, evaluator).trim();
                    if (r == 0 && c == 0 && val.startsWith("\uFEFF")) {
                        val = val.substring(1).trim();
                    }
                    if (!val.isEmpty()) hasAny = true;
                    cols.add(val);
                }
                if (hasAny) rows.add(cols);
            }
            return rows;
        }
    }

    private static List<List<String>> parseCsvRows(java.io.InputStream in) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder record = new StringBuilder();
            String line;
            boolean inQuotes = false;
            while ((line = reader.readLine()) != null) {
                if (record.length() > 0) record.append('\n');
                record.append(line);
                for (int i = 0; i < line.length(); i++) {
                    if (line.charAt(i) == '"') inQuotes = !inQuotes;
                }
                if (!inQuotes) {
                    List<String> parsed = splitCsvRecord(record.toString());
                    if (!parsed.isEmpty()) {
                        if (rows.isEmpty() && !parsed.get(0).isEmpty() && parsed.get(0).startsWith("\uFEFF")) {
                            parsed.set(0, parsed.get(0).substring(1).trim());
                        }
                        boolean hasAny = parsed.stream().anyMatch(s -> s != null && !s.trim().isEmpty());
                        if (hasAny) rows.add(parsed);
                    }
                    record.setLength(0);
                }
            }
            if (record.length() > 0) {
                List<String> parsed = splitCsvRecord(record.toString());
                if (!parsed.isEmpty() && rows.isEmpty() && !parsed.get(0).isEmpty() && parsed.get(0).startsWith("\uFEFF")) {
                    parsed.set(0, parsed.get(0).substring(1).trim());
                }
                if (parsed.stream().anyMatch(s -> s != null && !s.trim().isEmpty())) {
                    rows.add(parsed);
                }
            }
        }
        return rows;
    }

    private static List<String> splitCsvRecord(String line) {
        List<String> cols = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == ',' && !inQuotes) {
                cols.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        cols.add(cur.toString().trim());
        return cols;
    }

    private static int findDayColumn(List<String> headerRow) {
        for (int c = 0; c < headerRow.size(); c++) {
            String h = headerRow.get(c).toLowerCase(Locale.ROOT).trim();
            if (h.equals("day") || h.contains("day")) return c;
        }
        return 0;
    }

    private static Map<Integer, Integer> parsePeriodColumnMap(List<String> headerRow) {
        Map<Integer, Integer> map = new LinkedHashMap<>();
        for (int c = 0; c < headerRow.size(); c++) {
            String raw = headerRow.get(c) == null ? "" : headerRow.get(c).trim();
            String norm = raw.toLowerCase(Locale.ROOT).replaceAll("[\\s_]+", " ");
            if (norm.isEmpty() || norm.contains("day") || norm.contains("tea") || norm.contains("lunch")
                    || norm.contains("break") || norm.contains("activity") || norm.equals("act")) {
                continue;
            }
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^(?:period|hour|slot|p)\\s*[-.:#]?\\s*([1-7])\\b.*|^([1-7])$")
                    .matcher(norm);
            if (m.find()) {
                String g = m.group(1) != null ? m.group(1) : m.group(2);
                int period = Integer.parseInt(g);
                if (!map.containsValue(period)) {
                    map.put(c, period);
                }
            }
        }
        return map;
    }

    private static String normalizeDayName(String rawDay) {
        if (rawDay == null) return null;
        String k = rawDay.trim().toLowerCase(Locale.ROOT);
        if (k.startsWith("mon")) return "Monday";
        if (k.startsWith("tue")) return "Tuesday";
        if (k.startsWith("wed")) return "Wednesday";
        if (k.startsWith("thu")) return "Thursday";
        if (k.startsWith("fri")) return "Friday";
        if (k.startsWith("sat")) return "Saturday";
        return null;
    }

    private static String normalizePeriodCellValue(String cellVal) {
        String clean = cellVal.trim();
        java.util.regex.Matcher paren = java.util.regex.Pattern
                .compile("^(.+?)\\s*\\(([^)]+)\\)\\s*$")
                .matcher(clean);
        if (paren.matches()) {
            String sub = paren.group(1).trim();
            String meta = paren.group(2).trim();
            String[] metaParts = meta.split("\\s*(?:,|\\s-\\s)\\s*");
            String fac = metaParts.length > 0 ? metaParts[0].trim() : "";
            String venue = metaParts.length > 1 ? metaParts[1].trim() : "";
            if (!fac.isEmpty() && !venue.isEmpty()) return sub + ", " + fac + ", " + venue;
            if (!fac.isEmpty()) return sub + ", " + fac;
            return sub;
        }
        return clean.replace(" | ", ", ").replace(" / ", ", ");
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(String sectionName, Map<String, Map<String, String>> gridData) throws Exception {
        return saveManualTimetable(sectionName, null, gridData);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(String sectionName, Integer explicitSemester, Map<String, Map<String, String>> gridData) throws Exception {
        return saveManualTimetable(sectionName, explicitSemester, gridData, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(String sectionName, Integer explicitSemester, Map<String, Map<String, String>> gridData, String layoutJson) throws Exception {
        return saveManualTimetable(sectionName, explicitSemester, gridData, layoutJson, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(String sectionName, Integer explicitSemester, Map<String, Map<String, String>> gridData, String layoutJson, List<Map<String, Object>> courseCatalog) throws Exception {
        return saveManualTimetable(sectionName, explicitSemester, null, null, null, gridData, layoutJson, courseCatalog);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(
            String sectionName,
            Integer explicitSemester,
            String explicitAcademicYear,
            Integer explicitYearLevel,
            Integer explicitBatchStartYear,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog) throws Exception {
        return saveManualTimetable(sectionName, explicitSemester, explicitAcademicYear, explicitYearLevel,
                explicitBatchStartYear, gridData, layoutJson, courseCatalog, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(
            String sectionName,
            Integer explicitSemester,
            String explicitAcademicYear,
            Integer explicitYearLevel,
            Integer explicitBatchStartYear,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog,
            boolean allowConflictOverride) throws Exception {
        return saveManualTimetable(
                sectionName, explicitSemester, explicitAcademicYear, explicitYearLevel,
                explicitBatchStartYear, gridData, layoutJson, courseCatalog, allowConflictOverride, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveManualTimetable(
            String sectionName,
            Integer explicitSemester,
            String explicitAcademicYear,
            Integer explicitYearLevel,
            Integer explicitBatchStartYear,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog,
            boolean allowConflictOverride,
            List<Map<String, Object>> conflictResolutions) throws Exception {
        String cleanSection = (sectionName != null && !sectionName.trim().isEmpty()) ? sectionName.trim() : "II CSE C";
        Section section = sectionRepository.findBySectionName(cleanSection).orElse(null);

        if (section == null) {
            String[] tokens = cleanSection.split("\\s+");
            String yr = tokens.length >= 1 ? tokens[0] : "II";
            String dp = tokens.length >= 2 ? tokens[1] : "CSE";
            String sc = tokens.length >= 3 ? tokens[2] : "A";
            return assignUploadedClassTimetable(dp, yr, sc, cleanSection, null, explicitSemester, explicitAcademicYear,
                    explicitBatchStartYear, gridData, layoutJson, courseCatalog, allowConflictOverride, conflictResolutions);
        }

        int semester = (explicitSemester != null && explicitSemester >= 1 && explicitSemester <= 8)
                ? explicitSemester
                : (section.getSemester() != null ? section.getSemester() : 3);
        String resolvedAcademicYear = resolveTargetAcademicYear(explicitAcademicYear, section);
        Integer yearLevel = explicitYearLevel != null ? explicitYearLevel
                : (section.getYear() != null ? section.getYear() : (semester + 1) / 2);

        section.setSemester(semester);
        section.setActiveAcademicYear(resolvedAcademicYear);
        if (explicitYearLevel != null) section.setYear(explicitYearLevel);
        if (explicitBatchStartYear != null) section.setBatchStartYear(explicitBatchStartYear);
        if (layoutJson != null && !layoutJson.isBlank()) {
            section.setTimetableLayoutJson(layoutJson);
        }
        section = sectionRepository.save(section);

        List<Map<String, Object>> unresolvedConflicts = filterUnresolvedFacultyConflicts(
                facultyTimetableSyncService.findGridFacultyConflicts(
                        section.getSectionName(), semester, resolvedAcademicYear, gridData),
                conflictResolutions);
        boolean effectiveOverride = allowConflictOverride || hasAnyResolution(conflictResolutions);
        if (!allowConflictOverride && !unresolvedConflicts.isEmpty()) {
            throw new FacultyTimetableSyncService.FacultyConflictException(unresolvedConflicts);
        }
        List<String> reassignedSections = applyFacultyReassignments(section, semester, resolvedAcademicYear, conflictResolutions);
        upsertSectionSemesterSnapshot(section, semester, resolvedAcademicYear, yearLevel, explicitBatchStartYear, layoutJson);
        Map<String, Object> syncSummary = syncTimetableResourcesToDb(section, semester, gridData, courseCatalog);
        int savedCount = replaceSectionTimetableFromGrid(section, semester, resolvedAcademicYear, gridData, effectiveOverride);

        Map<String, Object> response = new LinkedHashMap<>();
        String syncNotice = String.valueOf(syncSummary.getOrDefault("facultySyncNotice", "")).trim();
        String reassignedSuffix = reassignedSections.isEmpty()
                ? ""
                : (" Reassigned faculty from " + String.join(", ", reassignedSections) + " and updated & notified affected classes and faculty.");
        String baseMsg = "Timetable saved successfully to Database (" + savedCount + " periods for " + section.getSectionName() + ", Sem " + semester + ", AY " + resolvedAcademicYear + ")." + reassignedSuffix;
        response.put("message", syncNotice.isEmpty() ? baseMsg : (baseMsg + " " + syncNotice));
        response.put("sectionName", section.getSectionName());
        response.put("sectionId", section.getId());
        response.put("semester", semester);
        response.put("academicYear", resolvedAcademicYear);
        response.put("entriesSaved", savedCount);
        response.put("reassignedFromSections", reassignedSections);
        response.put("timetableLayoutJson", section.getTimetableLayoutJson());
        response.put("newlyCreatedFaculty", syncSummary.getOrDefault("newlyCreatedFaculty", List.of()));
        response.put("alreadyInDbFaculty", syncSummary.getOrDefault("alreadyInDbFaculty", List.of()));
        response.put("facultySyncNotice", syncNotice);
        return response;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Map<String, Map<String, String>> gridData) throws Exception {
        return assignUploadedClassTimetable(deptCodeOrName, yearRomanOrNum, secCode, sectionName, classAdvisorUsernameOrName, null, gridData, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Integer explicitSemester,
            Map<String, Map<String, String>> gridData) throws Exception {
        return assignUploadedClassTimetable(deptCodeOrName, yearRomanOrNum, secCode, sectionName, classAdvisorUsernameOrName, explicitSemester, gridData, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Integer explicitSemester,
            Map<String, Map<String, String>> gridData,
            String layoutJson) throws Exception {
        return assignUploadedClassTimetable(deptCodeOrName, yearRomanOrNum, secCode, sectionName, classAdvisorUsernameOrName, explicitSemester, gridData, layoutJson, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Integer explicitSemester,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog) throws Exception {
        return assignUploadedClassTimetable(
                deptCodeOrName, yearRomanOrNum, secCode, sectionName, classAdvisorUsernameOrName,
                explicitSemester, null, null, gridData, layoutJson, courseCatalog);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Integer explicitSemester,
            String explicitAcademicYear,
            Integer explicitBatchStartYear,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog) throws Exception {
        return assignUploadedClassTimetable(
                deptCodeOrName, yearRomanOrNum, secCode, sectionName, classAdvisorUsernameOrName,
                explicitSemester, explicitAcademicYear, explicitBatchStartYear, gridData, layoutJson, courseCatalog, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Integer explicitSemester,
            String explicitAcademicYear,
            Integer explicitBatchStartYear,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog,
            boolean allowConflictOverride) throws Exception {
        return assignUploadedClassTimetable(
                deptCodeOrName, yearRomanOrNum, secCode, sectionName, classAdvisorUsernameOrName,
                explicitSemester, explicitAcademicYear, explicitBatchStartYear, gridData, layoutJson,
                courseCatalog, allowConflictOverride, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignUploadedClassTimetable(
            String deptCodeOrName,
            String yearRomanOrNum,
            String secCode,
            String sectionName,
            String classAdvisorUsernameOrName,
            Integer explicitSemester,
            String explicitAcademicYear,
            Integer explicitBatchStartYear,
            Map<String, Map<String, String>> gridData,
            String layoutJson,
            List<Map<String, Object>> courseCatalog,
            boolean allowConflictOverride,
            List<Map<String, Object>> conflictResolutions) throws Exception {

        String cleanDept = (deptCodeOrName != null && !deptCodeOrName.trim().isEmpty()) ? deptCodeOrName.trim() : "CSE";
        String cleanYear = (yearRomanOrNum != null && !yearRomanOrNum.trim().isEmpty()) ? yearRomanOrNum.trim() : "II";
        String cleanSec = (secCode != null && !secCode.trim().isEmpty()) ? secCode.trim().toUpperCase(Locale.ROOT) : "A";
        String targetSectionName = (sectionName != null && !sectionName.trim().isEmpty())
                ? sectionName.trim()
                : (cleanYear + " " + cleanDept + " " + cleanSec);

        int yearInt = parseYearToInt(cleanYear);
        int defaultSem = Math.max(1, Math.min(8, yearInt * 2 - 1));
        int semester = (explicitSemester != null && explicitSemester >= 1 && explicitSemester <= 8) ? explicitSemester : defaultSem;

        // 1. Resolve or create Department
        Department dept = departmentRepository.findByCode(cleanDept)
                .or(() -> departmentRepository.findByName(cleanDept))
                .orElseGet(() -> {
                    Department d = new Department();
                    d.setCode(cleanDept.toUpperCase(Locale.ROOT));
                    d.setName(cleanDept);
                    return departmentRepository.save(d);
                });

        // 2. Resolve or create Course using Indian B.E. / B.Tech. convention
        Course course = com.smarttimetable.common.util.IndianDegreeUtils
                .resolveOrCreateCourse(courseRepository, dept, null);

        // 3. Resolve or create Section
        Section section = sectionRepository.findBySectionName(targetSectionName).orElseGet(() -> {
            Section s = new Section();
            s.setSectionName(targetSectionName);
            s.setCourse(course);
            s.setSemester(semester);
            s.setYear(yearInt);
            s.setSectionIdentifier(cleanSec);
            s.setStudentCount(60);
            if (explicitBatchStartYear != null) s.setBatchStartYear(explicitBatchStartYear);
            return sectionRepository.save(s);
        });

        String resolvedAcademicYear = resolveTargetAcademicYear(explicitAcademicYear, section);
        section.setSemester(semester);
        section.setActiveAcademicYear(resolvedAcademicYear);
        section.setYear(yearInt);
        if (explicitBatchStartYear != null) {
            section.setBatchStartYear(explicitBatchStartYear);
        }
        if (layoutJson != null && !layoutJson.isBlank()) {
            section.setTimetableLayoutJson(layoutJson);
        }
        section = sectionRepository.save(section);
        upsertSectionSemesterSnapshot(section, semester, resolvedAcademicYear, yearInt, explicitBatchStartYear, layoutJson);

        // 4. Update Class Advisor if specified
        String assignedAdvisorName = "";
        List<Teacher> allTeachers = teacherRepository.findAll();
        if (classAdvisorUsernameOrName != null && !classAdvisorUsernameOrName.trim().isEmpty()) {
            String advKey = classAdvisorUsernameOrName.trim().toLowerCase(Locale.ROOT);
            Teacher matchedAdvisor = allTeachers.stream()
                    .filter(t -> (t.getUser() != null && t.getUser().getUsername() != null && t.getUser().getUsername().equalsIgnoreCase(advKey))
                            || (t.getEmployeeId() != null && t.getEmployeeId().equalsIgnoreCase(advKey))
                            || (t.getDisplayName() != null && t.getDisplayName().equalsIgnoreCase(advKey))
                            || t.getName().equalsIgnoreCase(advKey))
                    .findFirst().orElse(null);

            if (matchedAdvisor != null) {
                if (matchedAdvisor.getTutorFor() != null && !matchedAdvisor.getTutorFor().trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            matchedAdvisor.getName() + " is already assigned as a Tutor for " + matchedAdvisor.getTutorFor() + " and cannot be assigned as Class Advisor.");
                }
                if (matchedAdvisor.getClassAdvisorFor() != null && !matchedAdvisor.getClassAdvisorFor().trim().isEmpty()
                        && !targetSectionName.equalsIgnoreCase(matchedAdvisor.getClassAdvisorFor().trim())) {
                    throw new IllegalArgumentException(
                            matchedAdvisor.getName() + " is already Class Advisor for " + matchedAdvisor.getClassAdvisorFor() + " and cannot be assigned to another class.");
                }
                for (Teacher t : allTeachers) {
                    if (targetSectionName.equalsIgnoreCase(t.getClassAdvisorFor()) && !t.getId().equals(matchedAdvisor.getId())) {
                        t.setClassAdvisorFor("");
                        teacherRepository.save(t);
                    }
                }
                matchedAdvisor.setClassAdvisorFor(targetSectionName);
                teacherRepository.save(matchedAdvisor);
                assignedAdvisorName = matchedAdvisor.getDisplayName() != null ? matchedAdvisor.getDisplayName() : matchedAdvisor.getName();
            }
        }

        // 5. Auto-persist new subjects, venues, and faculty for suggestions & resource lists, then replace section timetable
        List<Map<String, Object>> unresolvedConflicts = filterUnresolvedFacultyConflicts(
                facultyTimetableSyncService.findGridFacultyConflicts(
                        targetSectionName, semester, resolvedAcademicYear, gridData),
                conflictResolutions);
        boolean effectiveOverride = allowConflictOverride || hasAnyResolution(conflictResolutions);
        if (!allowConflictOverride && !unresolvedConflicts.isEmpty()) {
            throw new FacultyTimetableSyncService.FacultyConflictException(unresolvedConflicts);
        }
        List<String> reassignedSections = applyFacultyReassignments(section, semester, resolvedAcademicYear, conflictResolutions);
        Map<String, Object> syncSummary = syncTimetableResourcesToDb(section, semester, gridData, courseCatalog);
        int savedCount = replaceSectionTimetableFromGrid(section, semester, resolvedAcademicYear, gridData, effectiveOverride);

        Map<String, Object> response = new LinkedHashMap<>();
        String syncNotice = String.valueOf(syncSummary.getOrDefault("facultySyncNotice", "")).trim();
        String reassignedSuffix = reassignedSections.isEmpty()
                ? ""
                : (" Reassigned faculty from " + String.join(", ", reassignedSections) + " and updated & notified affected classes and faculty.");
        String baseMsg = "Assigned timetable (" + savedCount + " periods, Sem " + semester + ", AY " + resolvedAcademicYear + ") to " + targetSectionName + "." + reassignedSuffix;
        response.put("message", syncNotice.isEmpty() ? baseMsg : (baseMsg + " " + syncNotice));
        response.put("sectionName", targetSectionName);
        response.put("sectionId", section.getId());
        response.put("semester", semester);
        response.put("academicYear", resolvedAcademicYear);
        response.put("entriesSaved", savedCount);
        response.put("reassignedFromSections", reassignedSections);
        response.put("classAdvisor", assignedAdvisorName);
        response.put("newlyCreatedFaculty", syncSummary.getOrDefault("newlyCreatedFaculty", List.of()));
        response.put("alreadyInDbFaculty", syncSummary.getOrDefault("alreadyInDbFaculty", List.of()));
        response.put("facultySyncNotice", syncNotice);
        return response;
    }

    private static boolean hasAnyResolution(List<Map<String, Object>> resolutions) {
        return resolutions != null && resolutions.stream()
                .anyMatch(r -> r != null && ("reassign".equalsIgnoreCase(String.valueOf(r.getOrDefault("mode", "")).trim())
                        || "shared".equalsIgnoreCase(String.valueOf(r.getOrDefault("mode", "")).trim())));
    }

    private List<Map<String, Object>> filterUnresolvedFacultyConflicts(
            List<Map<String, Object>> detected,
            List<Map<String, Object>> resolutions) {
        if (detected == null || detected.isEmpty() || resolutions == null || resolutions.isEmpty()) {
            return detected != null ? detected : Collections.emptyList();
        }
        List<Teacher> allT = teacherRepository.findAll();
        List<Map<String, Object>> remaining = new ArrayList<>();
        for (Map<String, Object> conflict : detected) {
            if (conflict == null) continue;
            String cDay = normalizeDayName(conflict.get("day") != null ? conflict.get("day").toString() : "");
            Integer cSlot = parseOptionalSlotNum(conflict.get("slotNumber"));
            String cTeacher = firstNonBlank(
                    conflict.get("teacherDisplayName") != null ? conflict.get("teacherDisplayName").toString() : "",
                    conflict.get("faculty") != null ? conflict.get("faculty").toString() : "",
                    conflict.get("teacherUsername") != null ? conflict.get("teacherUsername").toString() : "",
                    conflict.get("teacherName") != null ? conflict.get("teacherName").toString() : ""
            );
            boolean covered = resolutions.stream().anyMatch(r -> {
                if (r == null) return false;
                String mode = r.get("mode") != null ? r.get("mode").toString().trim() : "";
                if (!"reassign".equalsIgnoreCase(mode) && !"shared".equalsIgnoreCase(mode)) return false;
                String rDay = normalizeDayName(r.get("day") != null ? r.get("day").toString() : "");
                Integer rSlot = parseOptionalSlotNum(r.get("slotNumber"));
                if (cDay == null || !cDay.equalsIgnoreCase(rDay) || !Objects.equals(cSlot, rSlot)) return false;
                String rTeacher = firstNonBlank(
                        r.get("teacherName") != null ? r.get("teacherName").toString() : "",
                        r.get("teacherDisplayName") != null ? r.get("teacherDisplayName").toString() : "",
                        r.get("staff") != null ? r.get("staff").toString() : ""
                );
                if (rTeacher.isEmpty()) return true;
                Teacher ct = matchTeacher(cTeacher, allT);
                Teacher rt = matchTeacher(rTeacher, allT);
                return (ct != null && rt != null && Objects.equals(ct.getId(), rt.getId()))
                        || rTeacher.equalsIgnoreCase(cTeacher);
            });
            if (!covered) {
                remaining.add(conflict);
            }
        }
        return remaining;
    }

    private static Integer parseOptionalSlotNum(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.valueOf(raw.toString().trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String normalizeSectionLookup(String secName) {
        return secName == null ? "" : secName.replace('_', ' ').replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Reassigns (removes) confirmed conflicting faculty slots from source class(es),
     * while snapshotting before/after so both source class students and moved faculty get notified.
     */
    private List<String> applyFacultyReassignments(
            Section targetSection,
            int targetSemester,
            String targetAcademicYear,
            List<Map<String, Object>> conflictResolutions) {
        if (conflictResolutions == null || conflictResolutions.isEmpty()) {
            return Collections.emptyList();
        }
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<Section> allSections = sectionRepository.findAll();
        String targetSecNorm = targetSection != null ? normalizeSectionLookup(targetSection.getSectionName()) : "";
        String normTargetAy = AcademicYearUtils.normalizeAcademicYear(targetAcademicYear);

        Map<Long, List<Map<String, Object>>> reassignmentsBySectionId = new LinkedHashMap<>();
        Map<Long, Section> sectionById = new LinkedHashMap<>();

        for (Map<String, Object> item : conflictResolutions) {
            if (item == null) continue;
            String mode = String.valueOf(item.getOrDefault("mode", "")).trim();
            if (!"reassign".equalsIgnoreCase(mode)) continue;

            String fromSecRaw = firstNonBlank(
                    item.get("fromSection") != null ? item.get("fromSection").toString() : "",
                    item.get("existingSection") != null ? item.get("existingSection").toString() : ""
            );
            String day = normalizeDayName(item.get("day") != null ? item.get("day").toString() : "");
            Integer slotNum = parseOptionalSlotNum(item.get("slotNumber"));
            String teacherRaw = firstNonBlank(
                    item.get("teacherName") != null ? item.get("teacherName").toString() : "",
                    item.get("teacherDisplayName") != null ? item.get("teacherDisplayName").toString() : "",
                    item.get("staff") != null ? item.get("staff").toString() : ""
            );
            if (fromSecRaw.isEmpty() || day == null || slotNum == null || teacherRaw.isEmpty()) continue;

            String fromSecNorm = normalizeSectionLookup(fromSecRaw);
            if (fromSecNorm.equals(targetSecNorm)) continue;

            Section fromSec = allSections.stream()
                    .filter(s -> normalizeSectionLookup(s.getSectionName()).equals(fromSecNorm))
                    .findFirst().orElse(null);
            if (fromSec == null || fromSec.getId() == null) continue;

            sectionById.put(fromSec.getId(), fromSec);
            Map<String, Object> normItem = new LinkedHashMap<>(item);
            normItem.put("_day", day);
            normItem.put("_slotNumber", slotNum);
            normItem.put("_teacherName", teacherRaw);
            reassignmentsBySectionId.computeIfAbsent(fromSec.getId(), k -> new ArrayList<>()).add(normItem);
        }

        List<String> updatedSections = new ArrayList<>();
        for (Map.Entry<Long, List<Map<String, Object>>> group : reassignmentsBySectionId.entrySet()) {
            Section fromSec = sectionById.get(group.getKey());
            List<TimetableEntry> activeSecEntries = facultyTimetableSyncService.filterActiveSemesterEntries(
                    timetableRepository.findBySectionId(fromSec.getId()));
            List<TimetableEntry> scopedSecEntries = activeSecEntries.stream()
                    .filter(e -> {
                        Integer eSem = e.getSemester() != null ? e.getSemester() : fromSec.getSemester();
                        if (eSem != null && (targetSemester % 2) != (eSem % 2)) return false;
                        String eAy = AcademicYearUtils.normalizeAcademicYear(
                                e.getAcademicYear() != null && !e.getAcademicYear().isBlank()
                                        ? e.getAcademicYear() : fromSec.getActiveAcademicYear());
                        return normTargetAy.isEmpty() || eAy.isEmpty() || AcademicYearUtils.academicYearMatches(normTargetAy, eAy);
                    })
                    .collect(java.util.stream.Collectors.toList());
            if (scopedSecEntries.isEmpty()) {
                scopedSecEntries = activeSecEntries;
            }
            if (scopedSecEntries.isEmpty()) continue;

            int fromSem = scopedSecEntries.get(0).getSemester() != null
                    ? scopedSecEntries.get(0).getSemester()
                    : (fromSec.getSemester() != null ? fromSec.getSemester() : targetSemester);
            Map<String, SlotDiffSnapshot> beforeMap = snapshotSectionSlots(scopedSecEntries, allTeachers);
            boolean modifiedAny = false;

            for (Map<String, Object> req : group.getValue()) {
                String day = (String) req.get("_day");
                Integer slotNum = (Integer) req.get("_slotNumber");
                String teacherRaw = (String) req.get("_teacherName");
                List<Teacher> movedList = facultyTimetableSyncService.matchTeachers(teacherRaw, allTeachers);
                if (movedList.isEmpty()) {
                    Teacher single = matchTeacher(teacherRaw, allTeachers);
                    if (single != null) movedList = List.of(single);
                }
                if (movedList.isEmpty()) continue;
                Set<Long> movedIds = movedList.stream()
                        .map(Teacher::getId).filter(Objects::nonNull)
                        .collect(java.util.stream.Collectors.toSet());

                for (TimetableEntry entry : scopedSecEntries) {
                    String eDay = normalizeDayName(entry.getDay());
                    Integer eSlot = entry.getTimeSlot() != null ? entry.getTimeSlot().getSlotNumber() : null;
                    if (!day.equalsIgnoreCase(eDay) || !Objects.equals(slotNum, eSlot)) continue;

                    List<Teacher> slotTeachers = facultyTimetableSyncService.resolveTeachersForEntry(entry, allTeachers);
                    boolean isPresent = slotTeachers.stream().anyMatch(t -> t.getId() != null && movedIds.contains(t.getId()));
                    if (!isPresent) continue;

                    List<Teacher> remaining = slotTeachers.stream()
                            .filter(t -> t.getId() == null || !movedIds.contains(t.getId()))
                            .collect(java.util.stream.Collectors.toList());
                    if (!remaining.isEmpty()) {
                        entry.setTeacher(remaining.get(0));
                        String joinedRemaining = remaining.stream()
                                .map(t -> firstNonBlank(t.getDisplayName(), t.getName()))
                                .filter(s -> !s.isEmpty())
                                .collect(java.util.stream.Collectors.joining(" / "));
                        entry.setAssignedFaculty(joinedRemaining.isEmpty() ? "-" : joinedRemaining);
                    } else {
                        entry.setAssignedFaculty("-");
                    }
                    timetableRepository.save(entry);
                    modifiedAny = true;
                }
            }

            if (modifiedAny) {
                Map<String, SlotDiffSnapshot> afterMap = snapshotSectionSlots(scopedSecEntries, allTeachers);
                emitClassTimetableUpdateNotifications(fromSec, fromSem, beforeMap, afterMap);
                updatedSections.add(fromSec.getSectionName());
            }
        }
        return updatedSections;
    }

    private static String formatTimetableEntryCell(TimetableEntry e) {
        if (e == null || e.getSubject() == null) return "";
        String sub = e.getSubject().getSubjectName() != null && !e.getSubject().getSubjectName().isBlank()
                ? e.getSubject().getSubjectName().trim()
                : (e.getSubject().getSubjectCode() != null ? e.getSubject().getSubjectCode().trim() : "");
        String fac = e.getAssignedFaculty() != null && !e.getAssignedFaculty().isBlank()
                ? e.getAssignedFaculty().trim()
                : (e.getTeacher() != null ? ((e.getTeacher().getDisplayName() != null && !e.getTeacher().getDisplayName().isBlank())
                        ? e.getTeacher().getDisplayName().trim() : e.getTeacher().getName().trim()) : "");
        String ven = e.getAssignedVenue() != null && !e.getAssignedVenue().isBlank()
                ? e.getAssignedVenue().trim()
                : (e.getClassroom() != null ? e.getClassroom().getRoomNumber()
                        : (e.getLaboratory() != null ? e.getLaboratory().getLabName() : ""));
        List<String> parts = new ArrayList<>();
        if (!sub.isEmpty()) parts.add(sub);
        if (!fac.isEmpty()) parts.add(fac);
        if (ven != null && !ven.isEmpty()) parts.add(ven);
        return String.join(", ", parts);
    }

    private int insertSectionTimetableFromGrid(Section section, int semester, String academicYear, Map<String, Map<String, String>> gridData) {
        boolean hasNew = gridData != null && gridData.values().stream()
                .filter(Objects::nonNull)
                .flatMap(m -> m.values().stream())
                .anyMatch(v -> v != null && !v.trim().isEmpty() && !v.trim().equalsIgnoreCase("FREE") && !v.trim().equals("-"));
        if (!hasNew) {
            return 0;
        }
        String normAy = resolveTargetAcademicYear(academicYear, section);
        List<Map<String, Object>> conflicts = facultyTimetableSyncService.findGridFacultyConflicts(
                section != null ? section.getSectionName() : "", semester, normAy, gridData);
        if (!conflicts.isEmpty()) {
            throw new FacultyTimetableSyncService.FacultyConflictException(conflicts);
        }
        syncTimetableResourcesToDb(section, semester, gridData, null);
        List<Teacher> allTeachers = teacherRepository.findAll();
        Map<String, SlotDiffSnapshot> beforeMap = snapshotSectionSlots(findSectionEntriesForSemesterAndAy(section, semester, normAy), allTeachers);
        int savedCount = persistGridEntries(section, semester, normAy, gridData);
        if (savedCount > 0) {
            List<Teacher> updatedTeachers = teacherRepository.findAll();
            Map<String, SlotDiffSnapshot> afterMap = snapshotSectionSlots(findSectionEntriesForSemesterAndAy(section, semester, normAy), updatedTeachers);
            emitClassTimetableUpdateNotifications(section, semester, beforeMap, afterMap);
        }
        return savedCount;
    }

    private int replaceSectionTimetableFromGrid(Section section, int semester, String academicYear, Map<String, Map<String, String>> gridData, boolean allowConflictOverride) {
        String normAy = resolveTargetAcademicYear(academicYear, section);
        if (!allowConflictOverride) {
            List<Map<String, Object>> conflicts = facultyTimetableSyncService.findGridFacultyConflicts(
                    section != null ? section.getSectionName() : "", semester, normAy, gridData);
            if (!conflicts.isEmpty()) {
                throw new FacultyTimetableSyncService.FacultyConflictException(conflicts);
            }
        }

        List<TimetableEntry> existing = findSectionEntriesForSemesterAndAy(section, semester, normAy);
        List<Teacher> allTeachersBefore = teacherRepository.findAll();
        Map<String, SlotDiffSnapshot> beforeMap = snapshotSectionSlots(existing, allTeachersBefore);

        if (!existing.isEmpty()) {
            timetableRepository.deleteAll(existing);
        }
        int savedCount = persistGridEntries(section, semester, normAy, gridData);

        List<Teacher> allTeachersAfter = teacherRepository.findAll();
        Map<String, SlotDiffSnapshot> afterMap = snapshotSectionSlots(findSectionEntriesForSemesterAndAy(section, semester, normAy), allTeachersAfter);
        emitClassTimetableUpdateNotifications(section, semester, beforeMap, afterMap);
        return savedCount;
    }

    private List<TimetableEntry> findSectionEntriesForSemesterAndAy(Section section, int semester, String normAy) {
        if (section == null || section.getId() == null) return Collections.emptyList();
        return timetableRepository.findBySectionId(section.getId()).stream()
                .filter(e -> {
                    boolean semMatches = Objects.equals(e.getSemester(), semester)
                            || (e.getSemester() == null && Objects.equals(section.getSemester(), semester));
                    if (!semMatches) return false;
                    String eAy = AcademicYearUtils.normalizeAcademicYear(e.getAcademicYear());
                    return eAy.isEmpty() || AcademicYearUtils.academicYearMatches(eAy, normAy);
                })
                .collect(java.util.stream.Collectors.toList());
    }

    private record SlotDiffSnapshot(
            String day,
            int slotNumber,
            String subject,
            String venue,
            Map<Long, Teacher> teachersById
    ) {
        String label() {
            String d = day != null && day.length() >= 3 ? day.substring(0, 3) : String.valueOf(day);
            String p = slotNumber == 8 ? "Activity" : ("P" + slotNumber);
            return d + " " + p;
        }

        String detailsSummary() {
            String sub = subject != null ? subject.trim() : "";
            String ven = venue != null ? venue.trim() : "";
            if (!sub.isEmpty() && !ven.isEmpty()) return sub + " @ " + ven;
            return !sub.isEmpty() ? sub : ven;
        }
    }

    private Map<String, SlotDiffSnapshot> snapshotSectionSlots(List<TimetableEntry> entries, List<Teacher> allTeachers) {
        Map<String, SlotDiffSnapshot> map = new LinkedHashMap<>();
        if (entries == null) return map;
        for (TimetableEntry e : entries) {
            String day = normalizeDayName(e.getDay());
            Integer slotNum = e.getTimeSlot() != null ? e.getTimeSlot().getSlotNumber() : null;
            if (day == null || slotNum == null || slotNum < 1) continue;

            String sub = e.getSubject() != null
                    ? firstNonBlank(e.getSubject().getSubjectName(), e.getSubject().getSubjectCode(), "")
                    : "";
            if (sub.isEmpty() || "FREE".equalsIgnoreCase(sub) || "-".equals(sub)) continue;

            String ven = firstNonBlank(
                    e.getAssignedVenue(),
                    e.getClassroom() != null ? e.getClassroom().getRoomNumber() : null,
                    e.getLaboratory() != null ? e.getLaboratory().getLabName() : null,
                    ""
            );
            if ("-".equals(ven) || "FREE".equalsIgnoreCase(ven) || "TBA".equalsIgnoreCase(ven)) ven = "";

            Map<Long, Teacher> tMap = new LinkedHashMap<>();
            List<Teacher> resolved = facultyTimetableSyncService.resolveTeachersForEntry(e, allTeachers);
            for (Teacher t : resolved) {
                if (t != null && t.getId() != null) {
                    tMap.putIfAbsent(t.getId(), t);
                }
            }
            map.put(day + "|" + slotNum, new SlotDiffSnapshot(day, slotNum, sub, ven, tMap));
        }
        return map;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) return "";
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static boolean normTextEq(String a, String b) {
        String na = a == null ? "" : a.trim().replaceAll("\\s+", " ");
        String nb = b == null ? "" : b.trim().replaceAll("\\s+", " ");
        return na.equalsIgnoreCase(nb);
    }

    private void emitClassTimetableUpdateNotifications(
            Section section,
            int semester,
            Map<String, SlotDiffSnapshot> beforeMap,
            Map<String, SlotDiffSnapshot> afterMap) {
        if (periodNotificationRepository == null || section == null || section.getSectionName() == null) {
            return;
        }
        if ((beforeMap == null || beforeMap.isEmpty()) && (afterMap == null || afterMap.isEmpty())) {
            return;
        }
        String secName = section.getSectionName().trim();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String todayDayName = today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        List<PeriodNotification> todayExisting = periodNotificationRepository.findByDate(today);

        // 1. Class-specific student notification (expires automatically after today)
        String classMsg = "Your timetable for " + secName + " (Sem " + semester + ") is updated today (" + today + ").";
        PeriodNotification classNotif = todayExisting.stream()
                .filter(n -> "class_tt_update".equalsIgnoreCase(n.getSource())
                        && n.getSectionName() != null
                        && n.getSectionName().trim().equalsIgnoreCase(secName))
                .findFirst()
                .orElseGet(PeriodNotification::new);
        classNotif.setDate(today);
        classNotif.setDay(todayDayName);
        classNotif.setPeriodIndex(0);
        classNotif.setSectionName(secName);
        classNotif.setOriginalFaculty("");
        classNotif.setStaff("");
        classNotif.setSource("class_tt_update");
        classNotif.setReason(classMsg);
        periodNotificationRepository.save(classNotif);

        // 2. Notify ONLY faculty whose periods in this class were added, removed, or modified
        List<String> orderedDays = List.of("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday");
        Map<Long, Teacher> teachersById = new LinkedHashMap<>();
        Map<Long, List<String>> changesByTeacherId = new LinkedHashMap<>();

        for (String day : orderedDays) {
            for (int slot = 1; slot <= 8; slot++) {
                String key = day + "|" + slot;
                SlotDiffSnapshot oldSlot = beforeMap != null ? beforeMap.get(key) : null;
                SlotDiffSnapshot newSlot = afterMap != null ? afterMap.get(key) : null;
                if (oldSlot == null && newSlot == null) continue;

                Set<Long> slotTeacherIds = new LinkedHashSet<>();
                if (oldSlot != null) {
                    teachersById.putAll(oldSlot.teachersById());
                    slotTeacherIds.addAll(oldSlot.teachersById().keySet());
                }
                if (newSlot != null) {
                    teachersById.putAll(newSlot.teachersById());
                    slotTeacherIds.addAll(newSlot.teachersById().keySet());
                }

                for (Long tid : slotTeacherIds) {
                    boolean inBefore = oldSlot != null && oldSlot.teachersById().containsKey(tid);
                    boolean inAfter = newSlot != null && newSlot.teachersById().containsKey(tid);
                    if (!inBefore && inAfter && newSlot != null) {
                        changesByTeacherId.computeIfAbsent(tid, k -> new ArrayList<>())
                                .add("Assigned " + newSlot.label() + " (" + newSlot.detailsSummary() + ")");
                    } else if (inBefore && !inAfter && oldSlot != null) {
                        changesByTeacherId.computeIfAbsent(tid, k -> new ArrayList<>())
                                .add("Removed " + oldSlot.label() + " (" + oldSlot.subject() + ")");
                    } else if (inBefore && inAfter && oldSlot != null && newSlot != null) {
                        if (!normTextEq(oldSlot.subject(), newSlot.subject())
                                || !normTextEq(oldSlot.venue(), newSlot.venue())) {
                            changesByTeacherId.computeIfAbsent(tid, k -> new ArrayList<>())
                                    .add("Updated " + newSlot.label() + " (" + newSlot.detailsSummary() + ")");
                        }
                    }
                }
            }
        }

        for (Map.Entry<Long, List<String>> entry : changesByTeacherId.entrySet()) {
            List<String> changes = entry.getValue();
            if (changes == null || changes.isEmpty()) continue;
            Teacher t = teachersById.get(entry.getKey());
            if (t == null) continue;

            String uname = FacultyTimetableSyncService.resolveCanonicalUsername(t);
            if (uname == null || uname.isBlank()) {
                uname = (t.getEmployeeId() != null && !t.getEmployeeId().isBlank()) ? t.getEmployeeId().trim() : t.getName().trim();
            }
            String dispName = (t.getDisplayName() != null && !t.getDisplayName().isBlank()) ? t.getDisplayName().trim() : t.getName().trim();
            List<String> preview = changes.size() > 4 ? changes.subList(0, 4) : changes;
            String summary = String.join(", ", preview) + (changes.size() > 4 ? (", +" + (changes.size() - 4) + " more") : "");
            String facMsg = "Your timetable is updated today (" + today + ") — periods changed for " + secName + " (Sem " + semester + "): " + summary;
            if (facMsg.length() > 980) {
                facMsg = facMsg.substring(0, 977) + "...";
            }

            final String targetUname = uname;
            final String targetDisp = dispName;
            PeriodNotification facNotif = todayExisting.stream()
                    .filter(n -> "admin_faculty_tt_change".equalsIgnoreCase(n.getSource())
                            && n.getSectionName() != null
                            && n.getSectionName().trim().equalsIgnoreCase(secName)
                            && ((n.getOriginalFaculty() != null && n.getOriginalFaculty().trim().equalsIgnoreCase(targetUname))
                                || (n.getStaff() != null && n.getStaff().trim().equalsIgnoreCase(targetDisp))))
                    .findFirst()
                    .orElseGet(PeriodNotification::new);
            facNotif.setDate(today);
            facNotif.setDay(todayDayName);
            facNotif.setPeriodIndex(0);
            facNotif.setSectionName(secName);
            facNotif.setOriginalFaculty(targetUname);
            facNotif.setStaff(targetDisp);
            facNotif.setSource("admin_faculty_tt_change");
            facNotif.setReason(facMsg);
            periodNotificationRepository.save(facNotif);
        }
    }

    private int persistGridEntries(Section section, int semester, String academicYear, Map<String, Map<String, String>> gridData) {
        String normAy = resolveTargetAcademicYear(academicYear, section);

        List<TimeSlot> slots = ensureTimeSlots();
        List<Subject> allSubjects = subjectRepository.findAll();
        List<Teacher> allTeachers = teacherRepository.findAll();
        List<Classroom> allRooms = classroomRepository.findAll();
        List<Laboratory> allLabs = laboratoryRepository.findAll();

        Department dept = (section.getCourse() != null && section.getCourse().getDepartment() != null)
                ? section.getCourse().getDepartment()
                : departmentRepository.findAll().stream().findFirst().orElse(null);

        int savedCount = 0;
        if (gridData != null && !slots.isEmpty()) {
            for (Map.Entry<String, Map<String, String>> dayEntry : gridData.entrySet()) {
                String day = normalizeDayName(dayEntry.getKey());
                Map<String, String> periods = dayEntry.getValue();
                if (day == null || periods == null) continue;

                Set<Integer> savedSlotsForDay = new HashSet<>();
                for (Map.Entry<String, String> cellEntry : periods.entrySet()) {
                    Integer periodIdx = FacultyTimetableSyncService.resolveSlotNumberForGridKey(cellEntry.getKey());
                    if (periodIdx == null || !savedSlotsForDay.add(periodIdx)) {
                        continue;
                    }
                    String cellVal = cellEntry.getValue();
                    if (cellVal == null || cellVal.trim().isEmpty() || cellVal.trim().equalsIgnoreCase("FREE") || cellVal.trim().equals("-")) {
                        continue;
                    }

                    String[] parts = cellVal.split(",");
                    String subText = parts.length > 0 ? parts[0].trim() : "";
                    String facText = "";
                    String venueText = "";
                    if (parts.length == 2) {
                        String p1 = parts[1].trim();
                        if (isValidVenueName(p1) && !isValidOcrFacultyToken(p1)) {
                            venueText = canonicalizeVenueName(p1);
                        } else {
                            facText = p1;
                        }
                    } else if (parts.length == 3) {
                        facText = parts[1].trim();
                        venueText = parts[2].trim();
                    } else if (parts.length > 3) {
                        facText = String.join(" / ", Arrays.copyOfRange(parts, 1, parts.length - 1)).trim();
                        venueText = parts[parts.length - 1].trim();
                    }
                    if (subText.isEmpty() || subText.equalsIgnoreCase("FREE")) continue;
                    facText = sanitizeOcrFacultyText(facText);
                    if (isValidVenueName(venueText)) {
                        venueText = canonicalizeVenueName(venueText);
                    } else {
                        venueText = "";
                    }
                    if (subText.equalsIgnoreCase("CoE") && venueText.isEmpty()) {
                        venueText = "Respective COE Lab";
                    }

                    TimeSlot timeSlot = ensureTimeSlotForNumber(slots, periodIdx);

                    Subject subject = findOrCreateSubject(subText, dept, semester, allSubjects);
                    Teacher teacher = matchTeacher(facText, allTeachers);
                    if (teacher == null && !allTeachers.isEmpty()) {
                        teacher = allTeachers.get(0);
                    }
                    if (subject == null || teacher == null) continue;

                    Classroom room = matchClassroom(venueText, allRooms);
                    Laboratory lab = (room == null) ? matchLab(venueText, allLabs) : null;

                    TimetableEntry entry = new TimetableEntry();
                    entry.setDay(day);
                    entry.setSection(section);
                    entry.setTimeSlot(timeSlot);
                    entry.setSubject(subject);
                    entry.setTeacher(teacher);
                    entry.setClassroom(room);
                    entry.setLaboratory(lab);
                    entry.setSemester(semester);
                    entry.setAcademicYear(normAy);
                    entry.setAssignedFaculty(!facText.isEmpty() ? facText : "-");
                    if (!venueText.isEmpty()) entry.setAssignedVenue(venueText);
                    timetableRepository.save(entry);
                    savedCount++;
                }
            }
        }
        facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables();
        return savedCount;
    }

    private TimeSlot ensureTimeSlotForNumber(List<TimeSlot> slots, int periodIdx) {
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

    private List<TimeSlot> ensureTimeSlots() {
        List<TimeSlot> slots = new ArrayList<>(timeSlotRepository.findAll());
        String[][] defaults = {
                {"08:40", "09:40"},
                {"09:40", "10:40"},
                {"11:00", "12:00"},
                {"12:00", "13:00"},
                {"13:40", "14:30"},
                {"14:30", "15:20"},
                {"15:20", "16:10"}
        };
        for (int i = 0; i < defaults.length; i++) {
            final int num = i + 1;
            boolean exists = slots.stream().anyMatch(s -> s.getSlotNumber() != null && s.getSlotNumber() == num);
            if (!exists) {
                slots.add(timeSlotRepository.save(new TimeSlot(num, defaults[i][0], defaults[i][1])));
            }
        }
        return slots;
    }

    private static int parseYearToInt(String y) {
        String u = y.toUpperCase(Locale.ROOT);
        if (u.equals("I") || u.startsWith("1")) return 1;
        if (u.equals("II") || u.startsWith("2")) return 2;
        if (u.equals("III") || u.startsWith("3")) return 3;
        if (u.equals("IV") || u.startsWith("4")) return 4;
        return 2;
    }

    private Subject findOrCreateSubject(String subText, Department dept, int semester, List<Subject> allSubjects) {
        String clean = subText.trim();
        for (Subject s : allSubjects) {
            if ((s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(clean))
                    || (s.getSubjectName() != null && s.getSubjectName().equalsIgnoreCase(clean))) {
                return s;
            }
        }
        String code = clean.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (code.isEmpty()) code = "SUB" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        if (code.length() > 16) code = code.substring(0, 16);
        final String baseCode = code;
        boolean codeTaken = allSubjects.stream().anyMatch(s -> s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(baseCode));
        Department effectiveDept = dept;
        if (effectiveDept == null) {
            effectiveDept = departmentRepository.findAll().stream().findFirst().orElseGet(() -> {
                Department d = new Department();
                d.setCode("GEN");
                d.setName("General");
                return departmentRepository.save(d);
            });
        }
        if (codeTaken) {
            if (clean.length() <= 16) {
                for (Subject s : allSubjects) {
                    if (s.getSubjectCode() != null && s.getSubjectCode().equalsIgnoreCase(baseCode)
                            && (s.getSubjectName() == null || s.getSubjectName().equalsIgnoreCase(clean))) {
                        return s;
                    }
                }
            }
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
        Subject created = new Subject();
        created.setSubjectCode(code);
        created.setSubjectName(clean);
        created.setDepartment(effectiveDept);
        created.setSemester(semester);
        created.setType(clean.toUpperCase(Locale.ROOT).contains("LAB") ? SubjectType.LAB : SubjectType.THEORY);
        created = subjectRepository.save(created);
        allSubjects.add(created);
        return created;
    }

    private Teacher matchTeacher(String facText, List<Teacher> allTeachers) {
        return facultyTimetableSyncService.matchBestTeacher(facText, allTeachers);
    }

    private static Classroom matchClassroom(String venueText, List<Classroom> allRooms) {
        if (venueText == null || venueText.trim().isEmpty()) return null;
        String q = venueText.trim().toLowerCase(Locale.ROOT);
        return allRooms.stream()
                .filter(r -> r.getRoomNumber() != null && r.getRoomNumber().toLowerCase(Locale.ROOT).equals(q))
                .findFirst().orElse(null);
    }

    private static Laboratory matchLab(String venueText, List<Laboratory> allLabs) {
        if (venueText == null || venueText.trim().isEmpty()) return null;
        String q = venueText.trim().toLowerCase(Locale.ROOT);
        Laboratory exact = allLabs.stream()
                .filter(l -> l.getLabName() != null && l.getLabName().trim().toLowerCase(Locale.ROOT).equals(q))
                .findFirst().orElse(null);
        if (exact != null || q.length() < 4) return exact;
        return allLabs.stream()
                .filter(l -> l.getLabName() != null && l.getLabName().toLowerCase(Locale.ROOT).contains(q))
                .findFirst().orElse(null);
    }

    public static String canonicalizeVenueName(String raw) {
        if (raw == null) return "";
        String clean = raw.replaceAll("[_\\[\\](){}|]+", " ").replaceAll("\\s+", " ").trim();
        clean = clean.replaceAll("[.,;:\\s]+$", "").trim();
        if (clean.isEmpty()) return "";

        String low = clean.toLowerCase(Locale.ROOT);
        if ("sos".equals(low) || "s0s".equals(low) || "505".equals(low) || "sfos".equals(low)
                || "sros".equals(low) || "fos".equals(low)) {
            return "SF 05";
        }
        String key = clean.replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9&]", "").toUpperCase(Locale.ROOT);
        if ("CLOUD&DEVOPSLAB".equals(key)) return "Cloud & DevOps Lab";
        if ("FULLSTACKLAB".equals(key) || key.matches("FULL(?:SUCKS|ST[AO]C[HK]|SL[AO]C[HK])LAB")) return "Full Stack Lab";
        if ("INTELAILAB".equals(key)) return "Intel AI Lab";
        if ("COELAB".equals(key)) return "COE Lab";
        if ("RESPECTIVECOE".equals(key) || "RESPECTIVECOELAB".equals(key)) return "Respective COE Lab";
        if ("LIBRARY".equals(key)) return "Library";
        if ("1CLOUDHUB".equals(key)) return "1CloudHub";

        // Normalize floor-block rooms followed by stray OCR suffixes (e.g. "SF 05 ot", "SF 05 EE eos", "SF 05 )")
        java.util.regex.Matcher roomMatcher = java.util.regex.Pattern
                .compile("(?i)^((?:SF|FF|TF|GF)\\s*-?\\s*0?\\d+[A-Za-z]?)(?:\\s+(.*))?$")
                .matcher(clean);
        if (roomMatcher.matches()) {
            String base = roomMatcher.group(1).toUpperCase(Locale.ROOT)
                    .replaceAll("^([A-Z]{2})\\s*-?\\s*(\\d)", "$1 $2");
            String tail = roomMatcher.group(2) != null ? roomMatcher.group(2).trim() : "";
            if (tail.isEmpty() || !tail.matches("(?i).*\\b(?:lab|block|hall|room|wing|floor)\\b.*")) {
                return base;
            }
            return base + " " + tail;
        }
        return clean;
    }

    public static boolean isValidVenueName(String raw) {
        String clean = canonicalizeVenueName(raw);
        if (clean.isEmpty()) return false;
        String alnum = clean.replaceAll("[^A-Za-z0-9]", "");
        if (alnum.length() < 2) return false;
        String low = clean.toLowerCase(Locale.ROOT);
        if ("tba".equals(low) || "free".equals(low) || "nil".equals(low)
                || "none".equals(low) || "not assigned".equals(low) || "undefined".equals(low)
                || "peal".equals(low) || "gg".equals(low) || "ot".equals(low) || "eos".equals(low)) {
            return false;
        }
        if (clean.matches("(?i).*\\b(?:AP|ASP)\\s*/.*")) return false;
        boolean hasDigit = clean.matches(".*\\d.*");
        boolean hasVenueNoun = clean.matches("(?i).*\\b(?:lab|laboratory|library|hall|hub|block|center|centre|room|classroom|auditorium|seminar|workshop|studio)\\b.*");
        return hasDigit || hasVenueNoun;
    }

    public static boolean isValidOcrFacultyToken(String raw) {
        if (raw == null) return false;
        String clean = raw.trim();
        if (clean.isEmpty() || "-".equals(clean)) return false;
        String letters = clean.replaceAll("[^A-Za-z]", "");
        if (letters.length() < 3) return false;
        String low = clean.toLowerCase(Locale.ROOT);
        if (low.matches("^(?:tba|free|nil|none|unassigned|undefined|peal|gg|sos|ot|eos|cse|it|ece|eee|mech|civil|aids|aiml|csbs|csd|maths|chemistry|physics|trainer|trianer|irianer|professor)$")
                || low.contains("activity hour") || low.contains("team") || low.contains("expert")
                || low.contains("advisor") || low.contains("incharge") || low.contains("respective")
                || low.contains("library") || low.matches(".*\\b(?:lab|hall|hub|block)\\b.*")) {
            return false;
        }
        if (clean.matches("(?i)^(?:sf|ff|tf|gf|lh|cr|it)\\s*-?\\s*\\d+.*")) return false;
        return clean.contains(".") || clean.matches(".*[A-Z][a-z]{2,}.*");
    }

    public static String sanitizeOcrFacultyText(String raw) {
        if (raw == null || raw.isBlank()) return "";
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String seg : raw.split("[/&+\\n]+")) {
            String tok = seg.trim()
                    .replaceAll("([A-Za-z]{4,})(?:AP|ASP)(?:/[A-Za-z&]+)?$", "$1")
                    .replaceAll("(?i)[.,;\\s]+\\b(?:AP|ASP|Prof|Asst|Assoc|Assistant\\s*Professor|Associate\\s*Professor|Professor|Soft\\s*skill(?:\\s*Trainer)?)\\b.*$", "")
                    .replaceAll("(?i)\\bKeemh?ka\\b", "Keerthika")
                    .replaceAll("(?i)\\bKeerthlka\\b", "Keerthika")
                    .replaceAll("(?i)\\bXeerthika\\b", "Keerthika")
                    .replaceAll("(?i)\\bXayalvizhi\\b", "Kayalvizhi")
                    .trim();
            if (!isValidOcrFacultyToken(tok)) continue;
            String key = tok.replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "")
                    .replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
            if (!key.isEmpty() && seen.add(key)) {
                out.add(tok);
            }
        }
        return String.join(" / ", out);
    }

    private static boolean isValidSubjectShortName(String raw) {
        if (raw == null) return false;
        String clean = raw.trim();
        if (clean.isEmpty() || "FREE".equalsIgnoreCase(clean)) return false;
        String alnum = clean.replaceAll("[^A-Za-z0-9]", "");
        if (alnum.length() < 2 || "0S".equalsIgnoreCase(clean)) return false;
        String low = clean.toLowerCase(Locale.ROOT);
        if (low.matches("^(?:sf|ff|tf|gf)\\s*0?\\d+[a-z]?$")
                || low.matches("^(?:full\\s*stack\\s*lab|intel\\s*ai\\s*lab|cloud\\s*(?:&|and)\\s*devops\\s*lab|coe\\s*(?:based\\s*)?lab|1cloudhub|library)$")) {
            return false;
        }
        return !low.matches("^(?:short\\s*name|theory|practical|open|mandatory|additional|courses?|activity\\s*hour|day\\s*order|m[vw]eory|aoomonal|acomon[ae]l|aoditional|addmional|vanoatory|wanoatory|mandat[oa]ry|orev|practic).*")
                && !low.matches(".*\\b(?:courses?|hours?|elective|mandatory|additional)\\b.*");
    }

    private static final java.util.regex.Pattern CANON_COURSE_CODE_PATTERN =
            java.util.regex.Pattern.compile("(?i)(?:^|\\b)(?:[1I|])?([UP]\\d{2}[A-Z]{2,3}\\d{2,3})(?:\\b|$)");

    public static boolean isValidCourseCodeToken(String raw) {
        if (raw == null) return false;
        return CANON_COURSE_CODE_PATTERN.matcher(raw.trim()).matches();
    }

    public static boolean isValidCleanCourseTitle(String raw) {
        if (raw == null) return false;
        String clean = raw.replaceAll("[|¦—–_]+", " ").replaceAll("\\s+", " ").trim();
        if (clean.isEmpty()) return false;
        String letters = clean.replaceAll("[^A-Za-z]", "");
        if (letters.length() < 4) return false;
        String low = clean.toLowerCase(Locale.ROOT);
        if (low.matches("^(?:wr|borer|peal|gg|sos|ot|eos|tba|free|nil|none|na|unknown|undefined)$")) {
            return false;
        }
        return true;
    }

    /**
     * Strips OCR border noise (| / ----), corrupted course-code tokens (e.g. V2aTes2, 235494, 1U23MA209, U2IMCS03, U23MED6),
     * duplicate canonical course codes, repeated stacked sub-rows, and gibberish titles (e.g. "wr ------", "Borer |").
     * Returns [cleanCode, cleanTitle].
     */
    public static String[] sanitizeCourseCodeAndTitle(String shortName, String rawCode, String rawTitle) {
        String sName = shortName != null ? shortName.trim() : "";
        String sUpper = sName.toUpperCase(Locale.ROOT);

        String codeCandidate = rawCode != null ? rawCode.trim() : "";
        String titleWork = rawTitle != null ? rawTitle : "";

        // Remove table-border pipes, dashes, hash markers, repeated punctuation
        codeCandidate = codeCandidate.replaceAll("[|¦—–]+", " ").trim();
        titleWork = titleWork
                .replaceAll("[|¦]+", " ")
                .replaceAll("-{2,}", " ")
                .replaceAll("[—–]+", " ")
                .replace('#', ' ')
                .replaceAll("\\s+", " ")
                .trim();

        // Extract canonical course code (e.g. U23IT402, U23ME06) first from codeCandidate then titleWork
        String bestCode = "";
        java.util.regex.Matcher mCode = CANON_COURSE_CODE_PATTERN.matcher(codeCandidate);
        if (mCode.find()) {
            bestCode = mCode.group(1).toUpperCase(Locale.ROOT);
        }
        if (bestCode.isEmpty()) {
            java.util.regex.Matcher mTitle = CANON_COURSE_CODE_PATTERN.matcher(titleWork);
            if (mTitle.find()) {
                bestCode = mTitle.group(1).toUpperCase(Locale.ROOT);
            }
        }

        // Remove all canonical codes and corrupted alphanumeric/6-digit OCR tokens (e.g. V2aTes2, 1U23MA209, U2IMCS03, U23MED6, 235494)
        String[] rawWords = titleWork.split("\\s+");
        List<String> keptWords = new ArrayList<>();
        for (String w : rawWords) {
            if (w == null || w.isEmpty()) continue;
            String core = w.replaceAll("^[^A-Za-z0-9]+|[^A-Za-z0-9]+$", "");
            if (core.isEmpty()) continue;
            if (CANON_COURSE_CODE_PATTERN.matcher(core).matches()) continue;
            if (core.matches("^\\d{5,7}$")) continue;
            // Mixed letter+digit token of length >= 5 (like V2aTes2, 1U23MA209, U2IMCS03, U23MED6)
            if (core.length() >= 5 && core.matches(".*[A-Za-z].*") && core.matches(".*\\d.*")) continue;
            keptWords.add(w);
        }
        String cleanTitle = String.join(" ", keptWords)
                .replaceAll("^[,.;:\\-]+|[,.;:\\-]+$", "")
                .replaceAll("\\s+", " ")
                .trim();

        // Strip short stray 1-2 char OCR prefix fragments before a capitalized word (e.g. "N So Cloud Computing")
        cleanTitle = cleanTitle.replaceAll("^(?:(?!AI|IT|ML|OS|CN|PS|DM|SE|CC|Of|In|To|On)[A-Za-z]{1,2}\\s+){1,3}(?=[A-Z][a-z]{2,})", "").trim();

        // Deduplicate stacked sub-rows (e.g. "Full Stack Development Full Stack Development (Project) Full Stack Development (Laboratory)")
        cleanTitle = cleanTitle
                .replaceAll("(?i)(\\((?:Laboratory|Project|Practical|Tutorial)\\))(?:\\s*\\1)+", "$1")
                .trim();
        boolean wantsLab = sUpper.contains("LAB") || sUpper.contains("PRACTICAL");
        boolean wantsProject = sUpper.contains("PROJECT");
        if (!wantsLab && !wantsProject) {
            int splitIdx = cleanTitle.indexOf(" (Project)");
            int labIdx = cleanTitle.indexOf(" (Laboratory)");
            if (labIdx > 0 && (splitIdx < 0 || labIdx < splitIdx)) splitIdx = labIdx;
            if (splitIdx > 6) {
                String head = cleanTitle.substring(0, splitIdx).trim();
                String[] hWords = head.split("\\s+");
                if (hWords.length >= 2) {
                    String pair = java.util.regex.Pattern.quote(hWords[0] + " " + hWords[1]);
                    int secondOccurrence = head.toLowerCase(Locale.ROOT).indexOf(
                            (hWords[0] + " " + hWords[1]).toLowerCase(Locale.ROOT),
                            Math.max(1, hWords[0].length() + 1)
                    );
                    if (secondOccurrence > 0) {
                        head = head.substring(0, secondOccurrence).trim();
                    } else if (head.matches("(?i).+\\s+" + pair + ".*")) {
                        head = head.replaceAll("(?i)^(.+?)\\s+" + pair + ".*$", "$1").trim();
                    }
                    cleanTitle = head;
                }
            } else {
                // Handle "Computer Networks Computer Networks (Laboratory)" or repeated phrase without parens
                String[] words = cleanTitle.split("\\s+");
                if (words.length >= 4) {
                    String firstTwo = (words[0] + " " + words[1]).toLowerCase(Locale.ROOT);
                    String joinedLow = cleanTitle.toLowerCase(Locale.ROOT);
                    int dupIdx = joinedLow.indexOf(firstTwo, words[0].length() + words[1].length() + 1);
                    if (dupIdx > 0) {
                        cleanTitle = cleanTitle.substring(0, dupIdx).trim();
                    }
                }
            }
        } else {
            // For LAB / PROJECT rows, collapse duplicate base phrase before "(Laboratory)" / "(Project)"
            String[] words = cleanTitle.split("\\s+");
            if (words.length >= 4) {
                String firstTwo = (words[0] + " " + words[1]).toLowerCase(Locale.ROOT);
                String joinedLow = cleanTitle.toLowerCase(Locale.ROOT);
                int dupIdx = joinedLow.indexOf(firstTwo, words[0].length() + words[1].length() + 1);
                if (dupIdx > 0) {
                    String tail = cleanTitle.substring(dupIdx).trim();
                    if (!tail.isEmpty()) cleanTitle = tail;
                }
            }
        }

        // Canonical fallbacks for standard non-code activity/support hours or reject gibberish
        String titleLow = cleanTitle.toLowerCase(Locale.ROOT);
        if ("LIB".equals(sUpper) && !titleLow.contains("librar")) {
            cleanTitle = "Library Hour";
        } else if ("TWM".equals(sUpper) && !titleLow.contains("tutor") && !titleLow.contains("ward")) {
            cleanTitle = "Tutor Ward Meet";
        } else if ("SS".equals(sUpper) && !titleLow.contains("soft") && !titleLow.contains("skill")) {
            cleanTitle = "Soft Skills";
        } else if ("COE".equals(sUpper) && !titleLow.contains("excell") && !titleLow.contains("centre") && !titleLow.contains("center")) {
            cleanTitle = "Centres of Excellence";
        } else if (!isValidCleanCourseTitle(cleanTitle)) {
            cleanTitle = "";
        }

        return new String[]{bestCode, cleanTitle};
    }

    private Map<String, Object> syncTimetableResourcesToDb(
            Section section,
            int semester,
            Map<String, Map<String, String>> gridData,
            List<Map<String, Object>> courseCatalog) {
        Map<String, Object> syncResult = new LinkedHashMap<>();
        syncResult.put("newlyCreatedFaculty", List.of());
        syncResult.put("alreadyInDbFaculty", List.of());
        syncResult.put("facultySyncNotice", "");
        if (section == null) return syncResult;
        Department dept = (section.getCourse() != null && section.getCourse().getDepartment() != null)
                ? section.getCourse().getDepartment()
                : departmentRepository.findAll().stream().findFirst().orElse(null);
        String deptCode = (dept != null && dept.getCode() != null) ? dept.getCode().trim().toUpperCase(Locale.ROOT) : "CSE";

        List<CustomSubject> existingCustomSubjects = customSubjectRepository != null
                ? new ArrayList<>(customSubjectRepository.findAll()) : new ArrayList<>();
        if (customSubjectRepository != null && !existingCustomSubjects.isEmpty()) {
            List<CustomSubject> junkRows = new ArrayList<>();
            List<CustomSubject> dirtyRows = new ArrayList<>();
            for (CustomSubject cs : existingCustomSubjects) {
                String checkName = cs.getShortName() != null && !cs.getShortName().isBlank() ? cs.getShortName() : cs.getSubjectCode();
                if (!isValidSubjectShortName(checkName)) {
                    junkRows.add(cs);
                } else {
                    String[] cleanedPair = sanitizeCourseCodeAndTitle(cs.getShortName(), cs.getSubjectCode(), cs.getTitle());
                    String newCode = !cleanedPair[0].isEmpty() ? cleanedPair[0] : (cs.getShortName() != null ? cs.getShortName().trim() : "");
                    String newTitle = !cleanedPair[1].isEmpty() ? cleanedPair[1] : (cs.getShortName() != null ? cs.getShortName().trim() : "");
                    if (!Objects.equals(newCode, cs.getSubjectCode()) || !Objects.equals(newTitle, cs.getTitle())) {
                        cs.setSubjectCode(newCode);
                        cs.setTitle(newTitle);
                        dirtyRows.add(cs);
                    }
                }
            }
            if (!dirtyRows.isEmpty()) {
                customSubjectRepository.saveAll(dirtyRows);
            }
            if (!junkRows.isEmpty()) {
                customSubjectRepository.deleteAll(junkRows);
                existingCustomSubjects.removeAll(junkRows);
            }
        }
        List<Subject> existingCoreSubjects = new ArrayList<>(subjectRepository.findAll());
        Set<Long> referencedSubjectIds = new HashSet<>();
        Set<Long> referencedRoomIds = new HashSet<>();
        Set<Long> referencedLabIds = new HashSet<>();
        for (TimetableEntry entry : timetableRepository.findAll()) {
            if (entry.getSubject() != null && entry.getSubject().getId() != null) {
                referencedSubjectIds.add(entry.getSubject().getId());
            }
            if (entry.getClassroom() != null && entry.getClassroom().getId() != null) {
                referencedRoomIds.add(entry.getClassroom().getId());
            }
            if (entry.getLaboratory() != null && entry.getLaboratory().getId() != null) {
                referencedLabIds.add(entry.getLaboratory().getId());
            }
        }
        Iterator<Subject> coreIt = existingCoreSubjects.iterator();
        while (coreIt.hasNext()) {
            Subject cs = coreIt.next();
            String checkName = cs.getSubjectName() != null && !cs.getSubjectName().isBlank() ? cs.getSubjectName() : cs.getSubjectCode();
            if (!isValidSubjectShortName(checkName) && cs.getId() != null && !referencedSubjectIds.contains(cs.getId())) {
                subjectRepository.delete(cs);
                coreIt.remove();
            }
        }
        List<CustomVenue> existingCustomVenues = customVenueRepository != null
                ? new ArrayList<>(customVenueRepository.findAll()) : new ArrayList<>();
        if (customVenueRepository != null && !existingCustomVenues.isEmpty()) {
            List<CustomVenue> junkVenues = new ArrayList<>();
            for (CustomVenue cv : existingCustomVenues) {
                String cName = canonicalizeVenueName(cv.getName());
                String normKey = cName.replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
                boolean isBuiltInDup = "clouddevopslab".equals(normKey) || "fullstacklab".equals(normKey)
                        || "intelailab".equals(normKey) || "coelab".equals(normKey)
                        || "library".equals(normKey) || "1cloudhub".equals(normKey)
                        || "sf04".equals(normKey) || "sf05".equals(normKey);
                if (!isValidVenueName(cv.getName()) || isBuiltInDup) {
                    junkVenues.add(cv);
                }
            }
            if (!junkVenues.isEmpty()) {
                customVenueRepository.deleteAll(junkVenues);
                existingCustomVenues.removeAll(junkVenues);
            }
        }
        List<Classroom> existingRooms = new ArrayList<>(classroomRepository.findAll());
        Iterator<Classroom> roomIt = existingRooms.iterator();
        while (roomIt.hasNext()) {
            Classroom rm = roomIt.next();
            String rn = rm.getRoomNumber() != null ? rm.getRoomNumber().trim() : "";
            if ((!isValidVenueName(rn) || "Respective COE".equalsIgnoreCase(rn))
                    && rm.getId() != null && !referencedRoomIds.contains(rm.getId())) {
                classroomRepository.delete(rm);
                roomIt.remove();
            }
        }
        List<Laboratory> existingLabs = new ArrayList<>(laboratoryRepository.findAll());
        Iterator<Laboratory> labIt = existingLabs.iterator();
        while (labIt.hasNext()) {
            Laboratory lb = labIt.next();
            String ln = lb.getLabName() != null ? lb.getLabName().trim() : "";
            if (!isValidVenueName(ln) && lb.getId() != null && !referencedLabIds.contains(lb.getId())) {
                laboratoryRepository.delete(lb);
                labIt.remove();
            }
        }
        List<Teacher> allTeachers = new ArrayList<>(teacherRepository.findAll());

        // Gather all distinct (shortName, subjectCode, title, faculty, venue) entries from courseCatalog first, then grid cells
        java.util.function.BiFunction<String, String, String> mergeFacultyTokens = (existingFac, incomingFac) -> {
            Set<String> seen = new LinkedHashSet<>();
            List<String> out = new ArrayList<>();
            for (String src : new String[]{existingFac, incomingFac}) {
                if (src == null || src.isBlank()) continue;
                for (String tok : src.split("[/&+\\n]+")) {
                    String clean = tok.trim();
                    if (clean.isEmpty() || "-".equals(clean) || "TBA".equalsIgnoreCase(clean) || "FREE".equalsIgnoreCase(clean)) continue;
                    String key = clean.replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "")
                            .replaceAll("[^a-zA-Z0-9]", "").toLowerCase(Locale.ROOT);
                    if (!key.isEmpty() && seen.add(key)) {
                        out.add(clean);
                    }
                }
            }
            return String.join(" / ", out);
        };
        Map<String, Map<String, String>> uniqueCourses = new LinkedHashMap<>();
        if (courseCatalog != null) {
            for (Map<String, Object> item : courseCatalog) {
                if (item == null) continue;
                String shortName = String.valueOf(item.getOrDefault("shortName", "")).trim();
                if (!isValidSubjectShortName(shortName)) continue;
                String key = shortName.toUpperCase(Locale.ROOT);
                String rawTitleVal = String.valueOf(item.getOrDefault("title", item.getOrDefault("courseTitle", ""))).trim();
                String rawItemCode = String.valueOf(item.getOrDefault("subjectCode", "")).trim();
                String[] sanitizedCodeTitle = sanitizeCourseCodeAndTitle(shortName, rawItemCode, rawTitleVal);
                String itemCode = sanitizedCodeTitle[0];
                rawTitleVal = sanitizedCodeTitle[1];
                String itemFac = sanitizeOcrFacultyText(String.valueOf(item.getOrDefault("faculty", "")).trim());
                String rawItemVen = String.valueOf(item.getOrDefault("venue", "")).trim();
                String itemVen = isValidVenueName(rawItemVen) ? canonicalizeVenueName(rawItemVen) : "";
                Map<String, String> existingRow = uniqueCourses.get(key);
                if (existingRow == null) {
                    Map<String, String> row = new LinkedHashMap<>();
                    row.put("shortName", shortName);
                    row.put("subjectCode", itemCode);
                    row.put("title", rawTitleVal);
                    row.put("faculty", itemFac);
                    row.put("venue", itemVen);
                    uniqueCourses.put(key, row);
                } else {
                    if (existingRow.get("subjectCode").isEmpty() && !itemCode.isEmpty()) existingRow.put("subjectCode", itemCode);
                    if (existingRow.get("title").isEmpty() && !rawTitleVal.isEmpty()) existingRow.put("title", rawTitleVal);
                    if (!itemFac.isEmpty()) existingRow.put("faculty", mergeFacultyTokens.apply(existingRow.get("faculty"), itemFac));
                    if (existingRow.get("venue").isEmpty() && !itemVen.isEmpty()) existingRow.put("venue", itemVen);
                }
            }
        }
        if (gridData != null) {
            for (Map<String, String> dayMap : gridData.values()) {
                if (dayMap == null) continue;
                for (String val : dayMap.values()) {
                    if (val == null || val.trim().isEmpty()) continue;
                    String[] parts = val.split(",");
                    String shortName = parts.length > 0 ? parts[0].trim() : "";
                    if (shortName.isEmpty() || "FREE".equalsIgnoreCase(shortName) || "-".equals(shortName)
                            || "TEA BREAK".equalsIgnoreCase(shortName) || "LUNCH BREAK".equalsIgnoreCase(shortName)
                            || !isValidSubjectShortName(shortName)) {
                        continue;
                    }
                    String fac = "";
                    String ven = "";
                    if (parts.length == 2) {
                        String p1 = parts[1].trim();
                        if (isValidVenueName(p1) && !isValidOcrFacultyToken(p1)) {
                            ven = canonicalizeVenueName(p1);
                        } else {
                            fac = p1;
                        }
                    } else if (parts.length == 3) {
                        fac = parts[1].trim();
                        ven = parts[2].trim();
                    } else if (parts.length > 3) {
                        fac = String.join(" / ", Arrays.copyOfRange(parts, 1, parts.length - 1)).trim();
                        ven = parts[parts.length - 1].trim();
                    }
                    fac = sanitizeOcrFacultyText(fac);
                    ven = isValidVenueName(ven) ? canonicalizeVenueName(ven) : "";
                    String k = shortName.toUpperCase(Locale.ROOT);
                    Map<String, String> prev = uniqueCourses.computeIfAbsent(k, ignoredKey -> {
                        Map<String, String> m = new LinkedHashMap<>();
                        m.put("shortName", shortName);
                        m.put("subjectCode", "");
                        m.put("title", "");
                        m.put("faculty", "");
                        m.put("venue", "");
                        return m;
                    });
                    if (!fac.isEmpty() && !"-".equals(fac)) {
                        prev.put("faculty", mergeFacultyTokens.apply(prev.get("faculty"), fac));
                    }
                    if (prev.get("venue").isEmpty() && !ven.isEmpty() && !"-".equals(ven) && !"TBA".equalsIgnoreCase(ven)) {
                        prev.put("venue", ven);
                    }
                }
            }
        }

        Set<String> alreadyInDbFaculty = new LinkedHashSet<>();
        Set<String> newlyCreatedFaculty = new LinkedHashSet<>();
        Set<Long> seenExistingTeacherIds = new HashSet<>();

        for (Map<String, String> c : uniqueCourses.values()) {
            final String shortName = c.get("shortName");
            String rawSubCode = c.get("subjectCode");
            String rawSubTitle = c.get("title");
            String facultyStr = sanitizeOcrFacultyText(c.get("faculty"));
            String venueStr = c.get("venue");
            boolean isLab = shortName.toUpperCase(Locale.ROOT).contains("LAB")
                    || rawSubTitle.toUpperCase(Locale.ROOT).contains("LAB")
                    || shortName.toUpperCase(Locale.ROOT).contains("PROJECT");

            String[] pairCleaned = sanitizeCourseCodeAndTitle(shortName, rawSubCode, rawSubTitle);
            final String subjectCode = pairCleaned[0];
            String title = pairCleaned[1];
            if (title.isEmpty() && (shortName.toUpperCase(Locale.ROOT).endsWith(" LAB") || shortName.toUpperCase(Locale.ROOT).endsWith(" PROJECT"))) {
                String baseShort = shortName.replaceAll("(?i)\\s+(?:LAB|PROJECT)$", "").trim();
                Map<String, String> parentRow = uniqueCourses.get(baseShort.toUpperCase(Locale.ROOT));
                if (parentRow != null && isValidCleanCourseTitle(parentRow.get("title"))) {
                    String suffix = shortName.toUpperCase(Locale.ROOT).endsWith(" PROJECT") ? " (Project)" : " (Laboratory)";
                    title = parentRow.get("title") + suffix;
                }
            }
            // 1. Upsert CustomSubject tagged with deptCode & semester
            if (customSubjectRepository != null) {
                CustomSubject match = existingCustomSubjects.stream()
                        .filter(cs -> {
                            boolean sameName = (cs.getShortName() != null && cs.getShortName().trim().equalsIgnoreCase(shortName))
                                    || (!subjectCode.isEmpty() && cs.getSubjectCode() != null && cs.getSubjectCode().trim().equalsIgnoreCase(subjectCode));
                            if (!sameName) return false;
                            String csDept = cs.getDepartmentCode() != null ? cs.getDepartmentCode().trim().toUpperCase(Locale.ROOT) : "";
                            boolean deptOk = csDept.isEmpty() || deptCode.equals(csDept);
                            boolean semOk = cs.getSemester() == null || Objects.equals(cs.getSemester(), semester);
                            return deptOk && semOk;
                        })
                        .findFirst().orElse(null);
                if (match == null) {
                    match = new CustomSubject();
                    existingCustomSubjects.add(match);
                }
                match.setShortName(shortName);
                String existingCleanCode = (match.getSubjectCode() != null && isValidCourseCodeToken(match.getSubjectCode()))
                        ? match.getSubjectCode().trim() : "";
                match.setSubjectCode(!subjectCode.isEmpty() ? subjectCode : (!existingCleanCode.isEmpty() ? existingCleanCode : shortName));
                String existingCleanTitle = isValidCleanCourseTitle(match.getTitle()) ? match.getTitle().trim() : "";
                match.setTitle(!title.isEmpty() ? title : (!existingCleanTitle.isEmpty() ? existingCleanTitle : shortName));
                if (!facultyStr.isEmpty()) {
                    match.setFaculty(facultyStr);
                } else if (match.getFaculty() != null && !isValidOcrFacultyToken(match.getFaculty())) {
                    match.setFaculty("-");
                }
                if (isValidVenueName(venueStr)) {
                    match.setVenue(canonicalizeVenueName(venueStr));
                }
                match.setCategory(isLab ? "cat-lab" : "cat-theory");
                match.setDepartmentCode(deptCode);
                match.setSemester(semester);
                customSubjectRepository.save(match);
            }

            // 2. Ensure Core Subject exists for this semester & dept (preserving extracted course code/title if not conflicting)
            Subject coreSub = findOrCreateSubject(shortName, dept, semester, existingCoreSubjects);
            if (coreSub != null && !subjectCode.isEmpty() && !subjectCode.equalsIgnoreCase(shortName)) {
                boolean codeInUse = existingCoreSubjects.stream().anyMatch(other ->
                        !Objects.equals(other.getId(), coreSub.getId())
                                && other.getSubjectCode() != null
                                && other.getSubjectCode().equalsIgnoreCase(subjectCode));
                if (!codeInUse && (coreSub.getSubjectCode() == null || coreSub.getSubjectCode().equalsIgnoreCase(shortName)
                        || coreSub.getSubjectCode().startsWith("SUB"))) {
                    coreSub.setSubjectCode(subjectCode);
                    subjectRepository.save(coreSub);
                }
            }

            // 3. Upsert Venue into CustomVenue + Classroom/Laboratory (canonicalized uniformly)
            final String cleanVenueStr = canonicalizeVenueName(venueStr);
            if (isValidVenueName(cleanVenueStr)) {
                final String venueNormKey = cleanVenueStr.replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
                boolean isBuiltInVenue = "clouddevopslab".equals(venueNormKey) || "fullstacklab".equals(venueNormKey)
                        || "intelailab".equals(venueNormKey) || "coelab".equals(venueNormKey)
                        || "library".equals(venueNormKey) || "1cloudhub".equals(venueNormKey)
                        || "sf04".equals(venueNormKey) || "sf05".equals(venueNormKey);
                boolean isLabVenue = cleanVenueStr.toLowerCase(Locale.ROOT).contains("lab")
                        || cleanVenueStr.equalsIgnoreCase("Library")
                        || cleanVenueStr.toLowerCase(Locale.ROOT).contains("hub");
                if (customVenueRepository != null && !isBuiltInVenue) {
                    CustomVenue cv = existingCustomVenues.stream()
                            .filter(v -> v.getName() != null && v.getName().replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9]", "").equalsIgnoreCase(venueNormKey))
                            .findFirst().orElse(null);
                    if (cv == null) {
                        cv = new CustomVenue();
                        cv.setName(cleanVenueStr);
                        cv.setVenueType(isLabVenue ? "Laboratory" : "Classroom");
                        existingCustomVenues.add(customVenueRepository.save(cv));
                    }
                }
                if (isLabVenue && matchLab(cleanVenueStr, existingLabs) == null && existingLabs.stream().noneMatch(l -> l.getLabName() != null && l.getLabName().equalsIgnoreCase(cleanVenueStr))) {
                    Laboratory lab = new Laboratory();
                    lab.setLabName(cleanVenueStr);
                    lab.setBuilding("Main");
                    lab.setLabType("LAB");
                    lab.setCapacity(60);
                    existingLabs.add(laboratoryRepository.save(lab));
                } else if (!isLabVenue && matchClassroom(cleanVenueStr, existingRooms) == null) {
                    Classroom rm = new Classroom();
                    rm.setRoomNumber(cleanVenueStr);
                    rm.setBuilding("Main");
                    rm.setRoomType("THEORY");
                    rm.setCapacity(70);
                    existingRooms.add(classroomRepository.save(rm));
                }
            }

            // 4. Upsert Teacher & subjectHandling for new faculty names
            if (!facultyStr.isEmpty()) {
                String sanitizedFacLine = facultyStr.replaceAll("(?i),?\\s*\\b(?:AP|ASP|Prof|Asst|Assoc|Assistant\\s*Professor|Associate\\s*Professor|Professor|Soft\\s*skill(?:\\s*Trainer)?)\\b(?:\\s*/\\s*[A-Za-z]+)?", "");
                for (String rawFac : sanitizedFacLine.split("[/&+,\\n]+")) {
                    String fac = sanitizeOcrFacultyText(rawFac);
                    if (!isValidOcrFacultyToken(fac)) {
                        continue;
                    }
                    Teacher matched = facultyTimetableSyncService.matchBestTeacher(fac, allTeachers);
                    if (matched == null && teacherService != null) {
                        Teacher probe = new Teacher();
                        probe.setDisplayName(fac);
                        probe.setFirstName(fac);
                        matched = teacherService.findDuplicateTeacher(probe).orElse(null);
                    }
                    if (matched != null) {
                        boolean dirtyMatched = false;
                        if (matched.getUser() == null && teacherService != null) {
                            teacherService.ensureFacultyUserAccount(matched);
                            dirtyMatched = true;
                        }
                        String existingDisp = (matched.getDisplayName() != null && !matched.getDisplayName().isBlank())
                                ? matched.getDisplayName().trim() : matched.getName().trim();
                        if (matched.getId() == null || seenExistingTeacherIds.add(matched.getId())) {
                            if (!existingDisp.isEmpty()) alreadyInDbFaculty.add(existingDisp);
                        }
                        String curHandling = matched.getSubjectHandling() != null ? matched.getSubjectHandling().trim() : "";
                        boolean alreadyListed = Arrays.stream(curHandling.split("[,/|]+"))
                                .map(String::trim)
                                .anyMatch(tok -> tok.equalsIgnoreCase(shortName));
                        if (!alreadyListed) {
                            matched.setSubjectHandling(curHandling.isEmpty() ? shortName : (curHandling + ", " + shortName));
                            dirtyMatched = true;
                        }
                        if (dirtyMatched) {
                            teacherRepository.save(matched);
                        }
                    } else if (dept != null) {
                        String cleanAlpha = fac.replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "")
                                .replaceAll("[^a-zA-Z0-9]", "").toLowerCase(Locale.ROOT);
                        if (cleanAlpha.length() < 3) continue;
                        String emailCandidate = cleanAlpha + "@sece.ac.in";
                        boolean isStudent = studentRepository != null && studentRepository.findAll().stream()
                                .anyMatch(st -> emailCandidate.equalsIgnoreCase(st.getCollegeEmail())
                                        || emailCandidate.equalsIgnoreCase(st.getEmail()));
                        if (isStudent) continue;

                        String empId = ("FAC_" + cleanAlpha).toUpperCase(Locale.ROOT);
                        if (empId.length() > 20) empId = empId.substring(0, 20);
                        String candidateEmpId = empId;
                        Teacher empMatched = allTeachers.stream().filter(t -> candidateEmpId.equalsIgnoreCase(t.getEmployeeId())).findFirst().orElse(null);
                        if (empMatched != null) {
                            int suffix = 2;
                            String uniqueId = candidateEmpId;
                            while (true) {
                                final String probeId = uniqueId;
                                if (allTeachers.stream().noneMatch(t -> probeId.equalsIgnoreCase(t.getEmployeeId()))) {
                                    empId = probeId;
                                    break;
                                }
                                String base = candidateEmpId.length() > 17 ? candidateEmpId.substring(0, 17) : candidateEmpId;
                                uniqueId = base + "_" + suffix++;
                            }
                        }
                        final String targetEmpId = empId;

                        Teacher nt = new Teacher();
                        nt.setEmployeeId(targetEmpId);
                        String stripped = fac.replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "").trim();
                        int sp = stripped.lastIndexOf(' ');
                        if (sp <= 0 && stripped.contains(".")) {
                            int dot = stripped.lastIndexOf('.');
                            String beforeDot = stripped.substring(0, dot).replace(".", "").trim();
                            String afterDot = stripped.substring(dot + 1).trim();
                            nt.setFirstName(!beforeDot.isEmpty() ? beforeDot : stripped);
                            nt.setLastName(afterDot);
                        } else {
                            nt.setFirstName(sp > 0 ? stripped.substring(0, sp).trim() : stripped);
                            nt.setLastName(sp > 0 ? stripped.substring(sp + 1).trim() : "");
                        }
                        nt.setDisplayName(fac);
                        nt.setDepartment(dept);
                        nt.setCollegeEmail(emailCandidate);
                        nt.setSubjectHandling(shortName);
                        Teacher savedNt = teacherService != null ? teacherService.saveTeacher(nt) : teacherRepository.save(nt);
                        allTeachers.add(savedNt);
                        if (savedNt.getId() != null) seenExistingTeacherIds.add(savedNt.getId());
                        newlyCreatedFaculty.add(fac);
                    }
                }
            }
        }
        StringBuilder notice = new StringBuilder();
        if (!newlyCreatedFaculty.isEmpty()) {
            notice.append("Added new faculty to DB with login credentials: ")
                    .append(String.join(", ", newlyCreatedFaculty)).append(".");
        }
        if (!alreadyInDbFaculty.isEmpty()) {
            if (notice.length() > 0) notice.append(" ");
            notice.append("Already stored in DB (duplicate entries skipped): ")
                    .append(String.join(", ", alreadyInDbFaculty)).append(".");
        }
        syncResult.put("newlyCreatedFaculty", new ArrayList<>(newlyCreatedFaculty));
        syncResult.put("alreadyInDbFaculty", new ArrayList<>(alreadyInDbFaculty));
        syncResult.put("facultySyncNotice", notice.toString());
        return syncResult;
    }
}
