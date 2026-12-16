package com.smarttimetable.advisor.service;


import com.smarttimetable.admin.service.ExcelImportService;
import com.smarttimetable.faculty.service.FacultyTimetableSyncService;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.faculty.entity.CoverageRequest;
import com.smarttimetable.admin.entity.CustomSubject;
import com.smarttimetable.admin.entity.CustomVenue;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.faculty.entity.FacultyTimetable;
import com.smarttimetable.admin.entity.Laboratory;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.faculty.entity.Substitution;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.advisor.entity.TimetableOverride;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.faculty.repository.CoverageRequestRepository;
import com.smarttimetable.admin.repository.CustomSubjectRepository;
import com.smarttimetable.admin.repository.CustomVenueRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.faculty.repository.FacultyTimetableRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.faculty.repository.SubstitutionRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.advisor.repository.TimetableOverrideRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

@Service
public class TimetableOperationsService {

    @Autowired
    private TimetableOverrideRepository overrideRepo;
    @Autowired
    private SubstitutionRepository substitutionRepo;
    @Autowired
    private CoverageRequestRepository coverageRepo;
    @Autowired
    private CustomSubjectRepository subjectRepo;
    @Autowired
    private CustomVenueRepository venueRepo;
    @Autowired
    private PeriodNotificationRepository notificationRepo;
    @Autowired
    private FacultyTimetableRepository facultyTimetableRepo;
    @Autowired
    private SubjectRepository coreSubjectRepo;
    @Autowired
    private TeacherRepository teacherRepo;
    @Autowired
    private ClassroomRepository classroomRepo;
    @Autowired
    private LaboratoryRepository laboratoryRepo;
    @Autowired
    private DepartmentRepository departmentRepo;
    @Autowired
    private SectionRepository sectionRepo;
    @Autowired
    private TimetableRepository timetableRepo;
    @Autowired
    private FacultyTimetableSyncService facultyTimetableSyncService;

    // Overrides
    public List<TimetableOverride> getAllOverrides() {
        return overrideRepo.findAll();
    }

    public TimetableOverride saveOverride(TimetableOverride override) {
        return overrideRepo.save(override);
    }

    public void deleteOverride(Long id) {
        overrideRepo.deleteById(id);
    }

    public void deleteAllOverrides() {
        overrideRepo.deleteAll();
    }

    // Substitutions
    public List<Substitution> getAllSubstitutions() {
        return substitutionRepo.findAll();
    }

    public Substitution saveSubstitution(Substitution sub) {
        if (sub != null && sub.getId() == null && sub.getDate() != null
                && sub.getSectionName() != null && sub.getPeriodIndex() != null) {
            String targetSec = sub.getSectionName().trim().replaceAll("\\s+", " ");
            Substitution existing = substitutionRepo.findByDate(sub.getDate()).stream()
                    .filter(s -> s.getPeriodIndex() != null
                            && s.getPeriodIndex().equals(sub.getPeriodIndex())
                            && s.getSectionName() != null
                            && s.getSectionName().trim().replaceAll("\\s+", " ").equalsIgnoreCase(targetSec))
                    .findFirst().orElse(null);
            if (existing != null) {
                boolean isAlreadyApproved = "APPROVED".equalsIgnoreCase(existing.getApprovalStatus());
                boolean incomingApproved = "APPROVED".equalsIgnoreCase(sub.getApprovalStatus());
                if (isAlreadyApproved && !incomingApproved) {
                    throw new IllegalStateException("This slot already has an approved substitution.");
                }
                existing.setDay(sub.getDay());
                if (sub.getSubjectName() != null && !sub.getSubjectName().isBlank()) {
                    existing.setSubjectName(sub.getSubjectName());
                }
                if (sub.getVenueName() != null && !sub.getVenueName().isBlank()) {
                    existing.setVenueName(sub.getVenueName());
                }
                existing.setOriginalFaculty(sub.getOriginalFaculty());
                existing.setSubstituteFaculty(sub.getSubstituteFaculty());
                existing.setReason(sub.getReason());
                existing.setAssignedBy(sub.getAssignedBy());
                existing.setAssignedAt(sub.getAssignedAt());
                if (sub.getApprovalStatus() != null) {
                    existing.setApprovalStatus(sub.getApprovalStatus());
                    existing.setApprovedBy(sub.getApprovedBy());
                    existing.setApprovedAt(sub.getApprovedAt());
                    existing.setApprovalRemarks(sub.getApprovalRemarks());
                }
                return substitutionRepo.save(existing);
            }
        }
        return substitutionRepo.save(sub);
    }

    public void deleteSubstitution(Long id) {
        substitutionRepo.deleteById(id);
    }

