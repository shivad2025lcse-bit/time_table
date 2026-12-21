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
import com.smarttimetable.faculty.entity.PeriodInterchangeRequest;
import com.smarttimetable.faculty.entity.Substitution;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.entity.TemporaryChangeStatus;
import com.smarttimetable.faculty.entity.TemporaryChangeType;
import com.smarttimetable.faculty.entity.TemporaryTimetableChange;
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
import com.smarttimetable.faculty.repository.PeriodInterchangeRequestRepository;
import com.smarttimetable.faculty.repository.SubstitutionRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.faculty.repository.TemporaryTimetableChangeRepository;
import com.smarttimetable.advisor.repository.TimetableOverrideRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    @Autowired(required = false)
    private PeriodInterchangeRequestRepository interchangeRepo;
    @Autowired(required = false)
    private TemporaryTimetableChangeRepository tempChangeRepo;
    @Autowired(required = false)
    private com.smarttimetable.admin.service.AcademicCalendarService academicCalendarService;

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
                boolean isAlreadyApproved = existing.getApprovalStatus() == null
                        || "APPROVED".equalsIgnoreCase(existing.getApprovalStatus());
                boolean incomingApproved = "APPROVED".equalsIgnoreCase(sub.getApprovalStatus());
                if (isAlreadyApproved && (!incomingApproved || (sub.getId() == null
                        && existing.getSubstituteFaculty() != null
                        && sub.getSubstituteFaculty() != null
                        && !existing.getSubstituteFaculty().trim().equalsIgnoreCase(sub.getSubstituteFaculty().trim())))) {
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

    private static String normalizeCoverageKeyPart(String val) {
        if (val == null) return "";
        return val.trim().replaceAll("[_\\-]+", " ").replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String normalizeRequesterName(String val) {
        if (val == null) return "";
        return val.trim().toLowerCase(Locale.ROOT)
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
            String src = existing.getSource() != null ? existing.getSource().trim().toLowerCase(Locale.ROOT) : "";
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
        if (req == null) return null;
        if (req.getDate() != null
                && req.getSectionName() != null && req.getPeriodIndex() != null) {
            String targetSec = normalizeCoverageKeyPart(req.getSectionName());
            String newStatus = req.getStatus() != null ? req.getStatus().trim().toUpperCase(Locale.ROOT) : "OPEN";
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
            String approvedSubFaculty) {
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
            String otherStatus = other.getStatus() != null ? other.getStatus().trim().toUpperCase(Locale.ROOT) : "OPEN";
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
                : date.getDayOfWeek().name().charAt(0) + date.getDayOfWeek().name().substring(1).toLowerCase(Locale.ROOT);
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
        if (shortKey.isEmpty() && codeKey.isEmpty()) return null;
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
    @Scheduled(cron = "0 1 0 * * *", zone = "Asia/Kolkata")
    @Transactional
    public void scheduledMidnightNotificationExpirySweep() {
        purgeExpiredInterchangeNotifications();
    }

    @Transactional
    public void purgeExpiredInterchangeNotifications() {
        if (notificationRepo == null) return;
        LocalDate today = collegeToday();
        List<PeriodNotification> toDelete = new ArrayList<>();
        for (PeriodNotification n : notificationRepo.findAll()) {
            if (n.getDate() != null && n.getDate().isBefore(today)) {
                String src = n.getSource() != null ? n.getSource().trim().toLowerCase(Locale.ROOT) : "";
                if (src.startsWith("interchange_") || "period_interchange".equals(src)) {
                    toDelete.add(n);
                }
            }
        }
        if (!toDelete.isEmpty()) {
            notificationRepo.deleteAll(toDelete);
        }
    }

    @Transactional
    public List<PeriodNotification> getAllPeriodNotifications() {
        purgeExpiredInterchangeNotifications();
        LocalDate today = collegeToday();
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
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        FacultyTimetable ft = facultyTimetableRepo.findByUsernameIgnoreCase(normalized)
                .orElseGet(FacultyTimetable::new);
        ft.setUsername(normalized);
        ft.setDataJson(dataJson != null ? dataJson : "{}");
        ft.setUpdatedBy(updatedBy);
        ft.setUpdatedAt(java.time.LocalDateTime.now());
        return facultyTimetableRepo.save(ft);
    }

    private static String toRomanYear(Section section, String[] tokens) {
        String[] romans = { "", "I", "II", "III", "IV" };
        if (section.getYear() != null && section.getYear() >= 1 && section.getYear() <= 4) {
            return romans[section.getYear()];
        }
        if (tokens.length > 0 && tokens[0].matches("(?i)^(I|II|III|IV)$")) {
            return tokens[0].toUpperCase(Locale.ROOT);
        }
        if (section.getSemester() != null && section.getSemester() >= 1 && section.getSemester() <= 8) {
            return romans[(section.getSemester() + 1) / 2];
        }
        return "II";
    }

    private static void addVenueIfPresent(Map<String, Map<String, Object>> venues, String rawName, String building,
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

    private static boolean isValidSuggestionSubject(String label) {
        if (label == null) return false;
        String clean = label.trim();
        if (clean.isEmpty() || "FREE".equalsIgnoreCase(clean) || "TBA".equalsIgnoreCase(clean)) return false;
        if (clean.replaceAll("[^A-Za-z0-9]", "").length() < 2 || "0S".equalsIgnoreCase(clean)) return false;
        if (clean.toUpperCase(Locale.ROOT).matches("^SEM\\d+_(?:OS|DBMS)$")) return false;
        if (clean.toLowerCase(Locale.ROOT).matches("^(?:short\\s*name|theory|practical|open|mandatory|additional|courses?|activity\\s*hour|day\\s*order|m[vw]eory|aoomonal|vanoatory|orev|practic).*")) return false;
        return !clean.matches("(?i)^(?:ff|sf|tf|gf|lh|cr|lab)\\s*-?\\s*\\d+[a-z]?$");
    }

    private static String cleanSuggestionFacultyName(String raw) {
        if (raw == null) return "";
        String s = ExcelImportService.sanitizeOcrFacultyText(raw);
        return ExcelImportService.isValidOcrFacultyToken(s) ? s : "";
    }

    private static String canonicalSuggestionStaffKey(String raw) {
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
            String sk = label.toUpperCase(Locale.ROOT) + "|" + deptCode + "|" + (sem != null ? sem : "");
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
                    ? s.getDepartment().getCode().trim().toUpperCase(Locale.ROOT)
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
            String sk = rawLabel.toUpperCase(Locale.ROOT) + "|" + deptCode + "|" + (sem != null ? sem : "");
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
                    ? t.getDepartment().getCode().trim().toUpperCase(Locale.ROOT)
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
                    String sk = subLabel.toUpperCase(Locale.ROOT) + "|" + secDept + "|" + (secSem != null ? secSem : "");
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
            String code = d.getCode() != null ? d.getCode().trim().toUpperCase(Locale.ROOT) : "";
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
            if (!seenSecNames.add(secName.toUpperCase(Locale.ROOT)))
                continue;

            String[] tokens = secName.split("\\s+");
            String dept = (s.getCourse() != null && s.getCourse().getDepartment() != null
                    && s.getCourse().getDepartment().getCode() != null)
                            ? s.getCourse().getDepartment().getCode().trim().toUpperCase(Locale.ROOT)
                            : (tokens.length >= 2 ? tokens[1].toUpperCase(Locale.ROOT) : "CSE");
            String year = toRomanYear(s, tokens);
            String secCode = (s.getSectionIdentifier() != null && !s.getSectionIdentifier().isBlank())
                    ? s.getSectionIdentifier().trim().toUpperCase(Locale.ROOT)
                    : (tokens.length >= 3 ? String.join(" ", Arrays.copyOfRange(tokens, 2, tokens.length)).toUpperCase(Locale.ROOT)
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

    // =========================================================================
    // PERIOD INTERCHANGE (MUTUAL PERIOD SWAP)
    // =========================================================================

    private static final String[] INTERCHANGE_TIMINGS = {
        "08.40 - 09.40", "09.40 - 10.40", "11.00 - 12.00", "12.00 - 01.00",
        "01.40 - 02.30", "02.30 - 03.20", "03.20 - 04.10"
    };

    private Clock collegeClock = Clock.system(ZoneId.of("Asia/Kolkata"));
    private static final ObjectMapper INTERCHANGE_JSON_MAPPER = new ObjectMapper();

    public void setCollegeClock(Clock clock) {
        this.collegeClock = clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    public LocalDate collegeToday() {
        return LocalDate.now(collegeClock);
    }

    public LocalTime collegeNowTime() {
        return LocalTime.now(collegeClock);
    }

    private static String resolveSectionSlotTimingLabel(Section section, com.smarttimetable.admin.entity.TimeSlot ts, int slotNum) {
        if (section != null && section.getTimetableLayoutJson() != null && !section.getTimetableLayoutJson().isBlank()) {
            try {
                JsonNode root = INTERCHANGE_JSON_MAPPER.readTree(section.getTimetableLayoutJson());
                JsonNode hdr = root.path("headers").path("P" + slotNum);
                if (hdr.isTextual() && !hdr.asText().isBlank()) {
                    return hdr.asText().trim();
                }
            } catch (Exception ignored) { /* ignored */ }
        }
        if (ts != null && ts.getStartTime() != null && !ts.getStartTime().isBlank()
                && ts.getEndTime() != null && !ts.getEndTime().isBlank()) {
            return ts.getStartTime().trim() + " - " + ts.getEndTime().trim();
        }
        return (slotNum >= 1 && slotNum <= INTERCHANGE_TIMINGS.length)
                ? INTERCHANGE_TIMINGS[slotNum - 1]
                : ("Period " + slotNum);
    }

    private static LocalTime parseCollegeClockTime(String rawTime) {
        if (rawTime == null || rawTime.isBlank()) return null;
        String norm = rawTime.trim().toUpperCase(Locale.ROOT).replace('.', ':');
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2})\\s*:\\s*(\\d{2})(?:\\s*(AM|PM))?")
                .matcher(norm);
        if (!m.find()) return null;
        int hour = Integer.parseInt(m.group(1));
        int minute = Integer.parseInt(m.group(2));
        String amPm = m.group(3);
        if (amPm != null) {
            if ("PM".equals(amPm) && hour < 12) hour += 12;
            else if ("AM".equals(amPm) && hour == 12) hour = 0;
        } else if (hour >= 1 && hour <= 6) {
            // Unmarked daytime college hours 01:00..06:59 correspond to afternoon PM (13:00..18:59)
            hour += 12;
        }
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return null;
        return LocalTime.of(hour, minute);
    }

    private static LocalTime resolvePeriodEndTime(Section section, com.smarttimetable.admin.entity.TimeSlot ts, int slotNum) {
        String label = resolveSectionSlotTimingLabel(section, ts, slotNum);
        if (label.contains("-")) {
            String[] parts = label.split("-");
            LocalTime parsed = parseCollegeClockTime(parts[parts.length - 1]);
            if (parsed != null) return parsed;
        }
        if (ts != null && ts.getEndTime() != null) {
            LocalTime parsed = parseCollegeClockTime(ts.getEndTime());
            if (parsed != null) return parsed;
        }
        if (slotNum >= 1 && slotNum <= INTERCHANGE_TIMINGS.length) {
            String[] parts = INTERCHANGE_TIMINGS[slotNum - 1].split("-");
            LocalTime parsed = parseCollegeClockTime(parts[parts.length - 1]);
            if (parsed != null) return parsed;
        }
        return LocalTime.of(16, 10);
    }

    private boolean hasPeriodEnded(LocalDate date, Section section, com.smarttimetable.admin.entity.TimeSlot ts, int slotNum) {
        if (date == null) return false;
        LocalDate today = collegeToday();
        if (date.isBefore(today)) return true;
        if (date.isAfter(today)) return false;
        LocalTime end = resolvePeriodEndTime(section, ts, slotNum);
        return collegeNowTime().isAfter(end);
    }

    private static String toInterchangeDayName(LocalDate date) {
        return date == null ? "" : date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    private static String resolveTeacherName(Teacher t) {
        if (t == null) return "";
        if (t.getDisplayName() != null && !t.getDisplayName().isBlank()) return t.getDisplayName().trim();
        String fn = t.getFirstName() != null ? t.getFirstName().trim() : "";
        String ln = (t.getLastName() != null && !".".equals(t.getLastName().trim())) ? t.getLastName().trim() : "";
        return (fn + " " + ln).trim();
    }

    public boolean matchesTeacherProfile(Teacher self, String candidateName) {
        if (self == null || candidateName == null || candidateName.isBlank()) return false;
        String candNorm = normalizeRequesterName(candidateName);
        if (candNorm.isEmpty()) return false;
        String dispNorm = normalizeRequesterName(resolveTeacherName(self));
        String fullNorm = normalizeRequesterName(
                ((self.getFirstName() != null ? self.getFirstName() : "") + " " +
                 (self.getLastName() != null && !".".equals(self.getLastName().trim()) ? self.getLastName() : "")).trim());
        if (!dispNorm.isEmpty() && samePersonTokens(candNorm, dispNorm)) return true;
        if (!fullNorm.isEmpty() && samePersonTokens(candNorm, fullNorm)) return true;
        return self.getEmployeeId() != null && self.getEmployeeId().trim().equalsIgnoreCase(candidateName.trim());
    }

    private static boolean samePersonTokens(String a, String b) {
        if (a.equals(b)) return true;
        String[] ta = a.replace(".", " ").trim().split("\\s+");
        String[] tb = b.replace(".", " ").trim().split("\\s+");
        if (ta.length == tb.length && ta.length >= 2) {
            Arrays.sort(ta);
            Arrays.sort(tb);
            return Arrays.equals(ta, tb);
        }
        return false;
    }

    private boolean entryMatchesTeacher(TimetableEntry e, Teacher self) {
        if (e == null || self == null) return false;
        if (e.getTeacher() != null && Objects.equals(e.getTeacher().getId(), self.getId())) return true;
        if (e.getAssignedFaculty() != null && matchesTeacherProfile(self, e.getAssignedFaculty())) return true;
        return e.getTeacher() != null && matchesTeacherProfile(self, resolveTeacherName(e.getTeacher()));
    }

    private Teacher resolveEntryTeacher(TimetableEntry e, List<Teacher> allTeachers) {
        if (e == null) return null;
        if (e.getTeacher() != null) return e.getTeacher();
        if (e.getAssignedFaculty() == null || e.getAssignedFaculty().isBlank()) return null;
        String assigned = e.getAssignedFaculty().trim();
        for (Teacher t : allTeachers) {
            if (matchesTeacherProfile(t, assigned)) return t;
        }
        return null;
    }

    private static String resolveEntryFacultyName(TimetableEntry e, Teacher resolvedTeacher) {
        if (e != null && e.getAssignedFaculty() != null && !e.getAssignedFaculty().isBlank()) {
            return e.getAssignedFaculty().trim();
        }
        return resolvedTeacher != null ? resolveTeacherName(resolvedTeacher) : "";
    }

    private static String resolveEntrySubjectName(TimetableEntry e) {
        if (e == null || e.getSubject() == null) return "";
        if (e.getSubject().getSubjectName() != null && !e.getSubject().getSubjectName().isBlank()) {
            return e.getSubject().getSubjectName().trim();
        }
        return e.getSubject().getSubjectCode() != null ? e.getSubject().getSubjectCode().trim() : "";
    }

    private static String resolveEntryVenueName(TimetableEntry e) {
        if (e == null) return "";
        if (e.getAssignedVenue() != null && !e.getAssignedVenue().isBlank()) return e.getAssignedVenue().trim();
        if (e.getClassroom() != null && e.getClassroom().getRoomNumber() != null) return e.getClassroom().getRoomNumber().trim();
        if (e.getLaboratory() != null && e.getLaboratory().getLabName() != null) return e.getLaboratory().getLabName().trim();
        return "";
    }

    private List<TimetableEntry> getActiveEntriesForDay(String dayName) {
        List<TimetableEntry> active = facultyTimetableSyncService != null
                ? facultyTimetableSyncService.filterActiveSemesterEntries(timetableRepo.findAll())
                : timetableRepo.findAll();
        return active.stream()
                .filter(e -> e.getSection() != null && e.getTimeSlot() != null
                        && e.getTimeSlot().getSlotNumber() != null
                        && e.getTimeSlot().getSlotNumber() >= 1 && e.getTimeSlot().getSlotNumber() <= 7
                        && dayName.equalsIgnoreCase(String.valueOf(e.getDay()).trim()))
                .toList();
    }

    public String resolveInterchangeHolidayReason(LocalDate date) {
        return resolveInterchangeHolidayReason(date, null);
    }

    public String resolveInterchangeHolidayReason(LocalDate date, String sectionName) {
        if (date == null) return null;
        if (academicCalendarService != null) {
            Optional<com.smarttimetable.admin.entity.AcademicCalendar> activeCal = academicCalendarService.getActiveCalendar();
            if (activeCal.isPresent()) {
                Map<String, Object> eval = (sectionName != null && !sectionName.isBlank())
                        ? academicCalendarService.evaluateWorkingDayForSection(activeCal.get(), date, sectionName)
                        : academicCalendarService.evaluateWorkingDay(activeCal.get(), date);
                if (!Boolean.TRUE.equals(eval.get("workingDay"))) {
                    String reason = String.valueOf(eval.getOrDefault("reason", "Holiday"));
                    return reason.isBlank() ? "Academic Calendar Holiday" : reason;
                }
                return null;
            }
        }
        if ("Sunday".equalsIgnoreCase(toInterchangeDayName(date))) {
            return "Sunday Holiday";
        }
        return null;
    }

    public Map<String, Object> getInterchangeDaySlots(Teacher actor, LocalDate targetDate) {
        LocalDate date = targetDate != null ? targetDate : collegeToday();
        LocalDate today = collegeToday();
        String dayName = toInterchangeDayName(date);
        if (date.isBefore(today)) {
            Map<String, Object> pastOut = new LinkedHashMap<>();
            pastOut.put("date", date.toString());
            pastOut.put("dayOfWeek", dayName);
            pastOut.put("isToday", false);
            pastOut.put("pastDateBlocked", true);
            pastOut.put("currentTime", collegeNowTime().withSecond(0).withNano(0).toString());
            pastOut.put("endedSlotsSkippedCount", 0);
            pastOut.put("allTodayPeriodsEnded", false);
            pastOut.put("facultyId", actor != null ? actor.getId() : null);
            pastOut.put("facultyName", actor != null ? resolveTeacherName(actor) : "");
            pastOut.put("mySlots", List.of());
            pastOut.put("peerSlotsBySection", Map.of());
            return pastOut;
        }
        List<Teacher> allTeachers = teacherRepo.findAll();
        List<TimetableEntry> dayEntries = getActiveEntriesForDay(dayName);

        List<PeriodInterchangeRequest> pendingOnDate = interchangeRepo != null
                ? interchangeRepo.findByDateOrderByCreatedAtDescIdDesc(date).stream()
                        .filter(r -> "PENDING".equalsIgnoreCase(r.getStatus()))
                        .toList()
                : List.of();
        List<Substitution> subsOnDate = substitutionRepo.findByDate(date).stream()
                .filter(s -> "APPROVED".equalsIgnoreCase(s.getApprovalStatus() != null ? s.getApprovalStatus() : "APPROVED"))
                .toList();

        List<Map<String, Object>> mySlots = new ArrayList<>();
        Map<String, List<Map<String, Object>>> peerSlotsBySection = new LinkedHashMap<>();
        int[] endedMySlotsCount = {0};
        int[] holidaySkippedCount = {0};
        String[] lastSectionHolidayReason = {null};

        if (actor != null) {
            dayEntries.stream()
                    .filter(e -> entryMatchesTeacher(e, actor))
                    .sorted(Comparator
                            .comparing((TimetableEntry e) -> e.getSection().getSectionName(), String.CASE_INSENSITIVE_ORDER)
                            .thenComparingInt(e -> e.getTimeSlot().getSlotNumber()))
                    .forEach(myEntry -> {
                        int slotNum = myEntry.getTimeSlot().getSlotNumber();
                        int pIdx = slotNum - 1;
                        Section secObj = myEntry.getSection();
                        String secName = secObj.getSectionName();
                        String secHolReason = resolveInterchangeHolidayReason(date, secName);
                        if (secHolReason != null) {
                            holidaySkippedCount[0]++;
                            lastSectionHolidayReason[0] = secHolReason;
                            return;
                        }
                        if (hasPeriodEnded(date, secObj, myEntry.getTimeSlot(), slotNum)) {
                            endedMySlotsCount[0]++;
                            return;
                        }
                        String slotTiming = resolveSectionSlotTimingLabel(secObj, myEntry.getTimeSlot(), slotNum);
                        Map<String, Object> slotMap = new LinkedHashMap<>();
                        slotMap.put("sectionId", secObj.getId());
                        slotMap.put("sectionName", secName);
                        slotMap.put("periodIndex", pIdx);
                        slotMap.put("periodNumber", slotNum);
                        slotMap.put("timing", slotTiming);
                        slotMap.put("endTime", resolvePeriodEndTime(secObj, myEntry.getTimeSlot(), slotNum).toString());
                        slotMap.put("subject", resolveEntrySubjectName(myEntry));
                        slotMap.put("venue", resolveEntryVenueName(myEntry));
                        mySlots.add(slotMap);

                        if (!peerSlotsBySection.containsKey(secName)) {
                            List<Map<String, Object>> peers = new ArrayList<>();
                            String secNorm = normalizeCoverageKeyPart(secName);
                            dayEntries.stream()
                                    .filter(pe -> secNorm.equals(normalizeCoverageKeyPart(pe.getSection().getSectionName())))
                                    .sorted(Comparator.comparingInt(pe -> pe.getTimeSlot().getSlotNumber()))
                                    .forEach(pe -> {
                                        Teacher peerT = resolveEntryTeacher(pe, allTeachers);
                                        String peerName = resolveEntryFacultyName(pe, peerT);
                                        if (peerName.isBlank()) return;
                                        boolean isSelf = entryMatchesTeacher(pe, actor)
                                                || (peerT != null && Objects.equals(peerT.getId(), actor.getId()));
                                        if (isSelf) return;

                                        int peerSlotNum = pe.getTimeSlot().getSlotNumber();
                                        int peerIdx = peerSlotNum - 1;
                                        if (hasPeriodEnded(date, secObj, pe.getTimeSlot(), peerSlotNum)) {
                                            return;
                                        }
                                        boolean alreadySubbed = subsOnDate.stream().anyMatch(s ->
                                                secNorm.equals(normalizeCoverageKeyPart(s.getSectionName()))
                                                && Objects.equals(s.getPeriodIndex(), peerIdx));
                                        boolean hasPending = pendingOnDate.stream().anyMatch(r ->
                                                secNorm.equals(normalizeCoverageKeyPart(r.getSectionName()))
                                                && (Objects.equals(r.getTargetPeriodIndex(), peerIdx) || Objects.equals(r.getRequesterPeriodIndex(), peerIdx)));

                                        // Check if peer is already scheduled in ANOTHER class during requester's slots
                                        List<Integer> busySlotsForPeer = new ArrayList<>();
                                        for (TimetableEntry otherClassEntry : dayEntries) {
                                            if (secNorm.equals(normalizeCoverageKeyPart(otherClassEntry.getSection().getSectionName()))) continue;
                                            boolean samePeer = (peerT != null && entryMatchesTeacher(otherClassEntry, peerT))
                                                    || matchesNameLoose(peerName, otherClassEntry.getAssignedFaculty());
                                            if (samePeer && otherClassEntry.getTimeSlot() != null) {
                                                busySlotsForPeer.add(otherClassEntry.getTimeSlot().getSlotNumber() - 1);
                                            }
                                        }

                                        Map<String, Object> pm = new LinkedHashMap<>();
                                        pm.put("sectionName", secName);
                                        pm.put("periodIndex", peerIdx);
                                        pm.put("periodNumber", peerSlotNum);
                                        pm.put("timing", resolveSectionSlotTimingLabel(secObj, pe.getTimeSlot(), peerSlotNum));
                                        pm.put("endTime", resolvePeriodEndTime(secObj, pe.getTimeSlot(), peerSlotNum).toString());
                                        pm.put("subject", resolveEntrySubjectName(pe));
                                        pm.put("venue", resolveEntryVenueName(pe));
                                        pm.put("teacherId", peerT != null ? peerT.getId() : null);
                                        pm.put("facultyName", peerName);
                                        pm.put("alreadySubstituted", alreadySubbed);
                                        pm.put("pendingRequest", hasPending);
                                        pm.put("busyOtherSectionPeriodIndices", busySlotsForPeer);
                                        peers.add(pm);
                                    });
                            peerSlotsBySection.put(secName, peers);
                        }
                    });
        }

        String globalHolidayReason = (mySlots.isEmpty() && holidaySkippedCount[0] == 0)
                ? resolveInterchangeHolidayReason(date)
                : null;
        boolean allSlotsHoliday = mySlots.isEmpty() && endedMySlotsCount[0] == 0
                && (holidaySkippedCount[0] > 0 || globalHolidayReason != null);
        String finalHolidayReason = holidaySkippedCount[0] > 0 ? lastSectionHolidayReason[0] : globalHolidayReason;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", date.toString());
        out.put("dayOfWeek", dayName);
        out.put("isToday", date.equals(collegeToday()));
        out.put("isHoliday", allSlotsHoliday);
        out.put("holidayReason", finalHolidayReason);
        out.put("holidaySkippedSlotsCount", holidaySkippedCount[0]);
        out.put("currentTime", collegeNowTime().withSecond(0).withNano(0).toString());
        out.put("endedSlotsSkippedCount", endedMySlotsCount[0]);
        out.put("allTodayPeriodsEnded", !allSlotsHoliday && date.equals(collegeToday()) && endedMySlotsCount[0] > 0 && mySlots.isEmpty());
        out.put("facultyId", actor != null ? actor.getId() : null);
        out.put("facultyName", actor != null ? resolveTeacherName(actor) : "");
        out.put("mySlots", mySlots);
        out.put("peerSlotsBySection", peerSlotsBySection);
        return out;
    }

    private static boolean matchesNameLoose(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) return false;
        return samePersonTokens(normalizeRequesterName(a), normalizeRequesterName(b));
    }

    @Transactional
    public PeriodInterchangeRequest createInterchangeRequest(
            Teacher requester,
            String actorUsername,
            boolean isAdmin,
            LocalDate date,
            String sectionName,
            Integer requesterPeriodIndex,
            Integer targetPeriodIndex,
            String reason) {
        if (interchangeRepo == null) {
            throw new IllegalStateException("Period interchange repository is unavailable.");
        }
        if (requester == null) {
            throw new IllegalArgumentException("Valid faculty profile is required to raise a period interchange request.");
        }
        if (date == null) {
            throw new IllegalArgumentException("Interchange date is required.");
        }
        if (date.isBefore(collegeToday())) {
            throw new IllegalArgumentException("Period interchange requests can only be raised for today or a future date.");
        }
        String dayName = toInterchangeDayName(date);
        String holidayReason = resolveInterchangeHolidayReason(date, sectionName);
        if (holidayReason != null) {
            throw new IllegalArgumentException("Period interchange is disabled on Academic Calendar holidays (" + holidayReason + ").");
        }
        if (sectionName == null || sectionName.isBlank()) {
            throw new IllegalArgumentException("Class section is required.");
        }
        if (requesterPeriodIndex == null || targetPeriodIndex == null
                || requesterPeriodIndex < 0 || requesterPeriodIndex > 6
                || targetPeriodIndex < 0 || targetPeriodIndex > 6) {
            throw new IllegalArgumentException("Valid period indices (Period 1 to Period 7) are required.");
        }
        if (requesterPeriodIndex.equals(targetPeriodIndex)) {
            throw new IllegalArgumentException("You must choose a different period in that class to interchange with.");
        }

        String secNorm = normalizeCoverageKeyPart(sectionName);
        Section section = sectionRepo.findAll().stream()
                .filter(s -> secNorm.equals(normalizeCoverageKeyPart(s.getSectionName())))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Class section not found: " + sectionName));
        String canonicalSecName = section.getSectionName();

        List<TimetableEntry> dayEntries = getActiveEntriesForDay(dayName);
        List<TimetableEntry> sectionDayEntries = dayEntries.stream()
                .filter(e -> Objects.equals(e.getSection().getId(), section.getId()))
                .toList();

        TimetableEntry reqEntry = sectionDayEntries.stream()
                .filter(e -> Objects.equals(e.getTimeSlot().getSlotNumber(), requesterPeriodIndex + 1))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No scheduled Period " + (requesterPeriodIndex + 1) + " found for " + canonicalSecName + " on " + dayName + "."));

        if (!isAdmin && !entryMatchesTeacher(reqEntry, requester)) {
            throw new SecurityException("You can only interchange your own assigned period in " + canonicalSecName + ".");
        }

        TimetableEntry tgtEntry = sectionDayEntries.stream()
                .filter(e -> Objects.equals(e.getTimeSlot().getSlotNumber(), targetPeriodIndex + 1))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No scheduled faculty period found at Period " + (targetPeriodIndex + 1) + " in " + canonicalSecName + " on " + dayName + "."));

        if (hasPeriodEnded(date, section, reqEntry.getTimeSlot(), requesterPeriodIndex + 1)) {
            throw new IllegalArgumentException("Period " + (requesterPeriodIndex + 1)
                    + " (" + resolveSectionSlotTimingLabel(section, reqEntry.getTimeSlot(), requesterPeriodIndex + 1)
                    + ") has already ended today. Period interchange is only allowed during the period or for upcoming/future periods.");
        }
        if (hasPeriodEnded(date, section, tgtEntry.getTimeSlot(), targetPeriodIndex + 1)) {
            throw new IllegalArgumentException("Target Period " + (targetPeriodIndex + 1)
                    + " (" + resolveSectionSlotTimingLabel(section, tgtEntry.getTimeSlot(), targetPeriodIndex + 1)
                    + ") has already ended today. Please select an upcoming period today or a future date.");
        }

        List<Teacher> allTeachers = teacherRepo.findAll();
        Teacher targetTeacher = resolveEntryTeacher(tgtEntry, allTeachers);
        String targetFacName = resolveEntryFacultyName(tgtEntry, targetTeacher);
        String requesterFacName = resolveTeacherName(requester);
        if (targetFacName.isBlank()) {
            throw new IllegalArgumentException("Period " + (targetPeriodIndex + 1) + " does not have an assigned faculty to interchange with.");
        }
        if ((targetTeacher != null && Objects.equals(targetTeacher.getId(), requester.getId()))
                || matchesTeacherProfile(requester, targetFacName)) {
            throw new IllegalArgumentException("Cannot interchange a period with yourself.");
        }

        // Cross-section collision checks on date's weekday
        for (TimetableEntry other : dayEntries) {
            if (Objects.equals(other.getSection().getId(), section.getId())) continue;
            int otherIdx = other.getTimeSlot().getSlotNumber() - 1;
            if (otherIdx == targetPeriodIndex && entryMatchesTeacher(other, requester)) {
                throw new IllegalStateException("Schedule conflict: " + requesterFacName
                        + " already teaches " + other.getSection().getSectionName()
                        + " at Period " + (targetPeriodIndex + 1) + " on " + dayName + ".");
            }
            boolean isTargetOther = (targetTeacher != null && entryMatchesTeacher(other, targetTeacher))
                    || matchesNameLoose(targetFacName, other.getAssignedFaculty());
            if (otherIdx == requesterPeriodIndex && isTargetOther) {
                throw new IllegalStateException("Schedule conflict: " + targetFacName
                        + " already teaches " + other.getSection().getSectionName()
                        + " at Period " + (requesterPeriodIndex + 1) + " on " + dayName + ".");
            }
        }

        if (findApprovedSubstitutionForSlot(date, canonicalSecName, requesterPeriodIndex) != null
                || findAcceptedCoverageForSlot(date, canonicalSecName, requesterPeriodIndex) != null
                || findApprovedSubstitutionForSlot(date, canonicalSecName, targetPeriodIndex) != null
                || findAcceptedCoverageForSlot(date, canonicalSecName, targetPeriodIndex) != null) {
            throw new IllegalStateException("One of the selected periods already has an approved substitution or coverage on " + date + ".");
        }

        boolean duplicatePending = interchangeRepo.findByDateOrderByCreatedAtDescIdDesc(date).stream()
                .filter(r -> "PENDING".equalsIgnoreCase(r.getStatus()))
                .filter(r -> secNorm.equals(normalizeCoverageKeyPart(r.getSectionName())))
                .anyMatch(r ->
                        Objects.equals(r.getRequesterPeriodIndex(), requesterPeriodIndex)
                        || Objects.equals(r.getTargetPeriodIndex(), targetPeriodIndex)
                        || Objects.equals(r.getRequesterPeriodIndex(), targetPeriodIndex)
                        || Objects.equals(r.getTargetPeriodIndex(), requesterPeriodIndex));
        if (duplicatePending) {
            throw new IllegalStateException("A pending period interchange request already involves one of these periods on " + date + ".");
        }

        PeriodInterchangeRequest req = new PeriodInterchangeRequest();
        req.setDate(date);
        req.setDay(dayName);
        req.setSectionName(canonicalSecName);
        req.setRequesterTeacherId(requester.getId());
        req.setRequesterFacultyName(requesterFacName);
        req.setRequesterPeriodIndex(requesterPeriodIndex);
        req.setRequesterSubject(resolveEntrySubjectName(reqEntry));
        req.setRequesterVenue(resolveEntryVenueName(reqEntry));
        req.setTargetTeacherId(targetTeacher != null ? targetTeacher.getId() : null);
        req.setTargetFacultyName(targetFacName);
        req.setTargetPeriodIndex(targetPeriodIndex);
        req.setTargetSubject(resolveEntrySubjectName(tgtEntry));
        req.setTargetVenue(resolveEntryVenueName(tgtEntry));
        req.setReason(reason != null && !reason.isBlank() ? reason.trim() : "Personal / Academic Adjustment");
        req.setStatus("PENDING");
        req.setRequestedBy(actorUsername);
        req.setCreatedAt(LocalDateTime.now(collegeClock));
        PeriodInterchangeRequest savedReq = interchangeRepo.save(req);
        saveInterchangeRequestNotification(savedReq);
        return savedReq;
    }

    public Map<String, Object> getInterchangeRequestsForActor(Teacher actor, boolean isAdmin) {
        List<PeriodInterchangeRequest> all = interchangeRepo != null
                ? interchangeRepo.findAllByOrderByCreatedAtDescIdDesc()
                : List.of();
        if (isAdmin) {
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("incoming", List.of());
            res.put("outgoing", List.of());
            res.put("all", all);
            return res;
        }
        if (actor == null) {
            return Map.of("incoming", List.of(), "outgoing", List.of(), "all", List.of());
        }
        List<PeriodInterchangeRequest> incoming = all.stream()
                .filter(r -> Objects.equals(r.getTargetTeacherId(), actor.getId())
                        || matchesTeacherProfile(actor, r.getTargetFacultyName()))
                .toList();
        List<PeriodInterchangeRequest> outgoing = all.stream()
                .filter(r -> Objects.equals(r.getRequesterTeacherId(), actor.getId())
                        || matchesTeacherProfile(actor, r.getRequesterFacultyName()))
                .toList();
        Set<Long> seenIds = new LinkedHashSet<>();
        List<PeriodInterchangeRequest> mine = new ArrayList<>();
        for (PeriodInterchangeRequest r : incoming) {
            if (seenIds.add(r.getId())) mine.add(r);
        }
        for (PeriodInterchangeRequest r : outgoing) {
            if (seenIds.add(r.getId())) mine.add(r);
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("incoming", incoming);
        res.put("outgoing", outgoing);
        res.put("all", mine);
        return res;
    }

    @Transactional
    public Map<String, Object> respondToInterchangeRequest(
            Long requestId,
            boolean approve,
            Teacher actor,
            String actorUsername,
            boolean isAdmin) {
        if (interchangeRepo == null) {
            throw new IllegalStateException("Period interchange repository is unavailable.");
        }
        PeriodInterchangeRequest req = interchangeRepo.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Interchange request not found."));
        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new IllegalStateException("Interchange request has already been " + req.getStatus() + ".");
        }
        if (!isAdmin) {
            boolean isTarget = actor != null && (Objects.equals(req.getTargetTeacherId(), actor.getId())
                    || matchesTeacherProfile(actor, req.getTargetFacultyName()));
            if (!isTarget) {
                throw new SecurityException("Only the requested faculty (" + req.getTargetFacultyName() + ") can accept or decline this period interchange.");
            }
        }

        LocalDateTime now = LocalDateTime.now(collegeClock);
        req.setRespondedAt(now);
        req.setRespondedBy(actorUsername);

        deletePendingInterchangeRequestNotifications(req);

        if (!approve) {
            req.setStatus("DECLINED");
            PeriodInterchangeRequest saved = interchangeRepo.save(req);
            saveInterchangeNotification(req, false);
            return Map.of("request", saved, "substitutions", List.of());
        }
        if (req.getRequesterPeriodIndex() == null || req.getTargetPeriodIndex() == null) {
            throw new IllegalArgumentException("Interchange request has invalid period indices.");
        }
        String holReason = resolveInterchangeHolidayReason(req.getDate(), req.getSectionName());
        if (holReason != null) {
            throw new IllegalStateException("Cannot accept period interchange on Academic Calendar holiday (" + holReason + ").");
        }
        if (findApprovedSubstitutionForSlot(req.getDate(), req.getSectionName(), req.getRequesterPeriodIndex()) != null
                || findApprovedSubstitutionForSlot(req.getDate(), req.getSectionName(), req.getTargetPeriodIndex()) != null) {
            throw new IllegalStateException("One of the selected periods already has an approved substitution on " + req.getDate() + ".");
        }

        String secNormCheck = normalizeCoverageKeyPart(req.getSectionName());
        Section secForCheck = sectionRepo.findAll().stream()
                .filter(s -> secNormCheck.equals(normalizeCoverageKeyPart(s.getSectionName())))
                .findFirst().orElse(null);
        List<TimetableEntry> secDayEntriesCheck = secForCheck != null
                ? getActiveEntriesForDay(req.getDay() != null ? req.getDay() : toInterchangeDayName(req.getDate())).stream()
                        .filter(e -> Objects.equals(e.getSection().getId(), secForCheck.getId()))
                        .toList()
                : List.of();
        com.smarttimetable.admin.entity.TimeSlot reqTs = secDayEntriesCheck.stream()
                .filter(e -> Objects.equals(e.getTimeSlot().getSlotNumber(), req.getRequesterPeriodIndex() + 1))
                .map(TimetableEntry::getTimeSlot).findFirst().orElse(null);
        com.smarttimetable.admin.entity.TimeSlot tgtTs = secDayEntriesCheck.stream()
                .filter(e -> Objects.equals(e.getTimeSlot().getSlotNumber(), req.getTargetPeriodIndex() + 1))
                .map(TimetableEntry::getTimeSlot).findFirst().orElse(null);
        if (hasPeriodEnded(req.getDate(), secForCheck, reqTs, req.getRequesterPeriodIndex() + 1)
                || hasPeriodEnded(req.getDate(), secForCheck, tgtTs, req.getTargetPeriodIndex() + 1)) {
            throw new IllegalArgumentException("Cannot accept period interchange because one of the selected periods on "
                    + req.getDate() + " has already ended.");
        }

        req.setStatus("ACCEPTED");
        PeriodInterchangeRequest savedReq = interchangeRepo.save(req);

        int reqPNum = req.getRequesterPeriodIndex() + 1;
        int tgtPNum = req.getTargetPeriodIndex() + 1;
        String baseNote = (req.getReason() != null && !req.getReason().isBlank()) ? " — " + req.getReason().trim() : "";

        // Slot A (originally requester's slot) -> covered by target faculty with target faculty's subject & venue
        Substitution subA = new Substitution();
        subA.setDate(req.getDate());
        subA.setSectionName(req.getSectionName());
        subA.setDay(req.getDay());
        subA.setPeriodIndex(req.getRequesterPeriodIndex());
        subA.setSubjectName(req.getTargetSubject());
        subA.setVenueName(req.getTargetVenue() != null && !req.getTargetVenue().isBlank() ? req.getTargetVenue() : req.getRequesterVenue());
        subA.setOriginalFaculty(req.getRequesterFacultyName());
        subA.setSubstituteFaculty(req.getTargetFacultyName());
        subA.setReason("Period Interchange Accepted (P" + reqPNum + " <-> P" + tgtPNum + ")" + baseNote);
        subA.setAssignedBy(actorUsername);
        subA.setAssignedAt(now);
        subA.setApprovalStatus("APPROVED");
        subA.setApprovedBy(actorUsername);
        subA.setApprovedAt(now);
        Substitution savedSubA = saveSubstitution(subA);

        // Slot B (originally target's slot) -> covered by requester faculty with requester faculty's subject & venue
        Substitution subB = new Substitution();
        subB.setDate(req.getDate());
        subB.setSectionName(req.getSectionName());
        subB.setDay(req.getDay());
        subB.setPeriodIndex(req.getTargetPeriodIndex());
        subB.setSubjectName(req.getRequesterSubject());
        subB.setVenueName(req.getRequesterVenue() != null && !req.getRequesterVenue().isBlank() ? req.getRequesterVenue() : req.getTargetVenue());
        subB.setOriginalFaculty(req.getTargetFacultyName());
        subB.setSubstituteFaculty(req.getRequesterFacultyName());
        subB.setReason("Period Interchange Accepted (P" + tgtPNum + " <-> P" + reqPNum + ")" + baseNote);
        subB.setAssignedBy(actorUsername);
        subB.setAssignedAt(now);
        subB.setApprovalStatus("APPROVED");
        subB.setApprovedBy(actorUsername);
        subB.setApprovedAt(now);
        Substitution savedSubB = saveSubstitution(subB);

        // Sync effective timetable overrides & period notifications for date-only swap
        syncTemporaryInterchangeOverrides(req, actorUsername, now);
        saveInterchangeNotification(req, true);

        return Map.of("request", savedReq, "substitutions", List.of(savedSubA, savedSubB));
    }

    @Transactional
    public PeriodInterchangeRequest cancelInterchangeRequest(Long requestId, Teacher actor, String actorUsername, boolean isAdmin) {
        if (interchangeRepo == null) {
            throw new IllegalStateException("Period interchange repository is unavailable.");
        }
        PeriodInterchangeRequest req = interchangeRepo.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Interchange request not found."));
        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new IllegalStateException("Only PENDING interchange requests can be cancelled.");
        }
        if (!isAdmin) {
            boolean isRequester = actor != null && (Objects.equals(req.getRequesterTeacherId(), actor.getId())
                    || matchesTeacherProfile(actor, req.getRequesterFacultyName()));
            if (!isRequester) {
                throw new SecurityException("Only the requesting faculty can cancel this period interchange request.");
            }
        }
        req.setStatus("CANCELLED");
        req.setRespondedBy(actorUsername);
        req.setRespondedAt(LocalDateTime.now(collegeClock));
        PeriodInterchangeRequest cancelled = interchangeRepo.save(req);
        deletePendingInterchangeRequestNotifications(cancelled);
        return cancelled;
    }

    private void syncTemporaryInterchangeOverrides(PeriodInterchangeRequest req, String actorUsername, LocalDateTime now) {
        if (tempChangeRepo == null || req == null) return;
        String secNorm = normalizeCoverageKeyPart(req.getSectionName());
        Section section = sectionRepo.findAll().stream()
                .filter(s -> secNorm.equals(normalizeCoverageKeyPart(s.getSectionName())))
                .findFirst().orElse(null);
        if (section == null) return;

        Teacher reqT = req.getRequesterTeacherId() != null ? teacherRepo.findById(req.getRequesterTeacherId()).orElse(null) : null;
        Teacher tgtT = req.getTargetTeacherId() != null ? teacherRepo.findById(req.getTargetTeacherId()).orElse(null) : null;
        int reqPNum = req.getRequesterPeriodIndex() + 1;
        int tgtPNum = req.getTargetPeriodIndex() + 1;
        String swapTag = "Period Interchange (P" + reqPNum + " <-> P" + tgtPNum + ")";

        createPublishedInterchangeTempRow(section, req.getDate(), req.getDay(), reqPNum,
                req.getRequesterSubject(), req.getTargetSubject(),
                reqT, req.getRequesterFacultyName(),
                tgtT, req.getTargetFacultyName(),
                req.getRequesterVenue(), req.getTargetVenue(),
                swapTag, actorUsername, now);

        createPublishedInterchangeTempRow(section, req.getDate(), req.getDay(), tgtPNum,
                req.getTargetSubject(), req.getRequesterSubject(),
                tgtT, req.getTargetFacultyName(),
                reqT, req.getRequesterFacultyName(),
                req.getTargetVenue(), req.getRequesterVenue(),
                swapTag, actorUsername, now);
    }

    private void createPublishedInterchangeTempRow(
            Section section,
            LocalDate date,
            String dayName,
            int periodNumber,
            String origSubjName,
            String updSubjName,
            Teacher origFac,
            String origFacName,
            Teacher replFac,
            String replFacName,
            String origVenue,
            String updVenue,
            String swapTag,
            String actorUsername,
            LocalDateTime now) {
        List<TemporaryTimetableChange> overlapping = tempChangeRepo.findOverlappingForSectionAndPeriod(
                section.getId(), periodNumber, date, date,
                List.of(TemporaryChangeStatus.PUBLISHED, TemporaryChangeStatus.PENDING_APPROVAL, TemporaryChangeStatus.DRAFT));
        for (TemporaryTimetableChange old : overlapping) {
            old.setStatus(TemporaryChangeStatus.CANCELLED);
            old.setCancelledAt(now);
            tempChangeRepo.save(old);
        }

        TemporaryTimetableChange tc = new TemporaryTimetableChange();
        tc.setSection(section);
        tc.setSectionName(section.getSectionName());
        if (section.getCourse() != null && section.getCourse().getDepartment() != null) {
            tc.setDepartment(section.getCourse().getDepartment());
        }
        tc.setChangeType(TemporaryChangeType.FACULTY_SUBSTITUTION);
        tc.setChangeDate(date);
        tc.setStartDate(date);
        tc.setEndDate(date);
        tc.setDayOfWeek(dayName);
        tc.setPeriodNumber(periodNumber);
        tc.setOriginalSubjectName(origSubjName);
        tc.setUpdatedSubjectName(updSubjName);
        tc.setOriginalFaculty(origFac);
        tc.setOriginalFacultyName(origFacName);
        tc.setReplacementFaculty(replFac);
        tc.setReplacementFacultyName(replFacName);
        tc.setOriginalVenueName(origVenue);
        tc.setUpdatedVenueName(updVenue != null && !updVenue.isBlank() ? updVenue : origVenue);
        tc.setReason(swapTag);
        tc.setDescription(swapTag + ": " + origFacName + " <-> " + replFacName + " (" + updSubjName + ")");
        tc.setStatus(TemporaryChangeStatus.PUBLISHED);
        tc.setApprovedBy(actorUsername);
        tc.setCreatedBy(actorUsername);
        tc.setPublishedAt(now);
        tempChangeRepo.save(tc);
    }

    private void deletePendingInterchangeRequestNotifications(PeriodInterchangeRequest req) {
        if (notificationRepo == null || req == null || req.getDate() == null) return;
        int reqP = (req.getRequesterPeriodIndex() != null ? req.getRequesterPeriodIndex() : 0) + 1;
        String secNorm = normalizeCoverageKeyPart(req.getSectionName());
        String reqFacNorm = normalizeRequesterName(req.getRequesterFacultyName());
        String tgtFacNorm = normalizeRequesterName(req.getTargetFacultyName());
        for (PeriodNotification existing : notificationRepo.findAll()) {
            if (!"interchange_request".equalsIgnoreCase(String.valueOf(existing.getSource()))) continue;
            if (!req.getDate().equals(existing.getDate())) continue;
            if (!secNorm.equals(normalizeCoverageKeyPart(existing.getSectionName()))) continue;
            if (existing.getPeriodIndex() != null && existing.getPeriodIndex() != reqP) continue;
            if (reqFacNorm.equals(normalizeRequesterName(existing.getOriginalFaculty()))
                    && tgtFacNorm.equals(normalizeRequesterName(existing.getStaff()))) {
                notificationRepo.delete(existing);
            }
        }
    }

    private void saveInterchangeRequestNotification(PeriodInterchangeRequest req) {
        if (notificationRepo == null || req == null) return;
        deletePendingInterchangeRequestNotifications(req);
        int reqP = req.getRequesterPeriodIndex() + 1;
        int tgtP = req.getTargetPeriodIndex() + 1;
        String noteSuffix = (req.getReason() != null && !req.getReason().isBlank()) ? " (" + req.getReason().trim() + ")" : "";
        PeriodNotification pn = new PeriodNotification();
        pn.setDate(req.getDate());
        pn.setDay(req.getDay());
        pn.setPeriodIndex(reqP);
        pn.setSectionName(req.getSectionName());
        pn.setOriginalFaculty(req.getRequesterFacultyName());
        pn.setStaff(req.getTargetFacultyName());
        pn.setReason("Period Interchange Request: " + req.getRequesterFacultyName() + " requested to swap Period "
                + reqP + " (" + req.getRequesterSubject() + ") with Period " + tgtP + " (" + req.getTargetSubject()
                + ") for " + req.getSectionName() + " on " + req.getDate() + noteSuffix + ".");
        pn.setSource("interchange_request");
        notificationRepo.save(pn);
    }

    private void saveInterchangeNotification(PeriodInterchangeRequest req, boolean accepted) {
        if (notificationRepo == null || req == null) return;
        int reqP = req.getRequesterPeriodIndex() + 1;
        int tgtP = req.getTargetPeriodIndex() + 1;
        PeriodNotification pn = new PeriodNotification();
        pn.setDate(req.getDate());
        pn.setDay(req.getDay());
        pn.setPeriodIndex(reqP);
        pn.setSectionName(req.getSectionName());
        pn.setOriginalFaculty(req.getRequesterFacultyName());
        pn.setStaff(req.getTargetFacultyName());
        pn.setReason(accepted
                ? ("Period Interchange Accepted on " + req.getDate() + " (" + req.getDay() + ", " + req.getSectionName()
                        + "): Period " + reqP + " handled by " + req.getTargetFacultyName() + " (" + req.getTargetSubject()
                        + ") <-> Period " + tgtP + " handled by " + req.getRequesterFacultyName() + " (" + req.getRequesterSubject() + ").")
                : ("Period Interchange Declined: " + req.getTargetFacultyName() + " declined your request to interchange Period "
                        + reqP + " (" + req.getRequesterSubject() + ") with Period " + tgtP + " (" + req.getTargetSubject()
                        + ") for " + req.getSectionName() + " on " + req.getDate() + "."));
        pn.setSource(accepted ? "interchange_accepted" : "interchange_declined");
        notificationRepo.save(pn);
    }
}
