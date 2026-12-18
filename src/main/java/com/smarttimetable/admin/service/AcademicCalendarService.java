package com.smarttimetable.admin.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttimetable.admin.entity.AcademicCalendar;
import com.smarttimetable.admin.repository.AcademicCalendarRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AcademicCalendarService {

    @Autowired
    private AcademicCalendarRepository calendarRepository;

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Pattern YEAR_PAIR_PATTERN = Pattern.compile("\\b(20\\d{2})\\s*[-–/]\\s*(20\\d{2})\\b");
    private static final Pattern DMY_RANGE_PATTERN = Pattern.compile(
            "(\\d{1,2}[./-]\\d{1,2}[./-]20\\d{2})\\s+(?:to|[-–])\\s+(\\d{1,2}[./-]\\d{1,2}[./-]20\\d{2})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MONTH_YEAR_PATTERN = Pattern.compile(
            "\\b(January|February|March|April|May|June|July|August|September|October|November|December)\\s+(20\\d{2})\\b",
            Pattern.CASE_INSENSITIVE);

    public Optional<AcademicCalendar> getActiveCalendar() {
        return calendarRepository.findFirstByActiveTrueOrderByUpdatedAtDesc();
    }

    public List<AcademicCalendar> listCalendars() {
        return calendarRepository.findAllByOrderByActiveDescUpdatedAtDesc();
    }

    public Optional<AcademicCalendar> getCalendarById(Long id) {
        return calendarRepository.findById(id);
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
        for (AcademicCalendar existing : calendarRepository.findAll()) {
            if (existing.isActive()) {
                existing.setActive(false);
                calendarRepository.save(existing);
            }
        }

        AcademicCalendar cal = new AcademicCalendar();
        String extractedText = "";
        if (fileBytes != null && "application/pdf".equals(contentType)) {
            extractedText = extractPdfTextSafely(fileBytes);
        }

        List<Map<String, Object>> parsedEntries = parseHolidaysList(holidaysJson);
        Map<String, Object> extractedMeta = extractMetadataFromText(extractedText);

        if (parsedEntries.isEmpty() && !extractedText.isBlank()) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> fromPdf = (List<Map<String, Object>>) extractedMeta.get("holidays");
            if (fromPdf != null) parsedEntries.addAll(fromPdf);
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

        LocalDate resolvedStart = startDate != null ? startDate : (LocalDate) extractedMeta.get("startDate");
        LocalDate resolvedEnd = endDate != null ? endDate : (LocalDate) extractedMeta.get("endDate");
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
        if (body.containsKey("firstThirdSatHoliday")) {
            cal.setFirstThirdSatHoliday(Boolean.parseBoolean(String.valueOf(body.get("firstThirdSatHoliday"))));
        }
        if (body.containsKey("allSaturdaysHoliday")) {
            cal.setAllSaturdaysHoliday(Boolean.parseBoolean(String.valueOf(body.get("allSaturdaysHoliday"))));
        }
        if (body.containsKey("sundayHoliday")) {
            cal.setSundayHoliday(Boolean.parseBoolean(String.valueOf(body.get("sundayHoliday"))));
        }
        if (body.containsKey("holidays")) {
            List<Map<String, Object>> normalized = normalizeHolidayEntries(parseHolidaysObject(body.get("holidays")));
            cal.setHolidaysJson(objectMapper.writeValueAsString(normalized));
        }
        if (body.containsKey("active") && Boolean.parseBoolean(String.valueOf(body.get("active")))) {
            for (AcademicCalendar other : calendarRepository.findAll()) {
                if (!id.equals(other.getId()) && other.isActive()) {
                    other.setActive(false);
                    calendarRepository.save(other);
                }
            }
            cal.setActive(true);
        }
        cal.setUpdatedAt(LocalDateTime.now());
        return Optional.of(calendarRepository.save(cal));
    }

    @Transactional
    public Optional<AcademicCalendar> activateCalendar(Long id) {
        AcademicCalendar target = calendarRepository.findById(id).orElse(null);
        if (target == null) return Optional.empty();
        for (AcademicCalendar cal : calendarRepository.findAll()) {
            cal.setActive(id.equals(cal.getId()));
            calendarRepository.save(cal);
        }
        target.setActive(true);
        target.setUpdatedAt(LocalDateTime.now());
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
                calendarRepository.save(next);
            });
        }
        return true;
    }

    public boolean isHolidayDate(LocalDate date) {
        if (date == null) return false;
        Optional<AcademicCalendar> active = getActiveCalendar();
        if (active.isEmpty()) {
            return date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY;
        }
        return !Boolean.TRUE.equals(evaluateWorkingDay(active.get(), date).get("workingDay"));
    }

    public Map<String, Object> evaluateWorkingDay(AcademicCalendar cal, LocalDate date) {
        if (cal == null || date == null) {
            return Map.of("workingDay", true, "reason", "Working Day");
        }
        if (cal.getStartDate() != null && date.isBefore(cal.getStartDate())) {
            return Map.of("workingDay", false, "reason", "Before active semester start (" + cal.getStartDate() + ")");
        }
        if (cal.getEndDate() != null && date.isAfter(cal.getEndDate())) {
            return Map.of("workingDay", false, "reason", "After active semester end (" + cal.getEndDate() + ")");
        }

        List<Map<String, Object>> entries = parseHolidaysList(cal.getHolidaysJson());
        for (Map<String, Object> entry : entries) {
            if (!"WORKING".equalsIgnoreCase(String.valueOf(entry.get("type")))) continue;
            if (matchesHolidayDateRange(date, entry)) {
                String lbl = String.valueOf(entry.getOrDefault("label", "Compensated Working Day"));
                return Map.of("workingDay", true, "reason", lbl.isBlank() ? "Compensated Working Day" : lbl);
            }
        }
        for (Map<String, Object> entry : entries) {
            if ("WORKING".equalsIgnoreCase(String.valueOf(entry.get("type")))) continue;
            if (matchesHolidayDateRange(date, entry)) {
                String lbl = String.valueOf(entry.getOrDefault("label", "Declared Holiday"));
                return Map.of("workingDay", false, "reason", lbl.isBlank() ? "Declared Holiday" : lbl);
            }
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
        dto.put("holidays", parseHolidaysList(cal.getHolidaysJson()));
        dto.put("fileName", cal.getFileName() != null ? cal.getFileName() : "");
        dto.put("contentType", cal.getContentType() != null ? cal.getContentType() : "");
        dto.put("hasFile", cal.getFileData() != null && cal.getFileData().length > 0);
        dto.put("active", cal.isActive());
        dto.put("uploadedBy", cal.getUploadedBy() != null ? cal.getUploadedBy() : "");
        dto.put("createdAt", cal.getCreatedAt() != null ? cal.getCreatedAt().toString() : "");
        dto.put("updatedAt", cal.getUpdatedAt() != null ? cal.getUpdatedAt().toString() : "");
        return dto;
    }

    private boolean matchesHolidayDateRange(LocalDate target, Map<String, Object> entry) {
        LocalDate start = parseFlexibleIsoDate(entry.get("date") != null ? String.valueOf(entry.get("date")) : null);
        if (start == null) return false;
        LocalDate end = parseFlexibleIsoDate(entry.get("endDate") != null ? String.valueOf(entry.get("endDate")) : null);
        if (end == null || end.isBefore(start)) end = start;
        return !target.isBefore(start) && !target.isAfter(end);
    }

    private List<Map<String, Object>> parseHolidaysList(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {});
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

    private List<Map<String, Object>> normalizeHolidayEntries(List<Map<String, Object>> input) {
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
            if (!"WORKING".equals(type)) type = "HOLIDAY";

            Map<String, Object> clean = new LinkedHashMap<>();
            clean.put("date", start.toString());
            clean.put("endDate", end.toString());
            clean.put("label", label);
            clean.put("type", type);
            dedup.put(start + "__" + end + "__" + type, clean);
        }
        List<Map<String, Object>> out = new ArrayList<>(dedup.values());
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("date"))));
        return out;
    }

    private String extractPdfTextSafely(byte[] pdfBytes) {
        try (PDDocument doc = PDDocument.load(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String txt = stripper.getText(doc);
            return txt != null ? txt : "";
        } catch (Exception e) {
            return "";
        }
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
            } catch (Exception ignored) {}
        }
        if (!discoveredBounds.isEmpty()) {
            discoveredBounds.sort(LocalDate::compareTo);
            out.put("startDate", discoveredBounds.get(0));
            LocalDate lastMonth = discoveredBounds.get(discoveredBounds.size() - 1);
            out.put("endDate", lastMonth.withDayOfMonth(lastMonth.lengthOfMonth()));
        }

        // Extract explicit vacation/holiday ranges such as "Winter Vacation ... from 25.12.2026 to 03.01.2027"
        Matcher rm = DMY_RANGE_PATTERN.matcher(text);
        while (rm.find()) {
            LocalDate d1 = parseDmyDate(rm.group(1));
            LocalDate d2 = parseDmyDate(rm.group(2));
            if (d1 != null && d2 != null && !d2.isBefore(d1)) {
                int ctxStart = Math.max(0, rm.start() - 60);
                String ctx = text.substring(ctxStart, rm.end()).toLowerCase(Locale.ENGLISH);
                if (ctx.contains("vacation") || ctx.contains("holiday")) {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("date", d1.toString());
                    entry.put("endDate", d2.toString());
                    entry.put("label", ctx.contains("winter") ? "Winter Vacation" : (ctx.contains("summer") ? "Summer Vacation" : "Vacation / Holiday"));
                    entry.put("type", "HOLIDAY");
                    holidays.add(entry);
                }
            }
        }

        // Extract explicit single-date festival / pooja / vacation holidays (e.g. "25.12.2026 - Christmas Holiday")
        Pattern singleDmyPat = Pattern.compile("\\b(\\d{1,2}[./-]\\d{1,2}[./-]20\\d{2})\\b");
        Pattern holidayKeywords = Pattern.compile(
                "(?i)\\b(holiday|christmas|pongal|bhogi|thiruvalluvar|uzhavar|thai\\s*poosam|republic\\s*day|good\\s*friday|ramzan|bakrid|muharram|may\\s*day|pooja|ayudha|diwali|deepavali|independence\\s*day|gandhi|new\\s*year|tamil\\s*new\\s*year|mahaveer)\\b");
        for (String line : text.split("\\r?\\n")) {
            String trimmedLine = line.trim();
            if (trimmedLine.isEmpty()) continue;
            if (holidayKeywords.matcher(trimmedLine).find()) {
                Matcher sm = singleDmyPat.matcher(trimmedLine);
                String baseLabel = trimmedLine.replaceAll(singleDmyPat.pattern(), "").replaceAll("^[-–:\\s]+|[-–:\\s]+$", "").trim();
                if (baseLabel.isEmpty()) baseLabel = "Declared Holiday";
                while (sm.find()) {
                    LocalDate d = parseDmyDate(sm.group(1));
                    if (d != null) {
                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("date", d.toString());
                        entry.put("endDate", d.toString());
                        entry.put("label", baseLabel);
                        entry.put("type", "HOLIDAY");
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
            RestTemplate rt = new RestTemplate();
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent";
            String prompt = "Extract this college Academic Calendar JSON ONLY (no markdown). Fields: "
                    + "academicYear (e.g. '2026-2027'), semesterType ('EVEN' or 'ODD'), "
                    + "startDate ('YYYY-MM-DD'), endDate ('YYYY-MM-DD'), "
                    + "holidays (array of {date:'YYYY-MM-DD', endDate:'YYYY-MM-DD', label:string, type:'HOLIDAY'|'WORKING'}). "
                    + "Include all festival holidays, pooja holidays, Christmas, Pongal, Republic Day, Good Friday, Tamil New Year, Bakrid, Muharram, May Day, vacations, and any Saturday Holiday or Compensated Working Saturday.";
            Map<String, Object> inlineData = Map.of(
                    "mime_type", contentType,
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

    private LocalDate parseFlexibleIsoDate(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw.trim())) return null;
        String clean = raw.trim();
        try {
            return LocalDate.parse(clean);
        } catch (DateTimeParseException ignored) {
            return parseDmyDate(clean);
        }
    }

    private LocalDate parseDmyDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String normalized = raw.trim().replace('/', '.').replace('-', '.');
        for (DateTimeFormatter f : List.of(
                DateTimeFormatter.ofPattern("d.M.yyyy"),
                DateTimeFormatter.ofPattern("dd.MM.yyyy"))) {
            try {
                return LocalDate.parse(normalized, f);
            } catch (DateTimeParseException ignored) {}
        }
        return null;
    }
}