    // Coverage Requests
    public List<CoverageRequest> getAllCoverageRequests() {
        return coverageRepo.findAll();
    }

    private String normalizeCoverageKeyPart(String val) {
        if (val == null) return "";
        return val.trim().replaceAll("[_\\-]+", " ").replaceAll("\\s+", " ").toLowerCase();
    }

    private String normalizeRequesterName(String val) {
        if (val == null) return "";
        return val.trim().toLowerCase()
                .replaceAll("^(dr|mr|mrs|ms|prof)\\.?\\s+", "")
                .replaceAll("\\s+", " ");
    }

    public boolean replaceLeaveDecisionNotifications(LocalDate fromDate, LocalDate toDate, String facultyName) {
        if (notificationRepo == null || toDate == null || facultyName == null || facultyName.isBlank()) {
            return false;
        }
        LocalDate start = fromDate != null ? fromDate : toDate;
        String targetNorm = normalizeRequesterName(facultyName);
        boolean hadPriorApproval = false;
        for (PeriodNotification existing : notificationRepo.findAll()) {
            String src = existing.getSource() != null ? existing.getSource().trim().toLowerCase() : "";
            if (!"leave_approved".equals(src) && !"leave_rejected".equals(src)) continue;
            LocalDate d = existing.getDate();
            if (d == null || d.isBefore(start) || d.isAfter(toDate)) continue;
            String origNorm = normalizeRequesterName(existing.getOriginalFaculty());
            String staffNorm = normalizeRequesterName(existing.getStaff());
            if (!targetNorm.equals(origNorm) && !targetNorm.equals(staffNorm)) continue;
            if ("leave_approved".equals(src)) {
                hadPriorApproval = true;
            }
            notificationRepo.delete(existing);
        }
        return hadPriorApproval;
    }

    public Substitution findApprovedSubstitutionForSlot(LocalDate date, String sectionName, Integer periodIndex) {
        if (date == null || sectionName == null || periodIndex == null) return null;
        String targetSec = normalizeCoverageKeyPart(sectionName);
        return substitutionRepo.findAll().stream()
                .filter(s -> date.equals(s.getDate())
                        && periodIndex.equals(s.getPeriodIndex())
                        && targetSec.equals(normalizeCoverageKeyPart(s.getSectionName()))
                        && "APPROVED".equalsIgnoreCase(s.getApprovalStatus() != null ? s.getApprovalStatus() : "APPROVED"))
                .findFirst().orElse(null);
    }

    public CoverageRequest findAcceptedCoverageForSlot(LocalDate date, String sectionName, Integer periodIndex) {
        if (date == null || sectionName == null || periodIndex == null) return null;
        String targetSec = normalizeCoverageKeyPart(sectionName);
        return coverageRepo.findAll().stream()
                .filter(c -> date.equals(c.getDate())
                        && periodIndex.equals(c.getPeriodIndex())
                        && targetSec.equals(normalizeCoverageKeyPart(c.getSectionName()))
                        && "ACCEPTED".equalsIgnoreCase(String.valueOf(c.getStatus())))
                .findFirst().orElse(null);
    }

    public CoverageRequest saveCoverageRequest(CoverageRequest req) {
        if (req != null && req.getDate() != null
                && req.getSectionName() != null && req.getPeriodIndex() != null) {
            String targetSec = normalizeCoverageKeyPart(req.getSectionName());
            String newStatus = req.getStatus() != null ? req.getStatus().trim().toUpperCase() : "OPEN";
            String newReqBy = normalizeRequesterName(req.getRequestedBy());

            List<CoverageRequest> slotRows = coverageRepo.findAll().stream()
                    .filter(c -> req.getDate().equals(c.getDate())
                            && c.getPeriodIndex() != null
                            && c.getPeriodIndex().equals(req.getPeriodIndex())
                            && targetSec.equals(normalizeCoverageKeyPart(c.getSectionName())))
                    .toList();

            CoverageRequest existing = null;
            if (req.getId() != null) {
                existing = slotRows.stream().filter(c -> req.getId().equals(c.getId())).findFirst().orElse(null);
            }
            if (existing == null && "REQUESTED".equals(newStatus) && !newReqBy.isEmpty()) {
                // Reuse same requester's row or an OPEN unassigned row; preserve another faculty's REQUESTED row
                existing = slotRows.stream()
                        .filter(c -> ("REQUESTED".equalsIgnoreCase(c.getStatus()) && newReqBy.equals(normalizeRequesterName(c.getRequestedBy())))
                                || ("OPEN".equalsIgnoreCase(c.getStatus()) && (c.getRequestedBy() == null || c.getRequestedBy().isBlank())))
                        .findFirst().orElse(null);
            } else if ("REQUESTED".equals(newStatus) && existing != null
                    && "REQUESTED".equalsIgnoreCase(existing.getStatus())
                    && existing.getRequestedBy() != null && !existing.getRequestedBy().isBlank()
                    && !newReqBy.isEmpty()
                    && !newReqBy.equals(normalizeRequesterName(existing.getRequestedBy()))) {
                // Different faculty submitted against a REQUESTED row id: create a separate competing row instead of overwriting
                existing = null;
                req.setId(null);
            } else if (existing == null && !"REQUESTED".equals(newStatus)) {
                existing = slotRows.stream()
                        .filter(c -> !"ACCEPTED".equalsIgnoreCase(c.getStatus()))
                        .findFirst().orElse(null);
            }

            if (existing != null) {
                if ("ACCEPTED".equalsIgnoreCase(existing.getStatus()) && !"ACCEPTED".equals(newStatus)) {
                    throw new IllegalStateException("This coverage slot is already approved.");
                }
                existing.setDay(req.getDay());
                existing.setSubjectName(req.getSubjectName());
                existing.setVenueName(req.getVenueName());
                existing.setAbsentStaff(req.getAbsentStaff());
                existing.setReason(req.getReason());
                existing.setStatus(req.getStatus());
                existing.setRequestedBy(req.getRequestedBy());
                existing.setRequestedAt(req.getRequestedAt());
                existing.setDecidedAt(req.getDecidedAt());
                existing.setDeclinedAt(req.getDeclinedAt());
                return coverageRepo.save(existing);
            }
        }
        return coverageRepo.save(req);
    }

