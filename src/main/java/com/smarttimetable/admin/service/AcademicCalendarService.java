package com.smarttimetable.admin.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttimetable.admin.entity.AcademicCalendar;
import com.smarttimetable.admin.repository.AcademicCalendarRepository;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class AcademicCalendarService {

    @Autowired
    private AcademicCalendarRepository calendarRepository;

    @Autowired(required = false)
    private PeriodNotificationRepository periodNotificationRepository;

    @Value("${app.timezone:Asia/Kolkata}")
    private String configuredTimezone = "Asia/Kolkata";

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Pattern YEAR_PAIR_PATTERN = Pattern.compile("\\b(20\\d{2})\\s*[-–/]\\s*(20\\d{2})\\b");
    private static final Pattern DMY_RANGE_PATTERN = Pattern.compile(
            "(\\d{1,2}[./-]\\d{1,2}[./-]20\\d{2}|\\d{1,2}[./-]\\d{1,2}[./-]\\d{2}|\\d{1,2}(?:st|nd|rd|th)?\\s+[A-Za-z]{3,9}\\.?\\s+20\\d{2}|[A-Za-z]{3,9}\\.?\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+20\\d{2})\\s*(?:to|till|thru|through|[-–—]|&)\\s*(\\d{1,2}[./-]\\d{1,2}[./-]20\\d{2}|\\d{1,2}[./-]\\d{1,2}[./-]\\d{2}|\\d{1,2}(?:st|nd|rd|th)?\\s+[A-Za-z]{3,9}\\.?\\s+20\\d{2}|[A-Za-z]{3,9}\\.?\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+20\\d{2})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MONTH_YEAR_PATTERN = Pattern.compile(
            "\\b(January|February|March|April|May|June|July|August|September|October|November|December)\\s+(20\\d{2})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Map<String, Integer> MONTH_NAME_MAP = Map.ofEntries(
            Map.entry("jan", 1), Map.entry("january", 1),
            Map.entry("feb", 2), Map.entry("february", 2),
            Map.entry("mar", 3), Map.entry("march", 3),
            Map.entry("apr", 4), Map.entry("april", 4),
            Map.entry("may", 5),
            Map.entry("jun", 6), Map.entry("june", 6),
            Map.entry("jul", 7), Map.entry("july", 7),
            Map.entry("aug", 8), Map.entry("august", 8),
            Map.entry("sep", 9), Map.entry("sept", 9), Map.entry("september", 9),
            Map.entry("oct", 10), Map.entry("october", 10),
            Map.entry("nov", 11), Map.entry("november", 11),
            Map.entry("dec", 12), Map.entry("december", 12)
    );

    public Optional<AcademicCalendar> getActiveCalendar() {
        return calendarRepository.findFirstByActiveTrueOrderByUpdatedAtDesc();
    }

    public List<AcademicCalendar> listCalendars() {
        return calendarRepository.findAllByOrderByActiveDescUpdatedAtDesc();
    }

    public Optional<AcademicCalendar> getCalendarById(Long id) {
        return calendarRepository.findById(id);
    }

    public static byte[] renderPreviewPng(byte[] fileBytes, String contentType) {
        return ScannedCalendarMatrixExtractor.renderFirstPageAsPng(fileBytes, contentType);
    }

    public static Map<String, Object> prepareOcrRegions(
            byte[] fileBytes, String contentType, LocalDate startDateHint, String academicYearHint, String semesterHint) {
        return ScannedCalendarMatrixExtractor.extractOcrRegions(
                fileBytes, contentType, startDateHint, academicYearHint, semesterHint);
    }

    public Map<String, Object> prepareOcrRegionsById(Long id) {
        AcademicCalendar cal = calendarRepository.findById(id).orElse(null);
        if (cal == null || cal.getFileData() == null || cal.getFileData().length == 0) {
            return Map.of("cells", List.of());
        }
        return ScannedCalendarMatrixExtractor.extractOcrRegions(
                cal.getFileData(),
                cal.getContentType(),
                cal.getStartDate(),
                cal.getAcademicYear(),
                cal.getSemesterType());
    }

    public byte[] renderPreviewPngById(Long id) {
        AcademicCalendar cal = calendarRepository.findById(id).orElse(null);
        if (cal == null || cal.getFileData() == null || cal.getFileData().length == 0) {
            return null;
        }
        return ScannedCalendarMatrixExtractor.renderFirstPageAsPng(cal.getFileData(), cal.getContentType());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void backfillEmptyMatrixCalendars() {
        try {
            for (AcademicCalendar cal : calendarRepository.findAll()) {
                if (cal.getFileData() == null || cal.getFileData().length == 0) continue;
                List<Map<String, Object>> existing = parseHolidaysList(cal.getHolidaysJson());
                if (!existing.isEmpty()) {
                    boolean changed = false;
                    List<Map<String, Object>> repaired = new ArrayList<>();
                    for (Map<String, Object> item : existing) {
                        if (item == null) continue;
                        Map<String, Object> copy = new LinkedHashMap<>(item);
                        String rawLbl = String.valueOf(copy.getOrDefault("label", ""));
                        String cleaned = cleanOcrCellText(rawLbl);
                        LocalDate itemDate = parseFlexibleIsoDate(copy.get("date") != null ? String.valueOf(copy.get("date")) : null);
                        String itemType = String.valueOf(copy.getOrDefault("type", "HOLIDAY"));
                        String fixedLbl = "HOLIDAY".equalsIgnoreCase(itemType)
                                ? repairCalendarHolidayLabel(cleaned, itemDate)
                                : (cleaned.isBlank() ? rawLbl : cleaned);
                        if (!fixedLbl.equals(rawLbl)) {
                            copy.put("label", fixedLbl);
                            changed = true;
                        }
                        if (normalizeYearsList(copy.get("years")).isEmpty()) {
                            List<Integer> inferredYrs = extractYearsFromContextStatic(fixedLbl);
                            if (!inferredYrs.isEmpty()) {
                                copy.put("years", inferredYrs);
                                changed = true;
                            }
                        }
                        repaired.add(copy);
                    }
                    if (changed) {
                        cal.setHolidaysJson(objectMapper.writeValueAsString(normalizeHolidayEntries(repaired)));
                        cal.setUpdatedAt(LocalDateTime.now());
                        calendarRepository.save(cal);
                    }
                }
                boolean onlyGeneric = !existing.isEmpty() && existing.stream()
                        .allMatch(m -> isGenericHolidayLabel(String.valueOf(m.getOrDefault("label", ""))));
                if (!existing.isEmpty() && !onlyGeneric) continue;
                try {
                    reextractFromStoredFile(cal.getId(), null);
                } catch (Exception ignored) {
                    // Isolate single-row failure
                }
            }
        } catch (Exception ignored) {
            // Never block application startup on optional background backfill
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public AcademicCalendar createOrUploadCalendar(
            MultipartFile file,
            String title,
            String academicYear,
            String semesterType,
            LocalDate startDate,
            LocalDate endDate,
            boolean firstThirdSatHoliday,
            boolean allSaturdaysHoliday,
            boolean sundayHoliday,
            String holidaysJson,
            String uploadedBy) throws Exception {
        return createOrUploadCalendar(
                file, title, academicYear, semesterType,
                startDate, endDate, firstThirdSatHoliday, allSaturdaysHoliday, sundayHoliday,
                holidaysJson, null, uploadedBy);
    }

    @Transactional(rollbackFor = Exception.class)
    public AcademicCalendar createOrUploadCalendar(
            MultipartFile file,
            String title,
            String academicYear,
            String semesterType,
            LocalDate startDate,
            LocalDate endDate,
            boolean firstThirdSatHoliday,
            boolean allSaturdaysHoliday,
            boolean sundayHoliday,
            String holidaysJson,
            String clientExtractedText,
            String uploadedBy) throws Exception {
        return createOrUploadCalendar(
                file, title, academicYear, semesterType,
                startDate, endDate, firstThirdSatHoliday, allSaturdaysHoliday, sundayHoliday,
                holidaysJson, clientExtractedText, null, uploadedBy);
    }

    @Transactional(rollbackFor = Exception.class)
    public AcademicCalendar createOrUploadCalendar(
            MultipartFile file,
            String title,
            String academicYear,
            String semesterType,
            LocalDate startDate,
            LocalDate endDate,
            boolean firstThirdSatHoliday,
            boolean allSaturdaysHoliday,
            boolean sundayHoliday,
            String holidaysJson,
            String clientExtractedText,
            String cellAnnotationsJson,
            String uploadedBy) throws Exception {

        byte[] fileBytes = null;
        String fileName = null;
        String contentType = null;
        if (file != null && !file.isEmpty()) {
            fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "academic-calendar";
            String lower = fileName.toLowerCase(Locale.ENGLISH);
            String ct = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ENGLISH) : "";
            boolean isPdf = ct.contains("pdf") || lower.endsWith(".pdf");
            boolean isImage = ct.startsWith("image/")
                    || lower.endsWith(".png") || lower.endsWith(".jpg")
                    || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".gif");
            if (!isPdf && !isImage) {
                throw new IllegalArgumentException("Only PDF and image files (.pdf, .png, .jpg, .jpeg, .webp) are supported for Academic Calendar.");
            }
            contentType = isPdf ? "application/pdf" : (ct.startsWith("image/") ? ct : "image/png");
            fileBytes = file.getBytes();
        }

        // Deactivate prior active semester calendars when a new semester calendar is uploaded/activated
        LocalDateTime deactivationTs = LocalDateTime.now();
        for (AcademicCalendar existing : calendarRepository.findAll()) {
            if (existing.isActive()) {
                existing.setActive(false);
                existing.setUpdatedAt(deactivationTs);
                calendarRepository.save(existing);
            }
        }

        AcademicCalendar cal = new AcademicCalendar();
        StringBuilder combinedText = new StringBuilder();
        if (fileBytes != null && "application/pdf".equals(contentType)) {
            String pdfText = extractPdfTextSafely(fileBytes);
            if (!pdfText.isBlank()) combinedText.append(pdfText).append('\n');
        }
        if (clientExtractedText != null && !clientExtractedText.isBlank()) {
            combinedText.append(clientExtractedText.trim()).append('\n');
        }
        String extractedText = combinedText.toString().trim();

        List<Map<String, Object>> parsedEntries = parseHolidaysList(holidaysJson);
        Map<String, Object> extractedMeta = extractMetadataFromText(extractedText);

        if (!extractedText.isBlank()) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> fromText = (List<Map<String, Object>>) extractedMeta.get("holidays");
            if (fromText != null && !fromText.isEmpty()) {
                parsedEntries.addAll(fromText);
            }
        }
        if (cellAnnotationsJson != null && !cellAnnotationsJson.isBlank()) {
            parsedEntries.addAll(parseCellAnnotations(cellAnnotationsJson));
        }
        LocalDate matrixStart = null;
        LocalDate matrixEnd = null;
        if (fileBytes != null) {
            Map<String, Object> matrixMeta = ScannedCalendarMatrixExtractor.extractMatrixSummary(
                    fileBytes,
                    contentType,
                    startDate != null ? startDate : (LocalDate) extractedMeta.get("startDate"),
                    academicYear != null ? academicYear : String.valueOf(extractedMeta.getOrDefault("academicYear", "")),
                    semesterType != null ? semesterType : String.valueOf(extractedMeta.getOrDefault("semesterType", "")));
            matrixStart = parseFlexibleIsoDate(matrixMeta.get("matrixStartDate") != null ? String.valueOf(matrixMeta.get("matrixStartDate")) : null);
            matrixEnd = parseFlexibleIsoDate(matrixMeta.get("matrixEndDate") != null ? String.valueOf(matrixMeta.get("matrixEndDate")) : null);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> fromMatrix = (List<Map<String, Object>>) matrixMeta.get("holidays");
            if (fromMatrix != null && !fromMatrix.isEmpty()) {
                parsedEntries.addAll(fromMatrix);
            }
        }
        if (parsedEntries.isEmpty() && fileBytes != null && geminiApiKey != null && !geminiApiKey.isBlank()) {
            Map<String, Object> aiMeta = extractMetadataViaGemini(fileBytes, contentType);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> aiHolidays = (List<Map<String, Object>>) aiMeta.get("holidays");
            if (aiHolidays != null) parsedEntries.addAll(aiHolidays);
            if ((academicYear == null || academicYear.isBlank()) && aiMeta.get("academicYear") != null) {
                academicYear = String.valueOf(aiMeta.get("academicYear"));
            }
            if ((semesterType == null || semesterType.isBlank()) && aiMeta.get("semesterType") != null) {
                semesterType = String.valueOf(aiMeta.get("semesterType"));
            }
            if (startDate == null && aiMeta.get("startDate") != null) {
                startDate = parseFlexibleIsoDate(String.valueOf(aiMeta.get("startDate")));
            }
            if (endDate == null && aiMeta.get("endDate") != null) {
                endDate = parseFlexibleIsoDate(String.valueOf(aiMeta.get("endDate")));
            }
        }

        String resolvedYear = academicYear != null && !academicYear.isBlank()
                ? academicYear.trim()
                : String.valueOf(extractedMeta.getOrDefault("academicYear", ""));
        String resolvedSem = semesterType != null && !semesterType.isBlank()
                ? semesterType.trim().toUpperCase(Locale.ENGLISH)
                : String.valueOf(extractedMeta.getOrDefault("semesterType", "EVEN"));
        if (resolvedSem.isBlank()) resolvedSem = "EVEN";

        LocalDate resolvedStart = startDate != null ? startDate : (matrixStart != null ? matrixStart : (LocalDate) extractedMeta.get("startDate"));
        LocalDate resolvedEnd = endDate != null ? endDate : (matrixEnd != null ? matrixEnd : (LocalDate) extractedMeta.get("endDate"));
        if (endDate == null && resolvedEnd != null && matrixEnd != null && matrixEnd.isAfter(resolvedEnd)) {
            resolvedEnd = matrixEnd;
        }
        if (startDate == null && resolvedStart != null && matrixStart != null && matrixStart.isBefore(resolvedStart)) {
            resolvedStart = matrixStart;
        }
        if (resolvedStart != null && resolvedEnd != null && resolvedEnd.isBefore(resolvedStart)) {
            throw new IllegalArgumentException("Academic calendar endDate cannot be before startDate.");
        }

        String resolvedTitle = title != null && !title.isBlank()
                ? title.trim()
                : (!resolvedYear.isBlank()
                    ? "Academic Calendar " + resolvedYear + " (" + resolvedSem + " Semester)"
                    : (fileName != null ? fileName : "Academic Calendar"));

        cal.setTitle(resolvedTitle);
        cal.setAcademicYear(resolvedYear);
        cal.setSemesterType(resolvedSem);
        cal.setStartDate(resolvedStart);
        cal.setEndDate(resolvedEnd);
        cal.setFirstThirdSatHoliday(firstThirdSatHoliday);
        cal.setAllSaturdaysHoliday(allSaturdaysHoliday);
        cal.setSundayHoliday(sundayHoliday);
        cal.setHolidaysJson(objectMapper.writeValueAsString(normalizeHolidayEntries(parsedEntries)));
        cal.setFileName(fileName);
        cal.setContentType(contentType);
        cal.setFileData(fileBytes);
        cal.setActive(true);
        cal.setUploadedBy(uploadedBy != null && !uploadedBy.isBlank() ? uploadedBy : "admin");
        LocalDateTime now = LocalDateTime.now();
        cal.setCreatedAt(now);
        cal.setUpdatedAt(now);

        return calendarRepository.save(cal);
    }

    @Transactional(rollbackFor = Exception.class)
    public Optional<AcademicCalendar> updateCalendar(Long id, Map<String, Object> body) throws Exception {
        AcademicCalendar cal = calendarRepository.findById(id).orElse(null);
        if (cal == null) return Optional.empty();
        if (body == null) return Optional.of(cal);

        if (body.containsKey("title") && body.get("title") != null) {
            String t = body.get("title").toString().trim();
            if (!t.isEmpty()) cal.setTitle(t);
        }
        if (body.containsKey("academicYear")) {
            cal.setAcademicYear(body.get("academicYear") != null ? body.get("academicYear").toString().trim() : "");
        }
        if (body.containsKey("semesterType") && body.get("semesterType") != null) {
            cal.setSemesterType(body.get("semesterType").toString().trim().toUpperCase(Locale.ENGLISH));
        }
        if (body.containsKey("startDate")) {
            Object rawStart = body.get("startDate");
            String startStr = rawStart != null ? rawStart.toString().trim() : "";
            LocalDate parsedStart = parseFlexibleIsoDate(startStr);
            if (!startStr.isEmpty() && !"null".equalsIgnoreCase(startStr) && parsedStart == null) {
                throw new IllegalArgumentException("Invalid startDate format: " + startStr);
            }
            cal.setStartDate(parsedStart);
        }
        if (body.containsKey("endDate")) {
            Object rawEnd = body.get("endDate");
            String endStr = rawEnd != null ? rawEnd.toString().trim() : "";
            LocalDate parsedEnd = parseFlexibleIsoDate(endStr);
            if (!endStr.isEmpty() && !"null".equalsIgnoreCase(endStr) && parsedEnd == null) {
                throw new IllegalArgumentException("Invalid endDate format: " + endStr);
            }
            cal.setEndDate(parsedEnd);
        }
        if (cal.getStartDate() != null && cal.getEndDate() != null && cal.getEndDate().isBefore(cal.getStartDate())) {
            throw new IllegalArgumentException("Academic calendar endDate cannot be before startDate.");
        }
        if (body.containsKey("firstThirdSatHoliday") && body.get("firstThirdSatHoliday") != null) {
            cal.setFirstThirdSatHoliday(Boolean.parseBoolean(String.valueOf(body.get("firstThirdSatHoliday"))));
        }
        if (body.containsKey("allSaturdaysHoliday") && body.get("allSaturdaysHoliday") != null) {
            cal.setAllSaturdaysHoliday(Boolean.parseBoolean(String.valueOf(body.get("allSaturdaysHoliday"))));
        }
        if (body.containsKey("sundayHoliday") && body.get("sundayHoliday") != null) {
            cal.setSundayHoliday(Boolean.parseBoolean(String.valueOf(body.get("sundayHoliday"))));
        }
        if (body.containsKey("holidays")) {
            List<Map<String, Object>> normalized = normalizeHolidayEntries(parseHolidaysObject(body.get("holidays")));
            cal.setHolidaysJson(objectMapper.writeValueAsString(normalized));
            pruneOrphanWorkingNotifications(normalized);
        }
        LocalDateTime nowTs = LocalDateTime.now();
        if (body.containsKey("active") && body.get("active") != null && Boolean.parseBoolean(String.valueOf(body.get("active")))) {
            for (AcademicCalendar other : calendarRepository.findAll()) {
                if (!id.equals(other.getId()) && other.isActive()) {
                    other.setActive(false);
                    other.setUpdatedAt(nowTs);
                    calendarRepository.save(other);
                }
            }
            cal.setActive(true);
        }
        cal.setUpdatedAt(nowTs);
        return Optional.of(calendarRepository.save(cal));
    }

    @Transactional
    public Optional<AcademicCalendar> activateCalendar(Long id) {
        AcademicCalendar target = calendarRepository.findById(id).orElse(null);
        if (target == null) return Optional.empty();
        LocalDateTime nowTs = LocalDateTime.now();
        for (AcademicCalendar cal : calendarRepository.findAll()) {
            boolean shouldBeActive = id.equals(cal.getId());
            if (cal.isActive() != shouldBeActive) {
                cal.setActive(shouldBeActive);
                cal.setUpdatedAt(nowTs);
                calendarRepository.save(cal);
            }
        }
        target.setActive(true);
        target.setUpdatedAt(nowTs);
        return Optional.of(calendarRepository.save(target));
    }

    @Transactional
    public boolean deleteCalendar(Long id) {
        AcademicCalendar cal = calendarRepository.findById(id).orElse(null);
        if (cal == null) return false;
        boolean wasActive = cal.isActive();
        calendarRepository.delete(cal);
        if (wasActive) {
            calendarRepository.findAllByOrderByActiveDescUpdatedAtDesc().stream().findFirst().ifPresent(next -> {
                next.setActive(true);
                next.setUpdatedAt(LocalDateTime.now());
                calendarRepository.save(next);
            });
        }
        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public AcademicCalendar applyPlanChange(Map<String, Object> body, String actorUsername) throws Exception {
        if (body == null) {
            throw new IllegalArgumentException("Plan change payload is required.");
        }
        Object rawAction = body.get("action");
        String action = rawAction != null && !String.valueOf(rawAction).trim().isEmpty()
                ? String.valueOf(rawAction).trim().toUpperCase(Locale.ENGLISH)
                : "CANCEL_HOLIDAY";
        LocalDate fromDate = parseFlexibleIsoDate(body.get("fromDate") != null ? String.valueOf(body.get("fromDate")) : null);
        LocalDate toDate = parseFlexibleIsoDate(body.get("toDate") != null ? String.valueOf(body.get("toDate")) : null);
        if (fromDate == null) {
            throw new IllegalArgumentException("A valid From Date is required.");
        }
        if (toDate == null || toDate.isBefore(fromDate)) {
            toDate = fromDate;
        }
        List<Integer> targetYears = normalizeYearsList(body.get("years"));
        String reason = body.get("reason") != null ? String.valueOf(body.get("reason")).trim() : "";

        LocalDate today = LocalDate.now(resolveCalendarZone());
        if (toDate.isBefore(today)) {
            throw new IllegalArgumentException("Cannot cancel or extend leave for a past date (" + toDate + ") that has already ended.");
        }

        AcademicCalendar cal = getActiveCalendar().orElse(null);
        if (cal == null) {
            cal = createOrUploadCalendar(
                    null,
                    "Academic Calendar " + fromDate.getYear() + "-" + (fromDate.getYear() + 1),
                    fromDate.getYear() + "-" + (fromDate.getYear() + 1),
                    fromDate.getMonthValue() <= 5 ? "EVEN" : "ODD",
                    null, null, true, false, true, "[]", null, actorUsername);
        }

        List<Map<String, Object>> currentList = parseHolidaysList(cal.getHolidaysJson());
        if (fromDate.isBefore(today)) {
            if ("CANCEL_HOLIDAY".equals(action) || "WORKING".equals(action)) {
                throw new IllegalArgumentException("Past leave dates before today (" + fromDate + ") cannot be converted to Working Day.");
            }
            boolean matchesOngoingHoliday = currentList.stream().anyMatch(entry -> {
                if (entry == null) return false;
                String eType = String.valueOf(entry.getOrDefault("type", "HOLIDAY")).trim().toUpperCase(Locale.ENGLISH);
                if ("WORKING".equals(eType) || "YEAR_START".equals(eType)) return false;
                LocalDate eStart = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
                LocalDate eEnd = parseFlexibleIsoDate(entry.get("endDate") != null ? String.valueOf(entry.get("endDate")) : null);
                if (eStart == null) return false;
                if (eEnd == null || eEnd.isBefore(eStart)) eEnd = eStart;
                return Objects.equals(eStart, fromDate) && !eEnd.isBefore(today);
            });
            if (!matchesOngoingHoliday) {
                throw new IllegalArgumentException("Past leave dates before today (" + fromDate + ") cannot be extended.");
            }
        }
        List<Map<String, Object>> updatedList = new ArrayList<>();

        if ("CANCEL_HOLIDAY".equals(action) || "WORKING".equals(action)) {
            String workLabel = !reason.isBlank() ? reason : "Leave Cancelled — Working Day";
            for (Map<String, Object> entry : currentList) {
                if (entry == null) continue;
                String eType = String.valueOf(entry.getOrDefault("type", "HOLIDAY")).trim().toUpperCase(Locale.ENGLISH);
                LocalDate eStart = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
                LocalDate eEnd = parseFlexibleIsoDate(entry.get("endDate") != null ? String.valueOf(entry.get("endDate")) : null);
                if (eEnd == null || (eStart != null && eEnd.isBefore(eStart))) eEnd = eStart;
                List<Integer> eYears = normalizeYearsList(entry.get("years"));
                boolean exactSameRangeAndYears = !"WORKING".equals(eType)
                        && Objects.equals(eStart, fromDate)
                        && Objects.equals(eEnd, toDate)
                        && Objects.equals(eYears, targetYears);
                if (exactSameRangeAndYears) {
                    continue;
                }
                updatedList.add(entry);
            }
            Map<String, Object> workOverride = new LinkedHashMap<>();
            workOverride.put("date", fromDate.toString());
            workOverride.put("endDate", toDate.toString());
            workOverride.put("label", workLabel);
            workOverride.put("type", "WORKING");
            if (!targetYears.isEmpty()) {
                workOverride.put("years", targetYears);
            }
            updatedList.add(workOverride);
        } else if ("EXTEND_HOLIDAY".equals(action) || "HOLIDAY".equals(action) || "ADD_HOLIDAY".equals(action)) {
            String holLabel = !reason.isBlank() ? reason : "Extended / Declared Holiday";
            LocalDate unionStart = fromDate;
            LocalDate unionEnd = toDate;
            String preservedLabel = null;
            for (Map<String, Object> entry : currentList) {
                if (entry == null) continue;
                String eType = String.valueOf(entry.getOrDefault("type", "HOLIDAY")).trim().toUpperCase(Locale.ENGLISH);
                LocalDate eStart = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
                LocalDate eEnd = parseFlexibleIsoDate(entry.get("endDate") != null ? String.valueOf(entry.get("endDate")) : null);
                if (eStart == null) continue;
                if (eEnd == null || eEnd.isBefore(eStart)) eEnd = eStart;
                List<Integer> eYears = normalizeYearsList(entry.get("years"));

                // Drop conflicting WORKING override for identical/contained dates if Admin explicitly extends/declares HOLIDAY here
                if ("WORKING".equals(eType) && Objects.equals(eYears, targetYears)
                        && !eEnd.isBefore(fromDate) && !eStart.isAfter(toDate)) {
                    continue;
                }

                if (!"WORKING".equals(eType) && Objects.equals(eYears, targetYears)
                        && !unionEnd.isBefore(eStart.minusDays(1)) && !unionStart.isAfter(eEnd.plusDays(1))) {
                    if (eStart.isBefore(unionStart)) unionStart = eStart;
                    if (eEnd.isAfter(unionEnd)) unionEnd = eEnd;
                    if (preservedLabel == null && entry.get("label") != null && !String.valueOf(entry.get("label")).isBlank()) {
                        preservedLabel = String.valueOf(entry.get("label"));
                    }
                    continue;
                }
                updatedList.add(entry);
            }
            Map<String, Object> holEntry = new LinkedHashMap<>();
            holEntry.put("date", unionStart.toString());
            holEntry.put("endDate", unionEnd.toString());
            holEntry.put("label", !reason.isBlank() ? holLabel : (preservedLabel != null ? preservedLabel : holLabel));
            holEntry.put("type", "HOLIDAY");
            if (!targetYears.isEmpty()) {
                holEntry.put("years", targetYears);
            }
            updatedList.add(holEntry);
        } else {
            throw new IllegalArgumentException("Unsupported Academic Calendar plan action: " + action);
        }

        cal.setHolidaysJson(objectMapper.writeValueAsString(normalizeHolidayEntries(updatedList)));
        cal.setUpdatedAt(LocalDateTime.now());
        AcademicCalendar savedCal = calendarRepository.save(cal);
        syncWorkingConversionNotification(action, fromDate, toDate, targetYears, reason);
        return savedCal;
    }

    private ZoneId resolveCalendarZone() {
        try {
            return (configuredTimezone != null && !configuredTimezone.isBlank())
                    ? ZoneId.of(configuredTimezone.trim())
                    : ZoneId.of("Asia/Kolkata");
        } catch (Exception ignored) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    private void syncWorkingConversionNotification(
            String action, LocalDate fromDate, LocalDate toDate, List<Integer> targetYears, String reason) {
        if (periodNotificationRepository == null || fromDate == null || toDate == null) return;
        boolean convertedToWorking = "CANCEL_HOLIDAY".equals(action) || "WORKING".equals(action);
        String targetSection = (targetYears == null || targetYears.isEmpty())
                ? "ALL"
                : "YEAR:" + targetYears.stream().map(String::valueOf).collect(Collectors.joining(","));

        // Remove any prior calendar_working notifications overlapping this date range & scope
        List<PeriodNotification> existing = periodNotificationRepository.findAll();
        List<PeriodNotification> toDelete = new ArrayList<>();
        for (PeriodNotification n : existing) {
            if (n == null || !"calendar_working".equalsIgnoreCase(n.getSource())) continue;
            if (n.getDate() == null) continue;
            boolean sameOrAllScope = "ALL".equalsIgnoreCase(targetSection)
                    || "ALL".equalsIgnoreCase(n.getSectionName())
                    || targetSection.equalsIgnoreCase(n.getSectionName());
            if (sameOrAllScope && !n.getDate().isBefore(fromDate) && !n.getDate().isAfter(toDate)) {
                toDelete.add(n);
            }
        }
        if (!toDelete.isEmpty()) {
            periodNotificationRepository.deleteAll(toDelete);
        }

        // Show notification ONLY when a holiday is converted to a working day; leave unchanged holidays silent
        if (!convertedToWorking) return;
        LocalDate today = LocalDate.now(resolveCalendarZone());
        if (toDate.isBefore(today)) return;

        String rangeStr = fromDate.equals(toDate) ? fromDate.toString() : (fromDate + " to " + toDate);
        String yrScopeLabel = (targetYears == null || targetYears.isEmpty())
                ? "All Years"
                : formatYearsTag(targetYears);
        String cleanReason = reason != null ? reason.trim() : "";
        String msg = "Academic Calendar Notice: Holiday cancelled on " + rangeStr
                + " (" + yrScopeLabel + ") — Converted to Working Day"
                + (!cleanReason.isEmpty() ? ": " + cleanReason : ".");

        PeriodNotification notif = new PeriodNotification();
        notif.setDate(toDate);
        notif.setDay(fromDate.equals(toDate)
                ? fromDate.getDayOfWeek().name().charAt(0) + fromDate.getDayOfWeek().name().substring(1).toLowerCase(Locale.ENGLISH)
                : "Schedule");
        notif.setPeriodIndex(0);
        notif.setSectionName(targetSection);
        notif.setOriginalFaculty("");
        notif.setStaff("Working Day");
        notif.setReason(msg);
        notif.setSource("calendar_working");
        periodNotificationRepository.save(notif);
    }

    private void pruneOrphanWorkingNotifications(List<Map<String, Object>> normalizedHolidays) {
        if (periodNotificationRepository == null) return;
        List<PeriodNotification> toDelete = new ArrayList<>();
        for (PeriodNotification n : periodNotificationRepository.findAll()) {
            if (n == null || !"calendar_working".equalsIgnoreCase(n.getSource()) || n.getDate() == null) continue;
            boolean stillHasWorkingOverride = false;
            if (normalizedHolidays != null) {
                for (Map<String, Object> h : normalizedHolidays) {
                    if (h != null && "WORKING".equalsIgnoreCase(String.valueOf(h.get("type"))) && matchesHolidayDateRange(n.getDate(), h)) {
                        stillHasWorkingOverride = true;
                        break;
                    }
                }
            }
            if (!stillHasWorkingOverride) {
                toDelete.add(n);
            }
        }
        if (!toDelete.isEmpty()) {
            periodNotificationRepository.deleteAll(toDelete);
        }
    }

    public static Integer extractStudyYearFromSection(String sectionName) {
        if (sectionName == null || sectionName.isBlank()) return null;
        String clean = sectionName.trim().toUpperCase(Locale.ENGLISH);
        Matcher roman = Pattern.compile("^\\s*(IV|III|II|I)(?:\\b|\\s|-)").matcher(clean);
        if (roman.find()) {
            return switch (roman.group(1)) {
                case "I" -> 1;
                case "II" -> 2;
                case "III" -> 3;
                case "IV" -> 4;
                default -> null;
            };
        }
        Matcher leadDigit = Pattern.compile("^\\s*([1-4])(?:\\b|\\s|-)").matcher(clean);
        if (leadDigit.find()) {
            return Integer.parseInt(leadDigit.group(1));
        }
        Matcher numYr = Pattern.compile("\\b([1-4])(?:ST|ND|RD|TH)?\\s*(?:YEAR|YR)\\b").matcher(clean);
        if (numYr.find()) {
            return Integer.parseInt(numYr.group(1));
        }
        Matcher sem = Pattern.compile("\\bSEM(?:ESTER)?\\s*[-:]?\\s*([1-8])\\b").matcher(clean);
        if (sem.find()) {
            int s = Integer.parseInt(sem.group(1));
            return ((s - 1) / 2) + 1;
        }
        return null;
    }

    private static List<Integer> normalizeYearsList(Object rawYears) {
        if (rawYears == null) return List.of();
        TreeSet<Integer> yrs = new TreeSet<>();
        if (rawYears instanceof Collection<?> col) {
            for (Object item : col) {
                parseYearTokenInto(String.valueOf(item), yrs);
            }
        } else {
            String s = String.valueOf(rawYears).trim();
            if (!s.isEmpty() && !"null".equalsIgnoreCase(s) && !"ALL".equalsIgnoreCase(s) && !"[]".equals(s)) {
                for (String tok : s.replace("[", "").replace("]", "").split("[,;/\\s]+")) {
                    parseYearTokenInto(tok, yrs);
                }
            }
        }
        return new ArrayList<>(yrs);
    }

    private static void parseYearTokenInto(String token, Set<Integer> out) {
        if (token == null) return;
        String u = token.trim().toUpperCase(Locale.ENGLISH);
        switch (u) {
            case "1", "I", "1ST", "FIRST" -> out.add(1);
            case "2", "II", "2ND", "SECOND" -> out.add(2);
            case "3", "III", "3RD", "THIRD" -> out.add(3);
            case "4", "IV", "4TH", "FOURTH", "FINAL" -> out.add(4);
            default -> {}
        }
    }

    private static boolean entryAppliesToYear(Map<String, Object> entry, Integer targetYear) {
        List<Integer> yrs = normalizeYearsList(entry != null ? entry.get("years") : null);
        if (yrs.isEmpty()) return true;
        if (targetYear == null) return false;
        return yrs.contains(targetYear);
    }

    public boolean isHolidayDate(LocalDate date) {
        if (date == null) return false;
        Optional<AcademicCalendar> active = getActiveCalendar();
        if (active.isEmpty()) {
            return date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY;
        }
        return !Boolean.TRUE.equals(evaluateWorkingDay(active.get(), date).get("workingDay"));
    }

    public boolean isHolidayDateForSection(LocalDate date, String sectionName) {
        if (date == null) return false;
        Optional<AcademicCalendar> active = getActiveCalendar();
        if (active.isEmpty()) {
            return date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY;
        }
        return !Boolean.TRUE.equals(evaluateWorkingDayForSection(active.get(), date, sectionName).get("workingDay"));
    }

    public Map<String, Object> evaluateWorkingDay(AcademicCalendar cal, LocalDate date) {
        return evaluateWorkingDay(cal, date, null);
    }

    public Map<String, Object> evaluateWorkingDayForSection(AcademicCalendar cal, LocalDate date, String sectionName) {
        return evaluateWorkingDay(cal, date, extractStudyYearFromSection(sectionName));
    }

    public Map<String, Object> evaluateWorkingDayForTeacherYears(AcademicCalendar cal, LocalDate date, Collection<Integer> teacherYears) {
        if (date == null) return Map.of("workingDay", true, "reason", "Working Day");
        if (cal != null && teacherYears != null && !teacherYears.isEmpty()) {
            String lastHolidayReason = null;
            for (Integer yr : teacherYears) {
                if (yr == null) continue;
                Map<String, Object> yrEval = evaluateWorkingDay(cal, date, yr);
                if (Boolean.TRUE.equals(yrEval.get("workingDay"))) {
                    return Map.of("workingDay", true, "reason", "Working Day");
                }
                lastHolidayReason = String.valueOf(yrEval.getOrDefault("reason", "Holiday"));
            }
            if (lastHolidayReason != null) {
                return Map.of("workingDay", false, "reason", lastHolidayReason);
            }
        }
        return evaluateWorkingDay(cal, date, null);
    }

    public Map<String, Object> evaluateWorkingDay(AcademicCalendar cal, LocalDate date, Integer targetYear) {
        if (date == null) {
            return Map.of("workingDay", true, "reason", "Working Day");
        }
        if (cal == null) {
            if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
                return Map.of("workingDay", false, "reason", "Sunday Holiday");
            }
            return Map.of("workingDay", true, "reason", "Working Day");
        }
        if (cal.getStartDate() != null && date.isBefore(cal.getStartDate())) {
            return Map.of("workingDay", false, "reason", "Before active semester start (" + cal.getStartDate() + ")");
        }
        if (cal.getEndDate() != null && date.isAfter(cal.getEndDate())) {
            return Map.of("workingDay", false, "reason", "After active semester end (" + cal.getEndDate() + ")");
        }

        List<Map<String, Object>> entries = parseHolidaysList(cal.getHolidaysJson());
        if (targetYear != null) {
            LocalDate yrOpening = null;
            for (Map<String, Object> entry : entries) {
                if (!"YEAR_START".equalsIgnoreCase(String.valueOf(entry.get("type")))) continue;
                List<Integer> yrs = normalizeYearsList(entry.get("years"));
                if (!yrs.isEmpty() && yrs.contains(targetYear)) {
                    LocalDate od = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
                    if (od != null && (yrOpening == null || od.isAfter(yrOpening))) {
                        yrOpening = od;
                    }
                }
            }
            if (yrOpening != null && date.isBefore(yrOpening)) {
                String yrLbl = formatYearsTag(List.of(targetYear));
                return Map.of("workingDay", false,
                        "reason", "Before " + yrLbl + " Classes Commencement (" + yrOpening + ")");
            }
        }
        for (Map<String, Object> entry : entries) {
            if (!"WORKING".equalsIgnoreCase(String.valueOf(entry.get("type")))) continue;
            if (!entryAppliesToYear(entry, targetYear)) continue;
            if (matchesHolidayDateRange(date, entry)) {
                String lbl = String.valueOf(entry.getOrDefault("label", "Compensated Working Day"));
                return Map.of("workingDay", true, "reason", lbl.isBlank() ? "Compensated Working Day" : lbl);
            }
        }
        Map<String, Object> bestHoliday = null;
        long bestSpan = Long.MAX_VALUE;
        boolean bestGeneric = true;
        for (Map<String, Object> entry : entries) {
            String etype = String.valueOf(entry.get("type"));
            if ("WORKING".equalsIgnoreCase(etype) || "YEAR_START".equalsIgnoreCase(etype)) continue;
            if (!entryAppliesToYear(entry, targetYear)) continue;
            if (!matchesHolidayDateRange(date, entry)) continue;
            LocalDate es = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
            LocalDate ee = parseFlexibleIsoDate(entry.get("endDate") != null ? String.valueOf(entry.get("endDate")) : null);
            long span = (es != null && ee != null && !ee.isBefore(es)) ? (ee.toEpochDay() - es.toEpochDay()) : 0L;
            boolean generic = isGenericHolidayLabel(String.valueOf(entry.getOrDefault("label", "")));
            if (bestHoliday == null
                    || (bestGeneric && !generic)
                    || (bestGeneric == generic && span < bestSpan)) {
                bestHoliday = entry;
                bestSpan = span;
                bestGeneric = generic;
            }
        }
        if (bestHoliday != null) {
            String lbl = String.valueOf(bestHoliday.getOrDefault("label", "Declared Holiday"));
            List<Integer> yrs = normalizeYearsList(bestHoliday.get("years"));
            String yrTag = formatYearsTag(yrs);
            String fullLbl = (lbl.isBlank() ? "Declared Holiday" : lbl) + (yrTag.isEmpty() || lbl.toUpperCase(Locale.ENGLISH).contains("YEAR") ? "" : " (" + yrTag + ")");
            return Map.of("workingDay", false, "reason", fullLbl);
        }

        if (cal.isSundayHoliday() && date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return Map.of("workingDay", false, "reason", "Sunday Holiday");
        }
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY) {
            if (cal.isAllSaturdaysHoliday()) {
                return Map.of("workingDay", false, "reason", "Saturday Holiday");
            }
            if (cal.isFirstThirdSatHoliday()) {
                int weekOfMonth = ((date.getDayOfMonth() - 1) / 7) + 1;
                if (weekOfMonth == 1 || weekOfMonth == 3) {
                    return Map.of("workingDay", false, "reason",
                            (weekOfMonth == 1 ? "1st" : "3rd") + " Saturday Holiday");
                }
            }
        }
        return Map.of("workingDay", true, "reason", "Working Day");
    }

    private static String formatYearsTag(List<Integer> years) {
        if (years == null || years.isEmpty()) return "";
        List<String> labels = new ArrayList<>();
        for (Integer y : years) {
            labels.add(switch (y) {
                case 1 -> "I Year";
                case 2 -> "II Year";
                case 3 -> "III Year";
                case 4 -> "IV Year";
                default -> y + " Year";
            });
        }
        return String.join(", ", labels);
    }

    public boolean isWorkingDay(AcademicCalendar cal, LocalDate date) {
        return Boolean.TRUE.equals(evaluateWorkingDay(cal, date).get("workingDay"));
    }

    public Map<String, Object> toDto(AcademicCalendar cal) {
        if (cal == null) return Map.of();
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", cal.getId());
        dto.put("title", cal.getTitle());
        dto.put("academicYear", cal.getAcademicYear() != null ? cal.getAcademicYear() : "");
        dto.put("semesterType", cal.getSemesterType() != null ? cal.getSemesterType() : "EVEN");
        dto.put("startDate", cal.getStartDate() != null ? cal.getStartDate().toString() : "");
        dto.put("endDate", cal.getEndDate() != null ? cal.getEndDate().toString() : "");
        dto.put("firstThirdSatHoliday", cal.isFirstThirdSatHoliday());
        dto.put("allSaturdaysHoliday", cal.isAllSaturdaysHoliday());
        dto.put("sundayHoliday", cal.isSundayHoliday());
        List<Map<String, Object>> holidays = parseHolidaysList(cal.getHolidaysJson());
        dto.put("holidays", holidays);
        Map<String, String> yearStartDates = new LinkedHashMap<>();
        for (Map<String, Object> h : holidays) {
            if ("YEAR_START".equalsIgnoreCase(String.valueOf(h.get("type"))) && h.get("date") != null) {
                for (Integer y : normalizeYearsList(h.get("years"))) {
                    yearStartDates.put(String.valueOf(y), String.valueOf(h.get("date")));
                }
            }
        }
        dto.put("yearStartDates", yearStartDates);
        dto.put("fileName", cal.getFileName() != null ? cal.getFileName() : "");
        dto.put("contentType", cal.getContentType() != null ? cal.getContentType() : "");
        dto.put("hasFile", cal.getFileData() != null && cal.getFileData().length > 0);
        dto.put("active", cal.isActive());
        dto.put("uploadedBy", cal.getUploadedBy() != null ? cal.getUploadedBy() : "");
        dto.put("createdAt", cal.getCreatedAt() != null ? cal.getCreatedAt().toString() : "");
        dto.put("updatedAt", cal.getUpdatedAt() != null ? cal.getUpdatedAt().toString() : "");
        return dto;
    }

    private static boolean matchesHolidayDateRange(LocalDate target, Map<String, Object> entry) {
        LocalDate start = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
        if (start == null) return false;
        LocalDate end = parseFlexibleIsoDate(entry.get("endDate") != null ? String.valueOf(entry.get("endDate")) : null);
        if (end == null || end.isBefore(start)) end = start;
        return !target.isBefore(start) && !target.isAfter(end);
    }

    private List<Map<String, Object>> parseHolidaysList(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            List<Map<String, Object>> parsed = objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {});
            return parsed != null ? parsed : new ArrayList<>();
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private List<Map<String, Object>> parseHolidaysObject(Object raw) {
        if (raw == null) return new ArrayList<>();
        if (raw instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    m.forEach((k, v) -> copy.put(String.valueOf(k), v));
                    out.add(copy);
                }
            }
            return out;
        }
        return parseHolidaysList(String.valueOf(raw));
    }

    private static List<Map<String, Object>> normalizeHolidayEntries(List<Map<String, Object>> input) {
        if (input == null) return new ArrayList<>();
        Map<String, Map<String, Object>> dedup = new LinkedHashMap<>();
        for (Map<String, Object> raw : input) {
            if (raw == null) continue;
            LocalDate start = parseFlexibleIsoDate(raw.get("date") != null ? String.valueOf(raw.get("date")) : null);
            if (start == null) continue;
            LocalDate end = parseFlexibleIsoDate(raw.get("endDate") != null ? String.valueOf(raw.get("endDate")) : null);
            if (end == null || end.isBefore(start)) end = start;
            String label = raw.get("label") != null ? String.valueOf(raw.get("label")).trim() : "Holiday";
            if (label.isEmpty()) label = "Holiday";
            String type = raw.get("type") != null ? String.valueOf(raw.get("type")).trim().toUpperCase(Locale.ENGLISH) : "HOLIDAY";
            if (!"WORKING".equals(type) && !"YEAR_START".equals(type)) type = "HOLIDAY";

            List<Integer> years = normalizeYearsList(raw.get("years"));

            Map<String, Object> clean = new LinkedHashMap<>();
            clean.put("date", start.toString());
            clean.put("endDate", end.toString());
            clean.put("label", label);
            clean.put("type", type);
            if (!years.isEmpty()) {
                clean.put("years", years);
            }
            String key = start + "__" + end + "__" + type + "__" + years;
            Map<String, Object> prev = dedup.get(key);
            if (prev != null) {
                String prevLabel = String.valueOf(prev.get("label"));
                if (isMachinePlaceholderLabel(label) && !isMachinePlaceholderLabel(prevLabel)) {
                    continue;
                }
                if (isGenericHolidayLabel(label) && (!isGenericHolidayLabel(prevLabel) || !isMachinePlaceholderLabel(prevLabel))) {
                    continue;
                }
            }
            dedup.put(key, clean);
        }
        List<Map<String, Object>> merged = new ArrayList<>(dedup.values());
        // Drop generic/placeholder matrix entries already covered by any specific or multi-day same-type holiday entry
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> item : merged) {
            String itemType = String.valueOf(item.get("type"));
            String itemLabel = String.valueOf(item.get("label"));
            String itemDateStr = String.valueOf(item.get("date"));
            String itemEndStr = String.valueOf(item.get("endDate"));
            boolean singleDayGeneric = "HOLIDAY".equals(itemType)
                    && itemDateStr.equals(itemEndStr)
                    && !item.containsKey("years")
                    && isGenericHolidayLabel(itemLabel);
            boolean placeholderRange = "HOLIDAY".equals(itemType)
                    && !itemDateStr.equals(itemEndStr)
                    && !item.containsKey("years")
                    && isMachinePlaceholderLabel(itemLabel);
            if (singleDayGeneric || placeholderRange) {
                LocalDate dtStart = LocalDate.parse(itemDateStr);
                LocalDate dtEnd = LocalDate.parse(itemEndStr);
                boolean covered = false;
                for (Map<String, Object> other : merged) {
                    if (other == item || !"HOLIDAY".equals(other.get("type"))) continue;
                    LocalDate os = LocalDate.parse(String.valueOf(other.get("date")));
                    LocalDate oe = LocalDate.parse(String.valueOf(other.get("endDate")));
                    String otherLabel = String.valueOf(other.get("label"));
                    if (placeholderRange) {
                        if (!isMachinePlaceholderLabel(otherLabel) && !dtStart.isBefore(os) && !dtEnd.isAfter(oe)) {
                            covered = true;
                            break;
                        }
                    } else {
                        boolean otherRangeOrSpecific = !os.equals(oe) || !isGenericHolidayLabel(otherLabel);
                        if (otherRangeOrSpecific && !dtStart.isBefore(os) && !dtStart.isAfter(oe)) {
                            covered = true;
                            break;
                        }
                    }
                }
                if (covered) continue;
            }
            out.add(item);
        }
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("date"))));
        return out;
    }

    private static boolean isMachinePlaceholderLabel(String label) {
        if (label == null || label.isBlank()) return true;
        String low = label.trim().toLowerCase(Locale.ENGLISH);
        return "declared holiday".equals(low)
                || "declared holiday / leave".equals(low)
                || "academic calendar holiday".equals(low)
                || "vacation / declared holiday".equals(low);
    }

    private static boolean isGenericHolidayLabel(String label) {
        if (isMachinePlaceholderLabel(label)) return true;
        return "holiday".equals(label.trim().toLowerCase(Locale.ENGLISH));
    }

    private static String extractPdfTextSafely(byte[] pdfBytes) {
        try (PDDocument doc = PDDocument.load(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String txt = stripper.getText(doc);
            return txt != null ? txt : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String extractLineContext(String text, int startIdx, int endIdx) {
        if (text == null || text.isEmpty()) return "";
        int lineStart = text.lastIndexOf('\n', Math.max(0, startIdx - 1));
        lineStart = lineStart < 0 ? 0 : lineStart + 1;
        int lineEnd = text.indexOf('\n', Math.min(text.length(), endIdx));
        lineEnd = lineEnd < 0 ? text.length() : lineEnd;
        String currentLine = text.substring(lineStart, lineEnd).trim();
        if (currentLine.length() >= 25 && !extractYearsFromContextStatic(currentLine).isEmpty()) {
            return currentLine;
        }
        // Only include the immediate preceding line if current line lacks keyword or year context
        int prevLineStart = lineStart > 1 ? text.lastIndexOf('\n', lineStart - 2) : -1;
        prevLineStart = prevLineStart < 0 ? 0 : prevLineStart + 1;
        String prevLine = lineStart > 0 ? text.substring(prevLineStart, lineStart).trim() : "";
        return prevLine.isEmpty() ? currentLine : (prevLine + " " + currentLine);
    }

    private static List<Integer> extractYearsFromContextStatic(String context) {
        if (context == null || context.isBlank()) return List.of();
        String low = context.toLowerCase(Locale.ENGLISH);
        if (low.contains("all year") || low.contains("all ug") || low.contains("for students")) return List.of();
        TreeSet<Integer> yrs = new TreeSet<>();
        if (Pattern.compile("\\b(?:i|1st|first)\\s*(?:years?|yrs?)\\b").matcher(low).find()) {
            yrs.add(1);
        }
        if (Pattern.compile("\\b(?:ii|2nd|second)\\s*(?:years?|yrs?|semester\\s*(?:iii|iv|3|4))\\b|\\bfor\\s+(?:ii|2nd|second)\\s*(?:years?|yrs?)?\\b").matcher(low).find()) {
            yrs.add(2);
        }
        if (Pattern.compile("\\b(?:iii|3rd|third)\\s*(?:years?|yrs?|semester\\s*(?:v|vi|5|6))\\b").matcher(low).find()) {
            yrs.add(3);
        }
        if (Pattern.compile("\\b(?:iv|4th|fourth|final)\\s*(?:years?|yrs?|semester\\s*(?:vii|viii|7|8))\\b").matcher(low).find()) {
            yrs.add(4);
        }
        if (yrs.isEmpty()) {
            if (Pattern.compile("\\bsem(?:ester)?\\s*(?:i|ii|1|2)\\b").matcher(low).find()) yrs.add(1);
            if (Pattern.compile("\\bsem(?:ester)?\\s*(?:iii|iv|3|4)\\b").matcher(low).find()) yrs.add(2);
            if (Pattern.compile("\\bsem(?:ester)?\\s*(?:v|vi|5|6)\\b").matcher(low).find()) yrs.add(3);
            if (Pattern.compile("\\bsem(?:ester)?\\s*(?:vii|viii|7|8)\\b").matcher(low).find()) yrs.add(4);
        }
        return new ArrayList<>(yrs);
    }

    @Transactional(rollbackFor = Exception.class)
    public Optional<AcademicCalendar> reextractFromStoredFile(Long id, String clientExtractedText) throws Exception {
        return reextractFromStoredFile(id, clientExtractedText, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Optional<AcademicCalendar> reextractFromStoredFile(Long id, String clientExtractedText, String cellAnnotationsJson) throws Exception {
        AcademicCalendar cal = calendarRepository.findById(id).orElse(null);
        if (cal == null) return Optional.empty();
        StringBuilder sb = new StringBuilder();
        if (cal.getFileData() != null && cal.getFileData().length > 0 && "application/pdf".equalsIgnoreCase(cal.getContentType())) {
            String pdfTxt = extractPdfTextSafely(cal.getFileData());
            if (!pdfTxt.isBlank()) sb.append(pdfTxt).append('\n');
        }
        if (clientExtractedText != null && !clientExtractedText.isBlank()) {
            sb.append(clientExtractedText.trim()).append('\n');
        }
        String text = sb.toString().trim();
        List<Map<String, Object>> existingList = parseHolidaysList(cal.getHolidaysJson());
        List<Map<String, Object>> merged = new ArrayList<>();
        boolean hasCellAnnotations = cellAnnotationsJson != null && !cellAnnotationsJson.isBlank();
        List<Map<String, Object>> parsedCellAnnotations = hasCellAnnotations ? parseCellAnnotations(cellAnnotationsJson) : List.of();
        // When fresh per-cell OCR annotations are provided, replace prior extracted entries cleanly while keeping manual WORKING overrides
        for (Map<String, Object> old : existingList) {
            if (hasCellAnnotations) {
                if ("WORKING".equalsIgnoreCase(String.valueOf(old.getOrDefault("type", "")))) {
                    String oldLbl = String.valueOf(old.getOrDefault("label", "")).toLowerCase(Locale.ENGLISH);
                    String oldDate = String.valueOf(old.getOrDefault("date", ""));
                    boolean isManualAdminOverride = oldLbl.contains("cancel") || oldLbl.contains("compensated") || oldLbl.contains("working day");
                    boolean replacedByFreshAnnotation = parsedCellAnnotations.stream()
                            .anyMatch(ann -> oldDate.equals(String.valueOf(ann.get("date"))));
                    if (isManualAdminOverride || !replacedByFreshAnnotation) {
                        merged.add(old);
                    }
                }
            } else if (!isGenericHolidayLabel(String.valueOf(old.getOrDefault("label", "")))) {
                merged.add(old);
            }
        }
        if (hasCellAnnotations) {
            merged.addAll(parsedCellAnnotations);
        }
        if (text.isEmpty() && (cellAnnotationsJson == null || cellAnnotationsJson.isBlank())
                && cal.getFileData() != null && cal.getFileData().length > 0
                && geminiApiKey != null && !geminiApiKey.isBlank()) {
            Map<String, Object> aiMeta = extractMetadataViaGemini(cal.getFileData(), cal.getContentType());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> aiHolidays = (List<Map<String, Object>>) aiMeta.get("holidays");
            if (aiHolidays != null && !aiHolidays.isEmpty()) merged.addAll(aiHolidays);
            if (cal.getStartDate() == null && aiMeta.get("startDate") != null) {
                cal.setStartDate(parseFlexibleIsoDate(String.valueOf(aiMeta.get("startDate"))));
            }
            if (cal.getEndDate() == null && aiMeta.get("endDate") != null) {
                cal.setEndDate(parseFlexibleIsoDate(String.valueOf(aiMeta.get("endDate"))));
            }
        }
        Map<String, Object> meta = extractMetadataFromText(text);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> extracted = (List<Map<String, Object>>) meta.get("holidays");
        if (extracted != null) merged.addAll(extracted);
        LocalDate matrixStart = null;
        LocalDate matrixEnd = null;
        if (cal.getFileData() != null && cal.getFileData().length > 0) {
            Map<String, Object> matrixMeta = ScannedCalendarMatrixExtractor.extractMatrixSummary(
                    cal.getFileData(),
                    cal.getContentType(),
                    cal.getStartDate() != null ? cal.getStartDate() : (LocalDate) meta.get("startDate"),
                    cal.getAcademicYear(),
                    cal.getSemesterType());
            matrixStart = parseFlexibleIsoDate(matrixMeta.get("matrixStartDate") != null ? String.valueOf(matrixMeta.get("matrixStartDate")) : null);
            matrixEnd = parseFlexibleIsoDate(matrixMeta.get("matrixEndDate") != null ? String.valueOf(matrixMeta.get("matrixEndDate")) : null);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> matrixHolidays = (List<Map<String, Object>>) matrixMeta.get("holidays");
            if (matrixHolidays != null && !matrixHolidays.isEmpty()) merged.addAll(matrixHolidays);
        }
        cal.setHolidaysJson(objectMapper.writeValueAsString(normalizeHolidayEntries(merged)));
        if (matrixStart != null && (cal.getStartDate() == null || matrixStart.isBefore(cal.getStartDate()))) {
            cal.setStartDate(matrixStart);
        } else if (cal.getStartDate() == null && meta.get("startDate") instanceof LocalDate sd) {
            cal.setStartDate(sd);
        }
        if (matrixEnd != null && (cal.getEndDate() == null || matrixEnd.isAfter(cal.getEndDate()))) {
            cal.setEndDate(matrixEnd);
        } else if (cal.getEndDate() == null && meta.get("endDate") instanceof LocalDate ed) {
            cal.setEndDate(ed);
        }
        cal.setUpdatedAt(LocalDateTime.now());
        return Optional.of(calendarRepository.save(cal));
    }

    private List<Map<String, Object>> parseCellAnnotations(String cellAnnotationsJson) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (cellAnnotationsJson == null || cellAnnotationsJson.isBlank()) return out;
        try {
            List<Map<String, Object>> items = objectMapper.readValue(
                    cellAnnotationsJson, new TypeReference<List<Map<String, Object>>>() {});
            if (items == null) return out;
            for (Map<String, Object> item : items) {
                if (item == null) continue;
                String kind = String.valueOf(item.getOrDefault("kind", "")).trim().toUpperCase(Locale.ENGLISH);
                LocalDate start = parseFlexibleIsoDate(item.get("date") != null ? String.valueOf(item.get("date")) : null);
                if (start == null) continue;
                LocalDate end = parseFlexibleIsoDate(item.get("endDate") != null ? String.valueOf(item.get("endDate")) : null);
                if (end == null || end.isBefore(start)) end = start;
                String text = cleanOcrCellText(item.get("text") != null ? String.valueOf(item.get("text")) : "");
                if (text.isBlank()) continue;

                if ("HOLIDAY".equals(kind)) {
                    String finalHolLabel = repairCalendarHolidayLabel(text, start);
                    Map<String, Object> h = new LinkedHashMap<>();
                    h.put("date", start.toString());
                    h.put("endDate", end.toString());
                    h.put("label", finalHolLabel);
                    h.put("type", "HOLIDAY");
                    List<Integer> yrs = extractYearsFromContextStatic(finalHolLabel);
                    if (!yrs.isEmpty()) h.put("years", yrs);
                    out.add(h);
                } else if ("VACATION".equals(kind)) {
                    LocalDate vs = start;
                    LocalDate ve = end;
                    Matcher rm = DMY_RANGE_PATTERN.matcher(text);
                    String cleanLabel = text;
                    if (rm.find()) {
                        LocalDate d1 = parseFlexibleIsoDate(rm.group(1));
                        LocalDate d2 = parseFlexibleIsoDate(rm.group(2));
                        if (d1 != null && d2 != null && !d2.isBefore(d1)) {
                            vs = d1;
                            ve = d2;
                        }
                        cleanLabel = text.substring(0, rm.start()).replaceAll("(?i)\\s*from\\s*$", "").trim();
                    } else {
                        cleanLabel = text.replaceAll("(?i)\\s*\\bfrom\\b\\s+\\d[\\d./\\-\\s]*(?:\\bto\\b.*)?$", "").trim();
                    }
                    cleanLabel = repairCalendarHolidayLabel(cleanLabel, vs);
                    if (looksGarbledOcr(cleanLabel)) {
                        cleanLabel = "Winter / Declared Vacation";
                    }
                    Map<String, Object> h = new LinkedHashMap<>();
                    h.put("date", vs.toString());
                    h.put("endDate", ve.toString());
                    h.put("label", cleanLabel);
                    h.put("type", "HOLIDAY");
                    List<Integer> yrs = extractYearsFromContextStatic(text + " " + cleanLabel);
                    if (!yrs.isEmpty()) h.put("years", yrs);
                    out.add(h);
                } else if ("YELLOW".equals(kind)) {
                    String low = text.toLowerCase(Locale.ENGLISH);
                    boolean isCommencement = Pattern.compile("\\b(commencement|reopen\\w*)\\b").matcher(low).find()
                            && Pattern.compile("\\b(class(?:es)?|yr|yrs|year|years)\\b").matcher(low).find()
                            && !Pattern.compile("\\b(exam|practical|theory|odd\\s*sem|even\\s*sem|next\\s*sem)\\b").matcher(low).find();
                    if (isCommencement) {
                        List<Integer> yrs = extractYearsFromContextStatic(text);
                        if (!yrs.isEmpty()) {
                            Map<String, Object> ys = new LinkedHashMap<>();
                            ys.put("date", start.toString());
                            ys.put("endDate", start.toString());
                            ys.put("label", text);
                            ys.put("type", "YEAR_START");
                            ys.put("years", yrs);
                            out.add(ys);
                        }
                    } else if (start.getDayOfWeek() == DayOfWeek.SATURDAY) {
                        int wom = ((start.getDayOfMonth() - 1) / 7) + 1;
                        boolean isWorkEvent = !low.contains("holiday") && !low.contains("leave") && !low.contains("vacation")
                                && (low.contains("parent") || low.contains("meeting") || low.contains("review")
                                    || low.contains("working") || low.contains("compensated") || low.contains("day order"));
                        if (isWorkEvent && (wom == 1 || wom == 3 || low.contains("working") || low.contains("compensated"))) {
                            Map<String, Object> wk = new LinkedHashMap<>();
                            wk.put("date", start.toString());
                            wk.put("endDate", start.toString());
                            wk.put("label", text);
                            wk.put("type", "WORKING");
                            List<Integer> yrs = extractYearsFromContextStatic(text);
                            if (!yrs.isEmpty()) wk.put("years", yrs);
                            out.add(wk);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall back to visual grid extraction
        }
        return out;
    }

    private static final List<String> CALENDAR_OCR_VOCAB = List.of(
            "Saturday", "Holiday", "Vacation", "Winter", "Summer", "Students", "Staffs",
            "New", "Year", "Day", "Sat", "Telugu", "Tamil", "Ambedkar", "Birthday", "Jayanti",
            "Christmas", "Pongal", "Bhogi", "Bogi", "Thiruvalluvar", "Uzhavar", "Thirunal", "Poosam",
            "Republic", "Independence", "Ramzan", "Good", "Friday", "Thai", "May",
            "Mahaveer", "Jayanthi", "Bakrid", "Muharram", "Pooja", "Ayudha", "Saraswathi",
            "Vijayadashami", "Deepavali", "Diwali", "Onam", "Easter", "Ganesh", "Chaturthi",
            "Ugadi", "Sankranti", "Shivaratri", "Holi", "Dussehra",
            "Commencement", "Reopening", "Classes", "Parents", "Meeting", "Project", "Review", "Working", "Leave"
    );

    private static String cleanOcrCellText(String raw) {
        if (raw == null) return "";
        String s = raw.replace('\r', ' ').replace('\n', ' ')
                .replaceAll("['‘’|_~`«»]+", " ")
                .replaceAll("(?<=[a-z])(?=[A-Z])", " ")
                .replaceAll("\\s+", " ")
                .trim();
        s = s.replaceAll("\\b(?:ll|11|Il)\\s+(Yrs?|Years?)\\b", "II $1")
                .replaceAll("\\b(?:lll|111|IIIl|11L|11I|l1I)\\s*(Yrs?|Years?)\\b", "III $1")
                .replaceAll("\\blV\\s+(Yrs?|Years?)\\b", "IV $1")
                .replaceAll("(?i)^(?:0|6)\\s+(?=(?:I|II|III|IV|S[au][tl]|Holiday))", "")
                .replaceAll("(?i)\\bNew\\s+Y(?:[aeu]{1,2}r|er)\\b", "New Year")
                .replaceAll("(?i)\\bNE\\s+Yen\\b", "New Year")
                .replaceAll("(?i)\\bRepublic\\s+Bay\\b", "Republic Day")
                .replaceAll("(?i)\\b((?:Thiru|Tiru)valluvar|Republic|Uzhavar)\\s+(?:Diy|Biy|Oiy)\\b", "$1 Day")
                .replaceAll("(?i)\\b(?:Diy|Biy|Oiy)\\b(?=\\s+Holiday\\b)", "Day")
                .replaceAll("(?i)\\b(?:[il1]i?st|Thal|Tbai|lhai)\\s+Poosam\\b", "Thai Poosam")
                .replaceAll("(?i)\\bF\\s+n\\s+In\\s+u\\s+i\\)?\\s*Fok\\b", "Pongal")
                .replaceAll("(?i)\\bl\\s+it\\s+y\\b", "Holiday")
                .replaceAll("(?i)\\bHr\\s+srud[eé]nt[ys]\\b", "for students")
                .replaceAll("(?i)\\b(?:[A-Z]{0,2}\\s*)?Tarik\\s+New\\b", "Tamil New")
                .replaceAll("(?i)\\bVeatittolidny\\b", "Year Holiday")
                .replaceAll("(?i)\\bCie\\s+beidny\\b", "Good Friday")
                .replaceAll("(?i)\\bKitmaim\\b", "Ramzan");

        StringBuilder rebuilt = new StringBuilder();
        for (String tok : s.split("\\s+")) {
            if (tok.isEmpty()) continue;
            if (rebuilt.length() > 0) rebuilt.append(' ');
            rebuilt.append(repairOcrWordToken(tok));
        }
        return rebuilt.toString()
                .replaceAll("(?i)\\bNew\\s+Holiday\\b", "New Year Holiday")
                .replaceAll("^[^A-Za-z0-9(]+|[^A-Za-z0-9).*]+$", "")
                .replaceAll("\\.$", "")
                .trim();
    }

    private static String repairOcrWordToken(String tok) {
        Matcher m = Pattern.compile("^([^A-Za-z]*)([A-Za-z]{4,})([^A-Za-z]*)$").matcher(tok);
        if (!m.matches()) return tok;
        String lead = m.group(1);
        String word = m.group(2);
        String trail = m.group(3);
        String low = word.toLowerCase(Locale.ENGLISH);

        if (low.matches("(?:h[ou][lti][il1]{1,2}[td]{0,2}[aeiuo]{1,2}y|hol[ie]y|flotit[ao]y|lolid[iy]{1,2}|hol[il]?[iy]|holly|holida[y]?|hatiuiy|hatidiy|veatittolidny|traflun[yv])")) {
            return (lead.equals("(") ? "" : lead) + "Holiday" + trail;
        }
        if (low.matches("b[uo](?:p|g|pg)i|bogi")) {
            return lead + "Bogi" + trail;
        }
        if (low.matches("[nsz][auo][lt][auo]?[rn]?[dt][oaue]y|sutwrtny")) {
            return lead + "Saturday" + trail;
        }
        if (low.matches("y[aeu]{1,2}r")) {
            return lead + "Year" + trail;
        }
        int maxDist = word.length() >= 7 ? 2 : (word.length() >= 4 ? 1 : 0);
        if (maxDist == 0) return tok;
        for (String vocab : CALENDAR_OCR_VOCAB) {
            if (vocab.equalsIgnoreCase(word)) return lead + vocab + trail;
        }
        String best = null;
        int bestDist = Integer.MAX_VALUE;
        boolean tied = false;
        for (String vocab : CALENDAR_OCR_VOCAB) {
            if (Math.abs(vocab.length() - word.length()) > maxDist) continue;
            int d = levenshteinDistance(low, vocab.toLowerCase(Locale.ENGLISH));
            if (d <= maxDist) {
                if (d < bestDist) {
                    bestDist = d;
                    best = vocab;
                    tied = false;
                } else if (d == bestDist) {
                    tied = true;
                }
            }
        }
        if (best != null && !tied) {
            return ((lead.equals("(") || lead.equals("[")) && trail.isEmpty() ? "" : lead) + best + trail;
        }
        return tok;
    }

    private static String repairCalendarHolidayLabel(String label, LocalDate date) {
        String s = label == null ? "" : label.trim().replaceAll("\\.$", "").trim();
        if (date != null && date.getDayOfWeek() == DayOfWeek.SATURDAY) {
            String low = s.toLowerCase(Locale.ENGLISH);
            if (low.matches(".*\\bsaturday\\b.*\\bholiday\\b.*") || low.matches("^[a-z]{5,10}y,?\\s+(?:holiday|holly|lolidiy|flotitay|hatiuiy).*")) {
                boolean forStudents = low.contains("student");
                return forStudents ? "Saturday Holiday (for students)" : "Saturday Holiday";
            }
        }
        if (s.matches("(?i)^new\\s+y(?:[aeu]{1,2}r|er)\\s+flotitay$")) return "New Year Holiday";
        if (s.matches("(?i)^(?:[1il]\\s+)?halt\\s*l?$")) return "Holiday";
        return s.isEmpty() ? "Declared Holiday" : s;
    }

    private static boolean looksGarbledOcr(String text) {
        if (text == null || text.isBlank()) return true;
        int recognized = 0;
        for (String w : text.split("\\s+")) {
            String clean = w.replaceAll("[^A-Za-z]", "");
            if (clean.length() < 3) continue;
            for (String v : CALENDAR_OCR_VOCAB) {
                if (v.equalsIgnoreCase(clean)) {
                    recognized++;
                    break;
                }
            }
        }
        if (recognized > 0) return false;
        int upperRun = 0;
        for (char ch : text.toCharArray()) {
            if (Character.isUpperCase(ch) || Character.isDigit(ch)) upperRun++;
        }
        return text.length() < 4 || ((double) upperRun / text.length() > 0.65);
    }

    private static int levenshteinDistance(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= b.length(); j++) dp[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
            }
        }
        return dp[a.length()][b.length()];
    }

    Map<String, Object> extractMetadataFromText(String text) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> holidays = new ArrayList<>();
        if (text == null || text.isBlank()) {
            out.put("holidays", holidays);
            return out;
        }

        Matcher ym = YEAR_PAIR_PATTERN.matcher(text);
        if (ym.find()) {
            out.put("academicYear", ym.group(1) + "-" + ym.group(2));
        }
        if (text.toUpperCase(Locale.ENGLISH).contains("ODD SEMESTER")) {
            out.put("semesterType", "ODD");
        } else if (text.toUpperCase(Locale.ENGLISH).contains("EVEN SEMESTER")) {
            out.put("semesterType", "EVEN");
        }

        List<LocalDate> discoveredBounds = new ArrayList<>();
        Matcher mym = MONTH_YEAR_PATTERN.matcher(text);
        while (mym.find()) {
            try {
                Month month = Month.valueOf(mym.group(1).toUpperCase(Locale.ENGLISH));
                int year = Integer.parseInt(mym.group(2));
                discoveredBounds.add(LocalDate.of(year, month, 1));
            } catch (Exception ignored) { /* ignored */ }
        }
        if (!discoveredBounds.isEmpty()) {
            discoveredBounds.sort(LocalDate::compareTo);
            out.put("startDate", discoveredBounds.get(0));
            LocalDate lastMonth = discoveredBounds.get(discoveredBounds.size() - 1);
            out.put("endDate", lastMonth.withDayOfMonth(lastMonth.lengthOfMonth()));
        }

        // Extract explicit vacation/holiday ranges line-by-line (never bleeding years across unrelated rows)
        Matcher rm = DMY_RANGE_PATTERN.matcher(text);
        while (rm.find()) {
            LocalDate d1 = parseFlexibleIsoDate(rm.group(1));
            LocalDate d2 = parseFlexibleIsoDate(rm.group(2));
            if (d1 != null && d2 != null && !d2.isBefore(d1)) {
                String ctxRaw = extractLineContext(text, rm.start(), rm.end());
                String ctx = ctxRaw.toLowerCase(Locale.ENGLISH);
                boolean isHolCtx = ctx.contains("vacation") || ctx.contains("holiday") || ctx.contains("leave")
                        || ctx.contains("winter") || ctx.contains("summer") || ctx.contains("christmas")
                        || ctx.contains("pongal") || ctx.contains("pooja") || ctx.contains("break")
                        || ctx.contains("reopen") || ctx.contains("closed") || ctx.contains("working");
                if (isHolCtx) {
                    boolean isWorkOverride = ctx.contains("leave cancel") || ctx.contains("holiday cancel")
                            || ctx.contains("compensated working") || ctx.contains("working saturday")
                            || ctx.contains("declared working");
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("date", d1.toString());
                    entry.put("endDate", d2.toString());
                    String label = ctx.contains("winter")
                            ? "Winter Holidays"
                            : (ctx.contains("summer")
                                ? "Summer Vacation"
                                : (ctx.contains("pooja") ? "Pooja Holidays"
                                    : (ctx.contains("pongal") ? "Pongal Holidays"
                                        : (isWorkOverride ? "Compensated Working Day" : "Declared Holiday / Leave"))));
                    List<Integer> yrs = extractYearsFromContextStatic(ctxRaw);
                    entry.put("label", label);
                    entry.put("type", isWorkOverride ? "WORKING" : "HOLIDAY");
                    if (!yrs.isEmpty()) entry.put("years", yrs);
                    holidays.add(entry);
                }
            }
        }

        // Extract explicit single-date festival / pooja / vacation / working override lines
        Pattern singleDatePat = Pattern.compile(
                "\\b(\\d{1,2}[./-]\\d{1,2}[./-]20\\d{2}|\\d{1,2}[./-]\\d{1,2}[./-]\\d{2}|\\d{1,2}(?:st|nd|rd|th)?\\s+[A-Za-z]{3,9}\\.?\\s+20\\d{2}|[A-Za-z]{3,9}\\.?\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+20\\d{2})\\b",
                Pattern.CASE_INSENSITIVE);
        Pattern holidayKeywords = Pattern.compile(
                "(?i)\\b(holiday|holidays|vacation|leave|christmas|pongal|bhogi|thiruvalluvar|uzhavar|thai\\s*poosam|republic\\s*day|good\\s*friday|ramzan|bakrid|muharram|may\\s*day|pooja|ayudha|saraswathi|vijayadashami|diwali|deepavali|independence\\s*day|gandhi|new\\s*year|tamil\\s*new\\s*year|mahaveer|easter|onam|working\\s*saturday|compensated\\s*working|leave\\s*cancel\\w*)\\b");
        for (String line : text.split("\\r?\\n")) {
            String trimmedLine = line.trim();
            if (trimmedLine.isEmpty()) continue;
            if (holidayKeywords.matcher(trimmedLine).find()) {
                if (DMY_RANGE_PATTERN.matcher(trimmedLine).find()) continue;
                Matcher sm = singleDatePat.matcher(trimmedLine);
                String baseLabel = trimmedLine.replaceAll(singleDatePat.pattern(), "").replaceAll("^[-–:\\s]+|[-–:\\s]+$", "").trim();
                if (baseLabel.isEmpty()) baseLabel = "Declared Holiday";
                String lowLine = trimmedLine.toLowerCase(Locale.ENGLISH);
                boolean isWorkLine = lowLine.contains("leave cancel") || lowLine.contains("holiday cancel")
                        || lowLine.contains("compensated working") || lowLine.contains("working saturday");
                List<Integer> yrs = extractYearsFromContextStatic(trimmedLine);
                while (sm.find()) {
                    LocalDate d = parseFlexibleIsoDate(sm.group(1));
                    if (d != null) {
                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("date", d.toString());
                        entry.put("endDate", d.toString());
                        entry.put("label", baseLabel);
                        entry.put("type", isWorkLine ? "WORKING" : "HOLIDAY");
                        if (!yrs.isEmpty()) entry.put("years", yrs);
                        holidays.add(entry);
                    }
                }
            }
        }

        out.put("holidays", holidays);
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractMetadataViaGemini(byte[] fileBytes, String contentType) {
        Map<String, Object> fallback = new LinkedHashMap<>();
        try {
            org.springframework.http.client.SimpleClientHttpRequestFactory reqFactory =
                    new org.springframework.http.client.SimpleClientHttpRequestFactory();
            reqFactory.setConnectTimeout(15000);
            reqFactory.setReadTimeout(30000);
            RestTemplate rt = new RestTemplate(reqFactory);
            String safeMime = (contentType != null && !contentType.isBlank()) ? contentType : "application/pdf";
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent";
            String prompt = "Extract this college Academic Calendar JSON ONLY (no markdown). Fields: "
                    + "academicYear (e.g. '2026-2027'), semesterType ('EVEN' or 'ODD'), "
                    + "startDate ('YYYY-MM-DD'), endDate ('YYYY-MM-DD'), "
                    + "holidays (array of {date:'YYYY-MM-DD', endDate:'YYYY-MM-DD', label:string, type:'HOLIDAY'|'WORKING', years:number[]}). "
                    + "If a holiday/leave applies to specific year(s) like II Year / 2nd Year, set years:[2] (empty [] for all years). "
                    + "Include all festival holidays, pooja holidays, Christmas, Pongal, Republic Day, Good Friday, Tamil New Year, Bakrid, Muharram, May Day, vacations, and any Saturday Holiday or Compensated Working Saturday.";
            Map<String, Object> inlineData = Map.of(
                    "mime_type", safeMime,
                    "data", Base64.getEncoder().encodeToString(fileBytes)
            );
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of("parts", List.of(
                            Map.of("text", prompt),
                            Map.of("inline_data", inlineData)
                    )))
            );
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", geminiApiKey.trim());
            ResponseEntity<Map<String, Object>> resp = rt.exchange(
                    url,
                    HttpMethod.POST,
                    new HttpEntity<>(body, headers),
                    new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {});
            if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) return fallback;
            List<Map<String, Object>> candidates = (List<Map<String, Object>>) resp.getBody().get("candidates");
            if (candidates == null || candidates.isEmpty()) return fallback;
            Map<String, Object> content = (Map<String, Object>) candidates.get(0).get("content");
            List<Map<String, Object>> parts = content != null ? (List<Map<String, Object>>) content.get("parts") : null;
            if (parts == null || parts.isEmpty() || parts.get(0).get("text") == null) return fallback;
            String rawText = String.valueOf(parts.get(0).get("text")).trim();
            if (rawText.isEmpty() || "null".equalsIgnoreCase(rawText)) return fallback;
            if (rawText.startsWith("```")) {
                rawText = rawText.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "").trim();
            }
            Map<String, Object> parsed = objectMapper.readValue(rawText, new TypeReference<Map<String, Object>>() {});
            return parsed != null ? parsed : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static LocalDate parseFlexibleIsoDate(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw.trim())) return null;
        String clean = raw.trim();
        try {
            return LocalDate.parse(clean);
        } catch (DateTimeParseException ignored) {
            LocalDate dmy = parseDmyDate(clean);
            if (dmy != null) return dmy;
            return parseMonthNameDate(clean);
        }
    }

    private static LocalDate parseDmyDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String normalized = raw.trim().replace('/', '.').replace('-', '.');
        for (DateTimeFormatter f : List.of(
                DateTimeFormatter.ofPattern("d.M.yyyy"),
                DateTimeFormatter.ofPattern("dd.MM.yyyy"),
                DateTimeFormatter.ofPattern("d.M.yy"),
                DateTimeFormatter.ofPattern("dd.MM.yy"))) {
            try {
                return LocalDate.parse(normalized, f);
            } catch (DateTimeParseException ignored) { /* ignored */ }
        }
        return null;
    }

    private static LocalDate parseMonthNameDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim().replaceAll("(\\d)(st|nd|rd|th)\\b", "$1").replace(".", "").replace(",", " ").replaceAll("\\s+", " ");
        Matcher dmy = Pattern.compile("^(\\d{1,2})\\s+([A-Za-z]+)\\s+(20\\d{2})$").matcher(clean);
        if (dmy.find()) {
            Integer m = MONTH_NAME_MAP.get(dmy.group(2).toLowerCase(Locale.ENGLISH));
            if (m != null) {
                try {
                    return LocalDate.of(Integer.parseInt(dmy.group(3)), m, Integer.parseInt(dmy.group(1)));
                } catch (Exception ignored) { /* ignored */ }
            }
        }
        Matcher mdy = Pattern.compile("^([A-Za-z]+)\\s+(\\d{1,2})\\s+(20\\d{2})$").matcher(clean);
        if (mdy.find()) {
            Integer m = MONTH_NAME_MAP.get(mdy.group(1).toLowerCase(Locale.ENGLISH));
            if (m != null) {
                try {
                    return LocalDate.of(Integer.parseInt(mdy.group(3)), m, Integer.parseInt(mdy.group(2)));
                } catch (Exception ignored) { /* ignored */ }
            }
        }
        return null;
    }
}