    public int dismissCompetingCoverageAndSubstitutions(
            LocalDate date,
            String sectionName,
            Integer periodIndex,
            Long keepCoverageId,
            Long keepSubId,
            String approvedSubFaculty,
            String adminName) {
        if (date == null || sectionName == null || periodIndex == null) return 0;
        String targetSec = normalizeCoverageKeyPart(sectionName);
        String winnerNorm = normalizeRequesterName(approvedSubFaculty);
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        int dismissedCount = 0;

        // 1. Dismiss any competing CoverageRequest for the same (date, section, periodIndex)
        for (CoverageRequest other : coverageRepo.findAll()) {
            if (!date.equals(other.getDate()) || !periodIndex.equals(other.getPeriodIndex())) continue;
            if (!targetSec.equals(normalizeCoverageKeyPart(other.getSectionName()))) continue;
            if (keepCoverageId != null && keepCoverageId.equals(other.getId())) continue;

            String otherReqBy = other.getRequestedBy();
            String otherStatus = other.getStatus() != null ? other.getStatus().trim().toUpperCase() : "OPEN";
            boolean sameWinner = !winnerNorm.isEmpty() && winnerNorm.equals(normalizeRequesterName(otherReqBy));
            if (sameWinner && keepCoverageId == null && !"DISMISSED".equals(otherStatus)) {
                other.setStatus("ACCEPTED");
                other.setDecidedAt(now);
                coverageRepo.save(other);
                continue;
            }
            if ("REQUESTED".equals(otherStatus) && otherReqBy != null && !otherReqBy.isBlank() && !sameWinner) {
                saveCompetingDismissalNotification(date, sectionName, other.getDay(), periodIndex, other.getAbsentStaff(), otherReqBy, approvedSubFaculty);
                dismissedCount++;
            } else if ("PENDING".equals(otherStatus) || "OPEN".equals(otherStatus)) {
                dismissedCount++;
            }
            coverageRepo.delete(other);
        }

        // 2. Dismiss/remove any competing pending/duplicate Substitution for the same (date, section, periodIndex)
        for (Substitution otherSub : substitutionRepo.findAll()) {
            if (!date.equals(otherSub.getDate()) || !periodIndex.equals(otherSub.getPeriodIndex())) continue;
            if (!targetSec.equals(normalizeCoverageKeyPart(otherSub.getSectionName()))) continue;
            if (keepSubId != null && keepSubId.equals(otherSub.getId())) continue;

            String otherFac = otherSub.getSubstituteFaculty();
            boolean sameWinner = !winnerNorm.isEmpty() && winnerNorm.equals(normalizeRequesterName(otherFac));
            if (!sameWinner && !"REJECTED".equalsIgnoreCase(String.valueOf(otherSub.getApprovalStatus()))) {
                if (otherFac != null && !otherFac.isBlank()) {
                    saveCompetingDismissalNotification(date, sectionName, otherSub.getDay(), periodIndex, otherSub.getOriginalFaculty(), otherFac, approvedSubFaculty);
                }
                dismissedCount++;
                substitutionRepo.delete(otherSub);
            }
        }

        return dismissedCount;
    }

    private void saveCompetingDismissalNotification(
            LocalDate date,
            String sectionName,
            String dayLabel,
            Integer periodIndex,
            String absentStaff,
            String dismissedFaculty,
            String approvedSubFaculty) {
        if (notificationRepo == null || date == null || dismissedFaculty == null || dismissedFaculty.isBlank()) return;
        int pNum = periodIndex != null ? periodIndex + 1 : 0;
        String cleanDay = dayLabel != null && !dayLabel.isBlank() ? dayLabel
                : date.getDayOfWeek().name().charAt(0) + date.getDayOfWeek().name().substring(1).toLowerCase();
        String winnerLabel = (approvedSubFaculty != null && !approvedSubFaculty.isBlank()) ? approvedSubFaculty : "another faculty";

        PeriodNotification n = new PeriodNotification();
        n.setDate(date);
        n.setDay(cleanDay);
        n.setPeriodIndex(pNum);
        n.setSectionName(sectionName != null ? sectionName.trim() : "");
        n.setOriginalFaculty(absentStaff != null ? absentStaff : "");
        n.setStaff(dismissedFaculty);
        n.setReason("Your coverage request for Period " + pNum
                + (sectionName != null && !sectionName.isBlank() ? " (" + sectionName.trim() + ")" : "")
                + " on " + date + " was dismissed automatically because Admin approved " + winnerLabel + ".");
        n.setSource("sub_rejected");
        savePeriodNotification(n);
    }

    public void deleteCoverageRequest(Long id) {
        coverageRepo.deleteById(id);
    }

    // Custom Subjects
    public List<CustomSubject> getAllCustomSubjects() {
        return subjectRepo.findAll();
    }

    public CustomSubject saveCustomSubject(CustomSubject sub) {
        if (sub == null) return null;
        String codeKey = sub.getSubjectCode() != null ? sub.getSubjectCode().trim() : "";
        String shortKey = sub.getShortName() != null ? sub.getShortName().trim() : codeKey;
        if (shortKey.isEmpty() && !codeKey.isEmpty()) shortKey = codeKey;
        sub.setShortName(shortKey);
        sub.setSubjectCode(codeKey.isEmpty() ? shortKey : codeKey);

        String deptKey = sub.getDepartmentCode() != null ? sub.getDepartmentCode().trim().toUpperCase(Locale.ROOT) : "";
        sub.setDepartmentCode(deptKey.isEmpty() ? null : deptKey);
        Integer semKey = sub.getSemester();

        CustomSubject existing = null;
        if (sub.getId() != null) {
            existing = subjectRepo.findById(sub.getId()).orElse(null);
        }
        if (existing == null) {
            final String targetCode = sub.getSubjectCode();
            final String targetShort = sub.getShortName();
            existing = subjectRepo.findAll().stream()
                    .filter(s -> {
                        boolean nameMatch = (targetCode != null && !targetCode.isEmpty() && s.getSubjectCode() != null
                                        && s.getSubjectCode().trim().equalsIgnoreCase(targetCode))
                                || (targetShort != null && !targetShort.isEmpty() && s.getShortName() != null
                                        && s.getShortName().trim().equalsIgnoreCase(targetShort));
                        if (!nameMatch) return false;
                        String sDept = s.getDepartmentCode() != null ? s.getDepartmentCode().trim().toUpperCase(Locale.ROOT) : "";
                        boolean deptMatch = deptKey.isEmpty() || sDept.isEmpty() || deptKey.equals(sDept);
                        boolean semMatch = semKey == null || s.getSemester() == null || Objects.equals(semKey, s.getSemester());
                        return deptMatch && semMatch;
                    })
                    .findFirst().orElse(null);
        }
        if (existing != null) {
            existing.setShortName(sub.getShortName());
            existing.setSubjectCode(sub.getSubjectCode());
            existing.setTitle(sub.getTitle());
            existing.setFaculty(sub.getFaculty());
            existing.setCategory(sub.getCategory());
            existing.setVenue(sub.getVenue());
            if (!deptKey.isEmpty()) existing.setDepartmentCode(deptKey);
            if (semKey != null) existing.setSemester(semKey);
            return subjectRepo.save(existing);
        }
        return subjectRepo.save(sub);
    }

    public void deleteCustomSubject(Long id) {
        subjectRepo.deleteById(id);
    }

    // Custom Venues
    public List<CustomVenue> getAllCustomVenues() {
        return venueRepo.findAll();
    }

    public CustomVenue saveCustomVenue(CustomVenue venue) {
        if (venue == null) return null;
        String cleanName = venue.getName() != null ? venue.getName().replaceAll("\\s+", " ").trim() : "";
        String foldKey = cleanName.replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9&]", "").toUpperCase(Locale.ROOT);
        if ("CLOUD&DEVOPSLAB".equals(foldKey)) cleanName = "Cloud & DevOps Lab";
        if (cleanName.replaceAll("[^A-Za-z0-9]", "").length() < 2) return null;
        venue.setName(cleanName);

        final String targetFoldKey = cleanName.replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        CustomVenue existing = null;
        if (venue.getId() != null) {
            existing = venueRepo.findById(venue.getId()).orElse(null);
        }
        if (existing == null && !cleanName.isEmpty()) {
            existing = venueRepo.findAll().stream()
                    .filter(v -> v.getName() != null && v.getName().replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9]", "").equalsIgnoreCase(targetFoldKey))
                    .findFirst().orElse(null);
        }
        if (existing != null) {
            existing.setName(cleanName);
            existing.setVenueType(venue.getVenueType());
            existing.setBlock(venue.getBlock());
            existing.setCapacity(venue.getCapacity());
            return venueRepo.save(existing);
        }
        return venueRepo.save(venue);
    }

    public void deleteCustomVenue(Long id) {
        venueRepo.deleteById(id);
    }

    // Period Notifications (automatically expire past-dated entries after end of day)
    public List<PeriodNotification> getAllPeriodNotifications() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        return notificationRepo.findAll().stream()
                .filter(n -> n.getDate() != null && !n.getDate().isBefore(today))
                .sorted(Comparator.comparing(PeriodNotification::getDate)
                        .thenComparing(PeriodNotification::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    public PeriodNotification savePeriodNotification(PeriodNotification notif) {
        return notificationRepo.save(notif);
    }

    public void deletePeriodNotification(Long id) {
        notificationRepo.deleteById(id);
    }

    // Faculty Personal Timetables
    public java.util.Optional<FacultyTimetable> getFacultyTimetable(String username) {
        return facultyTimetableRepo.findByUsernameIgnoreCase(username);
    }

    public FacultyTimetable saveFacultyTimetable(String username, String dataJson, String updatedBy) {
        String normalized = username.trim().toLowerCase();
        FacultyTimetable ft = facultyTimetableRepo.findByUsernameIgnoreCase(normalized)
                .orElseGet(FacultyTimetable::new);
        ft.setUsername(normalized);
        ft.setDataJson(dataJson != null ? dataJson : "{}");
        ft.setUpdatedBy(updatedBy);
        ft.setUpdatedAt(java.time.LocalDateTime.now());
        return facultyTimetableRepo.save(ft);
    }

    private String toRomanYear(Section section, String[] tokens) {
        String[] romans = { "", "I", "II", "III", "IV" };
        if (section.getYear() != null && section.getYear() >= 1 && section.getYear() <= 4) {
            return romans[section.getYear()];
        }
        if (tokens.length > 0 && tokens[0].matches("(?i)^(I|II|III|IV)$")) {
            return tokens[0].toUpperCase();
        }
        if (section.getSemester() != null && section.getSemester() >= 1 && section.getSemester() <= 8) {
            return romans[(section.getSemester() + 1) / 2];
        }
        return "II";
    }

    private void addVenueIfPresent(Map<String, Map<String, Object>> venues, String rawName, String building,
            String type) {
        if (rawName == null)
            return;
        String clean = ExcelImportService.canonicalizeVenueName(rawName);
        if (!ExcelImportService.isValidVenueName(clean))
            return;
        String key = clean.replaceAll("(?i)\\band\\b", "&").replaceAll("[^A-Za-z0-9&]", "").toUpperCase(Locale.ROOT);
        Map<String, Object> item = venues.computeIfAbsent(key, k -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", clean);
            m.put("building", building != null ? building.trim() : "");
            m.put("type", type != null ? type.trim() : "");
            return m;
        });
        if ("".equals(item.get("building")) && building != null && !building.trim().isEmpty()) {
            item.put("building", building.trim());
        }
        if ("".equals(item.get("type")) && type != null && !type.trim().isEmpty()) {
            item.put("type", type.trim());
        }
    }

    private boolean isValidSuggestionSubject(String label) {
        if (label == null) return false;
        String clean = label.trim();
        if (clean.isEmpty() || "FREE".equalsIgnoreCase(clean) || "TBA".equalsIgnoreCase(clean)) return false;
        if (clean.replaceAll("[^A-Za-z0-9]", "").length() < 2 || "0S".equalsIgnoreCase(clean)) return false;
        if (clean.toUpperCase(Locale.ROOT).matches("^SEM\\d+_(?:OS|DBMS)$")) return false;
        if (clean.toLowerCase(Locale.ROOT).matches("^(?:short\\s*name|theory|practical|open|mandatory|additional|courses?|activity\\s*hour|day\\s*order|m[vw]eory|aoomonal|vanoatory|orev|practic).*")) return false;
        return !clean.matches("(?i)^(?:ff|sf|tf|gf|lh|cr|lab)\\s*-?\\s*\\d+[a-z]?$");
    }

    private String cleanSuggestionFacultyName(String raw) {
        if (raw == null) return "";
        String s = ExcelImportService.sanitizeOcrFacultyText(raw);
        return ExcelImportService.isValidOcrFacultyToken(s) ? s : "";
    }

    private String canonicalSuggestionStaffKey(String raw) {
        String clean = cleanSuggestionFacultyName(raw);
        if (clean.isEmpty()) return "";
        String noTitle = clean.replaceAll("^(?:(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*)+", "")
                .toLowerCase(Locale.ROOT)
                .replace("hari karthik", "harikarthick")
                .replace("karthick raja", "karthickraja")
                .replace("karthik", "karthick")
                .replace("sofia", "sofiya")
                .replace("sowpamika", "sowparnika")
                .trim();
        List<String> tokens = Arrays.stream(noTitle.split("[^a-z0-9]+"))
                .filter(tok -> !tok.isEmpty())
                .sorted()
                .toList();
        return String.join("|", tokens);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getLiveSuggestions() {
        Map<String, Map<String, Object>> subjectMap = new LinkedHashMap<>();
        Map<String, Map<String, Object>> staffMap = new LinkedHashMap<>();
        Map<String, Map<String, Object>> venueMap = new LinkedHashMap<>();
        Map<String, Map<String, Object>> deptMap = new LinkedHashMap<>();
        List<Map<String, Object>> sectionsList = new ArrayList<>();

        for (CustomSubject cs : subjectRepo.findAll()) {
            String label = cs.getShortName() != null && !cs.getShortName().isBlank() ? cs.getShortName().trim()
                    : (cs.getSubjectCode() != null ? cs.getSubjectCode().trim() : "");
            if (!isValidSuggestionSubject(label)) {
                continue;
            }
            String facClean = ExcelImportService.sanitizeOcrFacultyText(cs.getFaculty());
            String venueClean = ExcelImportService.isValidVenueName(cs.getVenue())
                    ? ExcelImportService.canonicalizeVenueName(cs.getVenue())
                    : "";
            String deptCode = cs.getDepartmentCode() != null ? cs.getDepartmentCode().trim().toUpperCase(Locale.ROOT) : "";
            Integer sem = cs.getSemester();
            String sk = label.toUpperCase() + "|" + deptCode + "|" + (sem != null ? sem : "");
            Map<String, Object> m = subjectMap.computeIfAbsent(sk, k -> new LinkedHashMap<>());
            m.put("label", label);
            m.put("code", cs.getSubjectCode() != null ? cs.getSubjectCode().trim() : label);
            m.put("title", cs.getTitle() != null ? cs.getTitle().trim() : "");
            m.put("faculty", facClean);
            m.put("venue", venueClean);
            m.put("dept", deptCode);
            if (sem != null) m.put("semester", sem);
            addVenueIfPresent(venueMap, venueClean, "", "Custom");
        }

        for (Subject s : coreSubjectRepo.findAll()) {
            String rawLabel = (s.getSubjectName() != null && !s.getSubjectName().isBlank())
                    ? s.getSubjectName().trim()
                    : (s.getSubjectCode() != null ? s.getSubjectCode().trim() : "");
            if (!isValidSuggestionSubject(rawLabel))
                continue;
            String deptCode = (s.getDepartment() != null && s.getDepartment().getCode() != null)
                    ? s.getDepartment().getCode().trim().toUpperCase()
                    : "";
            Integer sem = s.getSemester();
            String facultyName = "";
            if (s.getAssignedTeacher() != null) {
                Teacher t = s.getAssignedTeacher();
                facultyName = (t.getDisplayName() != null && !t.getDisplayName().isBlank())
                        ? t.getDisplayName().trim()
                        : ((t.getFirstName() != null ? t.getFirstName() : "") + " "
                                + (t.getLastName() != null ? t.getLastName() : "")).trim();
            }
            String sk = rawLabel.toUpperCase() + "|" + deptCode + "|" + (sem != null ? sem : "");
            Map<String, Object> m = subjectMap.computeIfAbsent(sk, k -> new LinkedHashMap<>());
            m.putIfAbsent("label", rawLabel);
            String curCode = String.valueOf(m.getOrDefault("code", "")).trim();
            String sCode = s.getSubjectCode() != null ? s.getSubjectCode().trim() : "";
            if (!sCode.isEmpty() && (curCode.isEmpty() || curCode.equalsIgnoreCase(rawLabel)) && !sCode.startsWith("SUB")) {
                m.put("code", sCode);
            } else {
                m.putIfAbsent("code", !sCode.isEmpty() ? sCode : rawLabel);
            }
            m.putIfAbsent("title", s.getSubjectName() != null ? s.getSubjectName().trim() : "");
            if ("".equals(m.getOrDefault("faculty", "")) && !facultyName.isEmpty())
                m.put("faculty", facultyName);
            m.putIfAbsent("venue", "");
            if ("".equals(m.getOrDefault("dept", "")) && !deptCode.isEmpty())
                m.put("dept", deptCode);
            if (sem != null && m.get("semester") == null)
                m.put("semester", sem);
        }

        List<Teacher> allTeachers = teacherRepo.findAll();
        for (Teacher t : allTeachers) {
            String disp = (t.getDisplayName() != null && !t.getDisplayName().isBlank())
                    ? t.getDisplayName().trim()
                    : ((t.getFirstName() != null ? t.getFirstName() : "") + " "
                            + (t.getLastName() != null ? t.getLastName() : "")).trim();
            String cleanDisp = cleanSuggestionFacultyName(disp);
            if (cleanDisp.isEmpty())
                continue;
            String staffKey = canonicalSuggestionStaffKey(cleanDisp);
            if (staffKey.isEmpty()) staffKey = cleanDisp.toUpperCase(Locale.ROOT);
            String deptCode = (t.getDepartment() != null && t.getDepartment().getCode() != null)
                    ? t.getDepartment().getCode().trim().toUpperCase()
                    : "";
            String handling = t.getSubjectHandling() != null ? t.getSubjectHandling().trim() : "";
            String empId = t.getEmployeeId() != null ? t.getEmployeeId().trim() : "";
            Map<String, Object> existing = staffMap.get(staffKey);
            if (existing == null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("label", cleanDisp);
                m.put("employeeId", empId);
                m.put("dept", deptCode);
                m.put("subjectHandling", handling);
                staffMap.put(staffKey, m);
            } else {
                if ("".equals(existing.getOrDefault("employeeId", "")) && !empId.isEmpty()) {
                    existing.put("label", cleanDisp);
                    existing.put("employeeId", empId);
                }
                if ("".equals(existing.getOrDefault("dept", "")) && !deptCode.isEmpty()) {
                    existing.put("dept", deptCode);
                }
                if (!handling.isEmpty()) {
                    String prevH = String.valueOf(existing.getOrDefault("subjectHandling", "")).trim();
                    if (prevH.isEmpty()) existing.put("subjectHandling", handling);
                }
            }
        }

        for (Classroom c : classroomRepo.findAll()) {
            addVenueIfPresent(venueMap, c.getRoomNumber(), c.getBuilding(),
                    c.getRoomType() != null ? c.getRoomType() : "THEORY");
        }
        for (Laboratory l : laboratoryRepo.findAll()) {
            addVenueIfPresent(venueMap, l.getLabName(), l.getBuilding(),
                    l.getLabType() != null ? l.getLabType() : "LAB");
        }
        for (CustomVenue cv : venueRepo.findAll()) {
            addVenueIfPresent(venueMap, cv.getName(), "", "Custom");
        }

        for (TimetableEntry entry : timetableRepo.findAll()) {
            String fac = entry.getAssignedFaculty() != null ? entry.getAssignedFaculty().trim() : "";
            if (fac.isEmpty() && entry.getTeacher() != null) {
                Teacher t = entry.getTeacher();
                fac = (t.getDisplayName() != null && !t.getDisplayName().isBlank())
                        ? t.getDisplayName().trim()
                        : ((t.getFirstName() != null ? t.getFirstName() : "") + " "
                                + (t.getLastName() != null ? t.getLastName() : "")).trim();
            }
            if (!fac.isEmpty() && !fac.equals("-") && !fac.equalsIgnoreCase("TBA")) {
                for (String seg : fac.split("[/&+]")) {
                    String cleanSeg = cleanSuggestionFacultyName(seg);
                    if (cleanSeg.isEmpty()) continue;
                    List<Teacher> matchedDb = facultyTimetableSyncService.matchTeachers(cleanSeg, allTeachers);
                    if (!matchedDb.isEmpty()) {
                        for (Teacher mt : matchedDb) {
                            String mtName = (mt.getDisplayName() != null && !mt.getDisplayName().isBlank())
                                    ? mt.getDisplayName().trim()
                                    : ((mt.getFirstName() != null ? mt.getFirstName() : "") + " "
                                            + (mt.getLastName() != null ? mt.getLastName() : "")).trim();
                            String mtKey = canonicalSuggestionStaffKey(mtName);
                            if (!mtKey.isEmpty() && staffMap.containsKey(mtKey)) continue;
                        }
                        continue;
                    }
                    String segKey = canonicalSuggestionStaffKey(cleanSeg);
                    if (segKey.isEmpty()) continue;
                    staffMap.computeIfAbsent(segKey, k -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("label", cleanSeg);
                        m.put("employeeId", "");
                        m.put("dept", "");
                        m.put("subjectHandling", "");
                        return m;
                    });
                }
            }
            String venue = entry.getAssignedVenue() != null ? entry.getAssignedVenue().trim() : "";
            if (venue.isEmpty() && entry.getClassroom() != null)
                venue = entry.getClassroom().getRoomNumber();
            if ((venue == null || venue.isEmpty()) && entry.getLaboratory() != null)
                venue = entry.getLaboratory().getLabName();
            addVenueIfPresent(venueMap, venue, "", "Assigned");

            if (entry.getSubject() != null && entry.getSubject().getSubjectName() != null) {
                String subLabel = entry.getSubject().getSubjectName().trim();
                if (isValidSuggestionSubject(subLabel)) {
                    String secDept = (entry.getSection() != null && entry.getSection().getCourse() != null
                            && entry.getSection().getCourse().getDepartment() != null
                            && entry.getSection().getCourse().getDepartment().getCode() != null)
                            ? entry.getSection().getCourse().getDepartment().getCode().trim().toUpperCase(Locale.ROOT)
                            : "";
                    Integer secSem = entry.getSemester() != null ? entry.getSemester()
                            : (entry.getSection() != null ? entry.getSection().getSemester() : null);
                    String sk = subLabel.toUpperCase() + "|" + secDept + "|" + (secSem != null ? secSem : "");
                    Map<String, Object> sm = subjectMap.computeIfAbsent(sk, k -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("label", subLabel);
                        m.put("code", entry.getSubject().getSubjectCode() != null ? entry.getSubject().getSubjectCode().trim() : subLabel);
                        m.put("title", subLabel);
                        m.put("faculty", "");
                        m.put("venue", "");
                        m.put("dept", secDept);
                        if (secSem != null) m.put("semester", secSem);
                        return m;
                    });
                    if ("".equals(sm.getOrDefault("faculty", "")) && !fac.isEmpty() && !"-".equals(fac))
                        sm.put("faculty", fac);
                    if ("".equals(sm.getOrDefault("venue", "")) && venue != null && !venue.isEmpty()
                            && !"TBA".equalsIgnoreCase(venue))
                        sm.put("venue", venue);
                }
            }
        }

        for (Department d : departmentRepo.findAll()) {
            String code = d.getCode() != null ? d.getCode().trim().toUpperCase() : "";
            if (code.isEmpty())
                continue;
            Map<String, Object> m = deptMap.computeIfAbsent(code, k -> new LinkedHashMap<>());
            m.put("code", code);
            m.put("name", d.getName() != null ? d.getName().trim() : code);
        }

        Set<String> seenSecNames = new LinkedHashSet<>();
        for (Section s : sectionRepo.findAll()) {
            String secName = s.getSectionName() != null ? s.getSectionName().trim() : "";
            if (secName.isEmpty() || secName.matches("^\\d+\\s+CSE\\s+II\\s+CSE.*"))
                continue;
            if (!seenSecNames.add(secName.toUpperCase()))
                continue;

            String[] tokens = secName.split("\\s+");
            String dept = (s.getCourse() != null && s.getCourse().getDepartment() != null
                    && s.getCourse().getDepartment().getCode() != null)
                            ? s.getCourse().getDepartment().getCode().trim().toUpperCase()
                            : (tokens.length >= 2 ? tokens[1].toUpperCase() : "CSE");
            String year = toRomanYear(s, tokens);
            String secCode = (s.getSectionIdentifier() != null && !s.getSectionIdentifier().isBlank())
                    ? s.getSectionIdentifier().trim().toUpperCase()
                    : (tokens.length >= 3 ? String.join(" ", Arrays.copyOfRange(tokens, 2, tokens.length)).toUpperCase()
                            : secName);

            deptMap.computeIfAbsent(dept, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", dept);
                m.put("name", dept);
                return m;
            });

            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("id", s.getId());
            sm.put("sectionName", secName);
            sm.put("dept", dept);
            sm.put("year", year);
            sm.put("sectionCode", secCode);
            sm.put("semester", s.getSemester());
            sectionsList.add(sm);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subjects", new ArrayList<>(subjectMap.values()));
        result.put("staff", new ArrayList<>(staffMap.values()));
        result.put("venues", new ArrayList<>(venueMap.values()));
        result.put("departments", new ArrayList<>(deptMap.values()));
        result.put("sections", sectionsList);
        result.put("assignments", facultyTimetableSyncService.getActiveFacultyAssignments());
        return result;
    }
}
