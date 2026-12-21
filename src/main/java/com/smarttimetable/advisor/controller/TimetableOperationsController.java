package com.smarttimetable.advisor.controller;

import com.smarttimetable.faculty.entity.CoverageRequest;
import com.smarttimetable.admin.entity.CustomSubject;
import com.smarttimetable.admin.entity.CustomVenue;
import com.smarttimetable.faculty.entity.FacultyLeave;
import com.smarttimetable.faculty.entity.PeriodInterchangeRequest;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.faculty.entity.Substitution;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.advisor.entity.TimetableOverride;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.faculty.repository.CoverageRequestRepository;
import com.smarttimetable.faculty.repository.FacultyLeaveRepository;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import com.smarttimetable.faculty.repository.SubstitutionRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.student.service.EmailNotificationService;
import com.smarttimetable.faculty.service.FacultyTimetableSyncService;
import com.smarttimetable.advisor.service.TimetableOperationsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Locale;

@RestController
@RequestMapping("/api/operations")
@CrossOrigin(origins = "*")
public class TimetableOperationsController {

        @Autowired
        private TimetableOperationsService service;

        @Autowired
        private FacultyTimetableSyncService facultyTimetableSyncService;

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private TeacherRepository teacherRepository;

        @Autowired
        private SubstitutionRepository substitutionRepository;

        @Autowired
        private CoverageRequestRepository coverageRequestRepository;

        @Autowired(required = false)
        private PeriodNotificationRepository periodNotificationRepository;

        @Autowired(required = false)
        private FacultyLeaveRepository facultyLeaveRepository;

        @Autowired
        private EmailNotificationService emailNotificationService;

        @Autowired
        private com.smarttimetable.student.service.QuizVisibilityService quizVisibilityService;

        private Teacher resolveFacultyActor(Authentication authentication) {
                if (authentication == null)
                        return null;
                User u = userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null);
                if (u == null || u.getRole() != Role.ROLE_FACULTY)
                        return null;
                return teacherRepository.findByUserId(u.getId()).orElse(null);
        }

        private static boolean isFacultyRoleOnly(Authentication authentication) {
                if (authentication == null)
                        return false;
                boolean hasFac = authentication.getAuthorities().stream()
                                .anyMatch(a -> "ROLE_FACULTY".equals(a.getAuthority()));
                boolean hasAdm = authentication.getAuthorities().stream()
                                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                return hasFac && !hasAdm;
        }

        private static String stripHonorifics(String s) {
                return (s == null ? "" : s)
                                .replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "")
                                .replace(".", " ")
                                .trim()
                                .toLowerCase(Locale.ROOT)
                                .replaceAll("\\s+", " ");
        }

        private static boolean exactOrTokenMatch(String a, String b) {
                String na = stripHonorifics(a);
                String nb = stripHonorifics(b);
                if (na.isEmpty() || nb.isEmpty()) return false;
                if (na.equals(nb)) return true;
                String[] ta = na.split(" ");
                String[] tb = nb.split(" ");
                if (ta.length == tb.length && ta.length >= 2) {
                        java.util.Arrays.sort(ta);
                        java.util.Arrays.sort(tb);
                        return java.util.Arrays.equals(ta, tb);
                }
                return false;
        }

        private static boolean matchesTeacher(Teacher self, String candidateName) {
                if (self == null || candidateName == null || candidateName.isBlank())
                        return false;
                String normCand = candidateName.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
                String full = (((self.getFirstName() != null ? self.getFirstName() : "") + " " +
                                (self.getLastName() != null && !".".equals(self.getLastName().trim()) ? self.getLastName() : "")).trim())
                                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
                String disp = (self.getDisplayName() != null
                                ? self.getDisplayName().trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ")
                                : "");
                if (!full.isEmpty() && (normCand.equals(full) || exactOrTokenMatch(normCand, full)))
                        return true;
                if (!disp.isEmpty() && (normCand.equals(disp) || exactOrTokenMatch(normCand, disp)))
                        return true;
                return self.getEmployeeId() != null && normCand.equalsIgnoreCase(self.getEmployeeId().trim());
        }

        // Overrides
        @GetMapping("/overrides")
        @PreAuthorize("isAuthenticated()")
        public List<TimetableOverride> getOverrides() {
                return service.getAllOverrides();
        }

        @PostMapping("/overrides")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public TimetableOverride saveOverride(@RequestBody TimetableOverride override) {
                return service.saveOverride(override);
        }

        @DeleteMapping("/overrides/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public void deleteOverride(@PathVariable Long id) {
                service.deleteOverride(id);
        }

        @DeleteMapping("/overrides/all")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        public void deleteAllOverrides() {
                service.deleteAllOverrides();
        }

        // Substitutions
        @GetMapping("/substitutions")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
        public List<Substitution> getSubstitutions() {
                return service.getAllSubstitutions();
        }

        @PostMapping("/substitutions")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> saveSubstitution(@RequestBody Substitution sub, Authentication authentication) {
                if (sub.getDate() == null || sub.getSectionName() == null || sub.getSectionName().isBlank()
                                || sub.getDay() == null || sub.getDay().isBlank() || sub.getPeriodIndex() == null
                                || sub.getPeriodIndex() < 0 || sub.getPeriodIndex() > 6) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Date, day, sectionName, and valid periodIndex (0..6) are required."));
                }
                String holidayReason = service.resolveInterchangeHolidayReason(sub.getDate(), sub.getSectionName());
                if (holidayReason != null) {
                        return ResponseEntity.badRequest().body(Map.of("error",
                                        "Substitution is disabled on Academic Calendar holidays (" + holidayReason + ")."));
                }
                if (isFacultyRoleOnly(authentication)) {
                        Teacher self = resolveFacultyActor(authentication);
                        String targetOrig = sub.getOriginalFaculty();
                        if (sub.getId() != null) {
                                Substitution dbSub = substitutionRepository.findById(sub.getId()).orElse(null);
                                if (dbSub != null) targetOrig = dbSub.getOriginalFaculty();
                        }
                        if (self == null || !matchesTeacher(self, targetOrig)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error",
                                                                "Faculty can only arrange substitution for their own periods."));
                        }
                        sub.setApprovalStatus("PENDING");
                        sub.setApprovedBy(null);
                        sub.setApprovedAt(null);
                        sub.setApprovalRemarks(null);
                } else {
                        sub.setApprovalStatus("APPROVED");
                        sub.setApprovedBy(authentication != null ? authentication.getName() : "admin");
                        sub.setApprovedAt(java.time.LocalDateTime.now());
                }
                try {
                        return ResponseEntity.ok(service.saveSubstitution(sub));
                } catch (IllegalStateException ex) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
                }
        }

        @PostMapping("/substitutions/{id}/approve")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        @org.springframework.transaction.annotation.Transactional
        public ResponseEntity<?> approveSubstitution(
                        @PathVariable Long id,
                        @RequestBody(required = false) Map<String, Object> body,
                        Authentication authentication) {
                Substitution sub = substitutionRepository.findById(id).orElse(null);
                if (sub == null) {
                        return ResponseEntity.notFound().build();
                }
                if ("APPROVED".equalsIgnoreCase(sub.getApprovalStatus())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This substitution request is already approved."));
                }
                String adminName = authentication != null ? authentication.getName() : "admin";
                String remarks = body != null && body.get("remarks") != null ? body.get("remarks").toString().trim() : "";
                sub.setApprovalStatus("APPROVED");
                sub.setApprovedBy(adminName);
                sub.setApprovedAt(java.time.LocalDateTime.now());
                if (!remarks.isEmpty()) sub.setApprovalRemarks(remarks);
                Substitution saved = substitutionRepository.save(sub);
                int dismissedCount = service.dismissCompetingCoverageAndSubstitutions(
                                saved.getDate(), saved.getSectionName(), saved.getPeriodIndex(),
                                null, saved.getId(), saved.getSubstituteFaculty());

                if (sub.getDate() != null && sub.getOriginalFaculty() != null && !sub.getOriginalFaculty().isBlank()) {
                        service.replaceLeaveDecisionNotifications(sub.getDate(), sub.getDate(), sub.getOriginalFaculty());
                        int pNum = (sub.getPeriodIndex() != null ? sub.getPeriodIndex() : 0) + 1;
                        String secName = sub.getSectionName() != null ? sub.getSectionName().trim() : "";
                        String subFac = sub.getSubstituteFaculty() != null && !sub.getSubstituteFaculty().isBlank()
                                ? sub.getSubstituteFaculty().trim()
                                : "Substitute";
                        PeriodNotification notif = new PeriodNotification();
                        notif.setDate(sub.getDate());
                        notif.setDay(sub.getDay());
                        notif.setPeriodIndex(pNum);
                        notif.setSectionName(secName);
                        notif.setOriginalFaculty(sub.getOriginalFaculty());
                        notif.setStaff(sub.getOriginalFaculty());
                        notif.setReason("Your Leave / Sub Form approved by Admin (" + sub.getDate()
                                        + ") has been updated — Period " + pNum
                                        + (secName.isEmpty() ? "" : " (" + secName + ")")
                                        + " covered by " + subFac + "."
                                        + (remarks.isEmpty() ? "" : " Note: " + remarks));
                        notif.setSource("leave_approved");
                        service.savePeriodNotification(notif);
                }
                if (dismissedCount > 0) {
                        return ResponseEntity.ok(Map.of(
                                        "substitution", saved,
                                        "approvalStatus", "APPROVED",
                                        "dismissedCompetingCount", dismissedCount));
                }
                return ResponseEntity.ok(saved);
        }

        @PostMapping("/substitutions/{id}/reject")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        public ResponseEntity<?> rejectSubstitution(
                        @PathVariable Long id,
                        @RequestBody(required = false) Map<String, Object> body,
                        Authentication authentication) {
                Substitution sub = substitutionRepository.findById(id).orElse(null);
                if (sub == null) {
                        return ResponseEntity.notFound().build();
                }
                if ("APPROVED".equalsIgnoreCase(sub.getApprovalStatus())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This substitution request is already approved."));
                }
                String adminName = authentication != null ? authentication.getName() : "admin";
                String remarks = body != null && body.get("remarks") != null ? body.get("remarks").toString().trim() : "";
                sub.setApprovalStatus("REJECTED");
                sub.setApprovedBy(adminName);
                sub.setApprovedAt(java.time.LocalDateTime.now());
                if (!remarks.isEmpty()) sub.setApprovalRemarks(remarks);
                return ResponseEntity.ok(substitutionRepository.save(sub));
        }

        @DeleteMapping("/substitutions/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        @org.springframework.transaction.annotation.Transactional
        public ResponseEntity<?> deleteSubstitution(@PathVariable Long id, Authentication authentication) {
                Substitution sub = substitutionRepository.findById(id).orElse(null);
                if (sub == null) {
                        return ResponseEntity.notFound().build();
                }
                if ("APPROVED".equalsIgnoreCase(sub.getApprovalStatus())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This substitution request is already approved."));
                }
                if (isFacultyRoleOnly(authentication)
                                && !matchesTeacher(resolveFacultyActor(authentication), sub.getOriginalFaculty())) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                        .body(Map.of("error", "Faculty can only cancel their own substitutions."));
                }
                service.deleteSubstitution(id);
                if (periodNotificationRepository != null && sub.getDate() != null) {
                        int periodNum = sub.getPeriodIndex() != null ? sub.getPeriodIndex() + 1 : -1;
                        String subSec = sub.getSectionName() != null ? sub.getSectionName().trim() : "";
                        String subFac = sub.getSubstituteFaculty() != null ? sub.getSubstituteFaculty().trim() : "";
                        for (PeriodNotification n : periodNotificationRepository.findAll()) {
                                if (!sub.getDate().equals(n.getDate())) continue;
                                if (!"substitution".equalsIgnoreCase(String.valueOf(n.getSource()))
                                                && !"sub_approved".equalsIgnoreCase(String.valueOf(n.getSource()))) continue;
                                if (periodNum > 0 && n.getPeriodIndex() != null && n.getPeriodIndex() != periodNum) continue;
                                boolean secMatches = !subSec.isEmpty() && n.getSectionName() != null
                                                && subSec.equalsIgnoreCase(n.getSectionName().trim());
                                boolean facMatches = !subFac.isEmpty() && n.getStaff() != null
                                                && subFac.equalsIgnoreCase(n.getStaff().trim());
                                if (secMatches && facMatches) {
                                        periodNotificationRepository.delete(n);
                                }
                        }
                }
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/substitutions/clear-history")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        @org.springframework.transaction.annotation.Transactional
        public ResponseEntity<?> clearSubstitutionHistory(
                        @RequestBody(required = false) Map<String, Object> payload) {
                Map<String, Object> body = payload != null ? payload : Map.of();
                String scope = body.get("scope") != null ? body.get("scope").toString().trim().toUpperCase(Locale.ROOT) : "ALL";
                String roleScope = body.get("roleScope") != null ? body.get("roleScope").toString().trim().toUpperCase(Locale.ROOT) : "ALL";
                String facultyName = body.get("facultyName") != null ? body.get("facultyName").toString().trim() : "";
                boolean clearLeaves = Boolean.TRUE.equals(body.get("clearFacultyLeaves"))
                                || "true".equalsIgnoreCase(String.valueOf(body.get("clearFacultyLeaves")));

                Teacher targetTeacher = null;
                if (body.get("teacherId") != null && !String.valueOf(body.get("teacherId")).isBlank()) {
                        try {
                                Long tId = Long.valueOf(String.valueOf(body.get("teacherId")).trim());
                                targetTeacher = teacherRepository.findById(tId).orElse(null);
                        } catch (NumberFormatException ignored) {
                                return ResponseEntity.badRequest().body(Map.of("error", "Invalid teacherId."));
                        }
                }
                if (!"ALL".equals(scope) && targetTeacher == null && facultyName.isBlank()) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Target faculty is required for non-ALL scope."));
                }

                java.time.LocalDate fromDate = null;
                java.time.LocalDate toDate = null;
                try {
                        if (body.get("fromDate") != null && !String.valueOf(body.get("fromDate")).isBlank()) {
                                fromDate = java.time.LocalDate.parse(String.valueOf(body.get("fromDate")).trim());
                        }
                        if (body.get("toDate") != null && !String.valueOf(body.get("toDate")).isBlank()) {
                                toDate = java.time.LocalDate.parse(String.valueOf(body.get("toDate")).trim());
                        }
                } catch (java.time.format.DateTimeParseException ignored) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format. Expected YYYY-MM-DD."));
                }
                if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
                        return ResponseEntity.badRequest().body(Map.of("error", "From Date cannot be after To Date."));
                }

                boolean isAllFaculty = "ALL".equals(scope);

                int deletedSubstitutions = 0;
                for (Substitution sub : substitutionRepository.findAll()) {
                        java.time.LocalDate d = sub.getDate();
                        if (fromDate != null && (d == null || d.isBefore(fromDate))) continue;
                        if (toDate != null && (d == null || d.isAfter(toDate))) continue;

                        boolean facMatch;
                        if (isAllFaculty) {
                                facMatch = true;
                        } else {
                                boolean matchOrig = matchesFacultyFilter(targetTeacher, facultyName, sub.getOriginalFaculty());
                                boolean matchSub = matchesFacultyFilter(targetTeacher, facultyName, sub.getSubstituteFaculty());
                                if ("COVERED_BY".equals(roleScope)) {
                                        facMatch = matchSub;
                                } else if ("COVERED_FOR".equals(roleScope)) {
                                        facMatch = matchOrig;
                                } else {
                                        facMatch = matchOrig || matchSub;
                                }
                        }
                        if (facMatch) {
                                substitutionRepository.delete(sub);
                                deletedSubstitutions++;
                        }
                }

                int deletedCoverageRequests = 0;
                for (CoverageRequest req : coverageRequestRepository.findAll()) {
                        java.time.LocalDate d = req.getDate();
                        if (fromDate != null && (d == null || d.isBefore(fromDate))) continue;
                        if (toDate != null && (d == null || d.isAfter(toDate))) continue;
                        if (!clearLeaves && !"ACCEPTED".equalsIgnoreCase(String.valueOf(req.getStatus()))) continue;

                        boolean facMatch = isAllFaculty
                                        || matchesFacultyFilter(targetTeacher, facultyName, req.getAbsentStaff())
                                        || matchesFacultyFilter(targetTeacher, facultyName, req.getRequestedBy());
                        if (facMatch) {
                                coverageRequestRepository.delete(req);
                                deletedCoverageRequests++;
                        }
                }

                int deletedNotifications = 0;
                if (periodNotificationRepository != null) {
                        for (PeriodNotification n : periodNotificationRepository.findAll()) {
                                java.time.LocalDate d = n.getDate();
                                if (fromDate != null && (d == null || d.isBefore(fromDate))) continue;
                                if (toDate != null && (d == null || d.isAfter(toDate))) continue;
                                String src = n.getSource() != null ? n.getSource().trim().toLowerCase(Locale.ROOT) : "";
                                boolean isTargetSource = "substitution".equals(src)
                                                || "sub_approved".equals(src)
                                                || (clearLeaves && ("leave".equals(src) || "leave_approved".equals(src) || "leave_rejected".equals(src)));
                                if (!isTargetSource) continue;

                                boolean facMatch = isAllFaculty
                                                || matchesFacultyFilter(targetTeacher, facultyName, n.getOriginalFaculty())
                                                || matchesFacultyFilter(targetTeacher, facultyName, n.getStaff());
                                if (facMatch) {
                                        periodNotificationRepository.delete(n);
                                        deletedNotifications++;
                                }
                        }
                }

                int deletedLeaves = 0;
                if (clearLeaves && facultyLeaveRepository != null) {
                        for (FacultyLeave lv : facultyLeaveRepository.findAll()) {
                                java.time.LocalDate d = lv.getDate();
                                if (fromDate != null && (d == null || d.isBefore(fromDate))) continue;
                                if (toDate != null && (d == null || d.isAfter(toDate))) continue;
                                boolean facMatch = isAllFaculty
                                                || (targetTeacher != null && lv.getTeacher() != null
                                                                && java.util.Objects.equals(targetTeacher.getId(), lv.getTeacher().getId()))
                                                || (lv.getTeacher() != null && (matchesFacultyFilter(targetTeacher, facultyName, lv.getTeacher().getName())
                                                                || matchesFacultyFilter(targetTeacher, facultyName, lv.getTeacher().getDisplayName())));
                                if (facMatch) {
                                        facultyLeaveRepository.delete(lv);
                                        deletedLeaves++;
                                }
                        }
                }

                return ResponseEntity.ok(Map.of(
                                "deletedSubstitutions", deletedSubstitutions,
                                "deletedCoverageRequests", deletedCoverageRequests,
                                "deletedNotifications", deletedNotifications,
                                "deletedLeaves", deletedLeaves,
                                "scope", isAllFaculty ? "ALL" : "FACULTY"));
        }

        private static String normalizeFacultyName(String raw) {
                return stripHonorifics(raw).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        }

        private static boolean matchesFacultyFilter(Teacher targetTeacher, String fallbackName, String candidate) {
                if (candidate == null || candidate.isBlank()) return false;
                if (targetTeacher != null && matchesTeacher(targetTeacher, candidate)) return true;
                if (fallbackName == null || fallbackName.isBlank()) return false;
                String a = normalizeFacultyName(fallbackName);
                String b = normalizeFacultyName(candidate);
                return !a.isEmpty() && !b.isEmpty() && a.equals(b);
        }

        // Coverage
        @GetMapping("/coverage")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public List<CoverageRequest> getCoverageRequests() {
                return service.getAllCoverageRequests();
        }

        @PostMapping("/coverage")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> saveCoverageRequest(@RequestBody CoverageRequest req, Authentication authentication) {
                if (req.getDate() == null || req.getSectionName() == null || req.getSectionName().isBlank()
                                || req.getDay() == null || req.getDay().isBlank() || req.getPeriodIndex() == null
                                || req.getPeriodIndex() < 0 || req.getPeriodIndex() > 6) {
                        return ResponseEntity.badRequest().body(Map.of("error", "A date, section, day, and valid period are required."));
                }
                if (isFacultyRoleOnly(authentication)) {
                        Teacher self = resolveFacultyActor(authentication);
                        String status = req.getStatus() != null && !req.getStatus().isBlank() ? req.getStatus().trim().toUpperCase(Locale.ROOT) : "OPEN";
                        if (!"OPEN".equals(status) && !"REQUESTED".equals(status)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Faculty can only submit OPEN or REQUESTED coverage entries."));
                        }
                        String actorName = "REQUESTED".equals(status) ? req.getRequestedBy() : req.getAbsentStaff();
                        CoverageRequest dbReq = req.getId() != null
                                        ? coverageRequestRepository.findById(req.getId()).orElse(null)
                                        : null;
                        if (dbReq != null) {
                                if (!"REQUESTED".equals(status)) {
                                        actorName = dbReq.getAbsentStaff();
                                } else {
                                        // Volunteers can only claim an existing request; preserve requester's slot/staff metadata
                                        req.setAbsentStaff(dbReq.getAbsentStaff());
                                        req.setDay(dbReq.getDay());
                                        req.setSubjectName(dbReq.getSubjectName());
                                        req.setVenueName(dbReq.getVenueName());
                                        req.setReason(dbReq.getReason());
                                }
                        }
                        if (!matchesTeacher(self, actorName)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Faculty can only update coverage requests involving their own periods."));
                        }
                        req.setStatus(status);
                } else if (req.getStatus() == null || req.getStatus().isBlank()) {
                        req.setStatus("OPEN");
                }
                if ("REQUESTED".equalsIgnoreCase(req.getStatus())) {
                        Substitution alreadyApproved = service.findApprovedSubstitutionForSlot(
                                        req.getDate(), req.getSectionName(), req.getPeriodIndex());
                        CoverageRequest alreadyAccepted = service.findAcceptedCoverageForSlot(
                                        req.getDate(), req.getSectionName(), req.getPeriodIndex());
                        if (alreadyApproved != null || alreadyAccepted != null) {
                                String takenBy = alreadyApproved != null ? alreadyApproved.getSubstituteFaculty() : alreadyAccepted.getRequestedBy();
                                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                                                "error", "Period " + (req.getPeriodIndex() + 1) + " (" + req.getSectionName()
                                                                + ") is already approved for " + (takenBy != null ? takenBy : "another faculty") + "."));
                        }
                }
                try {
                        return ResponseEntity.ok(service.saveCoverageRequest(req));
                } catch (IllegalStateException ex) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
                }
        }

        @DeleteMapping("/coverage/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> deleteCoverageRequest(@PathVariable Long id, Authentication authentication) {
                CoverageRequest request = coverageRequestRepository.findById(id).orElse(null);
                if (request == null) {
                        return ResponseEntity.notFound().build();
                }
                if (isFacultyRoleOnly(authentication)
                                && (!matchesTeacher(resolveFacultyActor(authentication), request.getAbsentStaff())
                                                || !"OPEN".equalsIgnoreCase(request.getStatus()))) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                        .body(Map.of("error", "Faculty can only cancel their own open leave requests."));
                }
                service.deleteCoverageRequest(id);
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/coverage/{id}/approve")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        @org.springframework.transaction.annotation.Transactional
        public ResponseEntity<?> approveCoverageRequest(
                        @PathVariable Long id,
                        @RequestBody(required = false) Map<String, Object> body,
                        Authentication authentication) {
                CoverageRequest req = coverageRequestRepository.findById(id).orElse(null);
                if (req == null) {
                        return ResponseEntity.notFound().build();
                }
                if ("ACCEPTED".equalsIgnoreCase(req.getStatus())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This coverage request is already approved."));
                }
                if (req.getRequestedBy() == null || req.getRequestedBy().isBlank()) {
                        return ResponseEntity.badRequest().body(Map.of("error", "No requesting substitute faculty found on this coverage period."));
                }
                Substitution existingApprovedSub = service.findApprovedSubstitutionForSlot(
                                req.getDate(), req.getSectionName(), req.getPeriodIndex());
                if (existingApprovedSub != null) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                                        "error", "Period " + ((req.getPeriodIndex() != null ? req.getPeriodIndex() : 0) + 1)
                                                        + " (" + req.getSectionName() + ") is already approved for "
                                                        + (existingApprovedSub.getSubstituteFaculty() != null ? existingApprovedSub.getSubstituteFaculty() : "another faculty") + "."));
                }
                String adminName = authentication != null ? authentication.getName() : "admin";
                String remarks = body != null && body.get("remarks") != null ? body.get("remarks").toString().trim() : "";
                java.time.LocalDateTime now = java.time.LocalDateTime.now();

                req.setStatus("ACCEPTED");
                req.setDecidedAt(now);
                CoverageRequest savedReq = coverageRequestRepository.save(req);

                Substitution sub = new Substitution();
                sub.setDate(req.getDate());
                sub.setSectionName(req.getSectionName());
                sub.setDay(req.getDay());
                sub.setPeriodIndex(req.getPeriodIndex());
                sub.setSubjectName(req.getSubjectName());
                sub.setVenueName(req.getVenueName());
                sub.setOriginalFaculty(req.getAbsentStaff());
                sub.setSubstituteFaculty(req.getRequestedBy());
                sub.setReason(req.getReason());
                sub.setAssignedBy(adminName);
                sub.setAssignedAt(now);
                sub.setApprovalStatus("APPROVED");
                sub.setApprovedBy(adminName);
                sub.setApprovedAt(now);
                if (!remarks.isEmpty()) sub.setApprovalRemarks(remarks);
                Substitution savedSub = service.saveSubstitution(sub);
                int dismissedCompeting = service.dismissCompetingCoverageAndSubstitutions(
                                req.getDate(), req.getSectionName(), req.getPeriodIndex(),
                                savedReq.getId(), savedSub.getId(), req.getRequestedBy());

                if (periodNotificationRepository != null && req.getDate() != null) {
                        int pNum = req.getPeriodIndex() != null ? req.getPeriodIndex() + 1 : 0;
                        String secName = req.getSectionName() != null ? req.getSectionName().trim() : "";
                        String dayLabel = req.getDay() != null && !req.getDay().isBlank() ? req.getDay()
                                        : req.getDate().getDayOfWeek().name().charAt(0) + req.getDate().getDayOfWeek().name().substring(1).toLowerCase(Locale.ROOT);

                        // Remove stale open/leave alert for this specific slot
                        if (pNum > 0 && !secName.isEmpty()) {
                                for (PeriodNotification n : periodNotificationRepository.findAll()) {
                                        if (req.getDate().equals(n.getDate())
                                                        && "leave".equalsIgnoreCase(String.valueOf(n.getSource()))
                                                        && n.getPeriodIndex() != null
                                                        && n.getPeriodIndex() == pNum
                                                        && n.getSectionName() != null
                                                        && secName.equalsIgnoreCase(n.getSectionName().trim())) {
                                                periodNotificationRepository.delete(n);
                                        }
                                }
                        }

                        // Substitution alert visible to absent faculty, substitute faculty, and handling class students
                        PeriodNotification subNotif = new PeriodNotification();
                        subNotif.setDate(req.getDate());
                        subNotif.setDay(dayLabel);
                        subNotif.setPeriodIndex(pNum > 0 ? pNum : 1);
                        subNotif.setSectionName(secName);
                        subNotif.setOriginalFaculty(req.getAbsentStaff());
                        subNotif.setStaff(req.getRequestedBy());
                        subNotif.setReason(req.getReason() != null && !req.getReason().isBlank()
                                        ? req.getReason()
                                        : "Substitution approved by Admin");
                        subNotif.setSource("substitution");
                        service.savePeriodNotification(subNotif);

                        // Targeted return alert for absent faculty (replaces any prior leave form alert with latest updated message)
                        if (req.getAbsentStaff() != null && !req.getAbsentStaff().isBlank()) {
                                service.replaceLeaveDecisionNotifications(req.getDate(), req.getDate(), req.getAbsentStaff());
                                PeriodNotification leaveApp = new PeriodNotification();
                                leaveApp.setDate(req.getDate());
                                leaveApp.setDay(dayLabel);
                                leaveApp.setPeriodIndex(pNum > 0 ? pNum : 0);
                                leaveApp.setSectionName(secName);
                                leaveApp.setOriginalFaculty(req.getAbsentStaff());
                                leaveApp.setStaff(req.getAbsentStaff());
                                leaveApp.setReason("Your Leave / Sub Form approved by Admin (" + req.getDate()
                                                + ") has been updated — Period " + pNum
                                                + (secName.isEmpty() ? "" : " (" + secName + ")")
                                                + " covered by " + req.getRequestedBy() + "."
                                                + (remarks.isEmpty() ? "" : " Note: " + remarks));
                                leaveApp.setSource("leave_approved");
                                service.savePeriodNotification(leaveApp);
                        }

                        // Targeted return alert for requesting substitute faculty
                        PeriodNotification subApp = new PeriodNotification();
                        subApp.setDate(req.getDate());
                        subApp.setDay(dayLabel);
                        subApp.setPeriodIndex(pNum > 0 ? pNum : 0);
                        subApp.setSectionName(secName);
                        subApp.setOriginalFaculty(req.getAbsentStaff());
                        subApp.setStaff(req.getRequestedBy());
                        subApp.setReason("Your coverage request for Period " + pNum + (secName.isEmpty() ? "" : " (" + secName + ")")
                                        + " on " + req.getDate() + " is approved by Admin."
                                        + (remarks.isEmpty() ? "" : " Note: " + remarks));
                        subApp.setSource("sub_approved");
                        service.savePeriodNotification(subApp);
                }

                return ResponseEntity.ok(Map.of(
                                "approvalStatus", "APPROVED",
                                "coverage", savedReq,
                                "substitution", savedSub,
                                "dismissedCompetingCount", dismissedCompeting));
        }

        @PostMapping("/coverage/{id}/reject")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        public ResponseEntity<?> rejectCoverageRequest(
                        @PathVariable Long id,
                        @RequestBody(required = false) Map<String, Object> body) {
                CoverageRequest req = coverageRequestRepository.findById(id).orElse(null);
                if (req == null) {
                        return ResponseEntity.notFound().build();
                }
                if ("ACCEPTED".equalsIgnoreCase(req.getStatus())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT)
                                        .body(Map.of("error", "Accepted coverage request cannot be rejected once substitution is approved."));
                }
                String prevRequester = req.getRequestedBy();
                String remarks = body != null && body.get("remarks") != null ? body.get("remarks").toString().trim() : "";

                req.setStatus("OPEN");
                req.setRequestedBy(null);
                req.setRequestedAt(null);
                req.setDeclinedAt(java.time.LocalDateTime.now());
                CoverageRequest savedReq = coverageRequestRepository.save(req);

                if (periodNotificationRepository != null && prevRequester != null && !prevRequester.isBlank() && req.getDate() != null) {
                        int pNum = req.getPeriodIndex() != null ? req.getPeriodIndex() + 1 : 0;
                        String secName = req.getSectionName() != null ? req.getSectionName().trim() : "";
                        String dayLabel = req.getDay() != null && !req.getDay().isBlank() ? req.getDay()
                                        : req.getDate().getDayOfWeek().name().charAt(0) + req.getDate().getDayOfWeek().name().substring(1).toLowerCase(Locale.ROOT);

                        PeriodNotification rejNotif = new PeriodNotification();
                        rejNotif.setDate(req.getDate());
                        rejNotif.setDay(dayLabel);
                        rejNotif.setPeriodIndex(pNum > 0 ? pNum : 0);
                        rejNotif.setSectionName(secName);
                        rejNotif.setOriginalFaculty(req.getAbsentStaff());
                        rejNotif.setStaff(prevRequester);
                        rejNotif.setReason("Your coverage request for Period " + pNum + (secName.isEmpty() ? "" : " (" + secName + ")")
                                        + " on " + req.getDate() + " was declined by Admin."
                                        + (remarks.isEmpty() ? "" : " Reason: " + remarks));
                        rejNotif.setSource("sub_rejected");
                        service.savePeriodNotification(rejNotif);
                }

                return ResponseEntity.ok(Map.of(
                                "approvalStatus", "REJECTED",
                                "coverage", savedReq));
        }

        // Custom Subjects
        @GetMapping("/custom-subjects")
        @PreAuthorize("isAuthenticated()")
        public List<CustomSubject> getCustomSubjects() {
                return service.getAllCustomSubjects();
        }

        @PostMapping("/custom-subjects")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public CustomSubject saveCustomSubject(@RequestBody CustomSubject sub) {
                return service.saveCustomSubject(sub);
        }

        @PutMapping("/custom-subjects/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> updateCustomSubject(@PathVariable Long id, @RequestBody CustomSubject sub) {
                boolean exists = service.getAllCustomSubjects().stream().anyMatch(s -> id.equals(s.getId()));
                if (!exists) return ResponseEntity.notFound().build();
                sub.setId(id);
                CustomSubject saved = service.saveCustomSubject(sub);
                if (saved == null) return ResponseEntity.badRequest().body(Map.of("error", "Subject short name or code is required."));
                return ResponseEntity.ok(saved);
        }

        @DeleteMapping("/custom-subjects/{id}")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        public void deleteCustomSubject(@PathVariable Long id) {
                service.deleteCustomSubject(id);
        }

        // Custom Venues
        @GetMapping("/custom-venues")
        @PreAuthorize("isAuthenticated()")
        public List<CustomVenue> getCustomVenues() {
                return service.getAllCustomVenues();
        }

        @PostMapping("/custom-venues")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public CustomVenue saveCustomVenue(@RequestBody CustomVenue venue) {
                return service.saveCustomVenue(venue);
        }

        @PutMapping("/custom-venues/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> updateCustomVenue(@PathVariable Long id, @RequestBody CustomVenue venue) {
                boolean exists = service.getAllCustomVenues().stream().anyMatch(v -> id.equals(v.getId()));
                if (!exists) return ResponseEntity.notFound().build();
                venue.setId(id);
                CustomVenue saved = service.saveCustomVenue(venue);
                if (saved == null) return ResponseEntity.badRequest().body(Map.of("error", "Valid venue name is required."));
                return ResponseEntity.ok(saved);
        }

        @DeleteMapping("/custom-venues/{id}")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        public void deleteCustomVenue(@PathVariable Long id) {
                service.deleteCustomVenue(id);
        }

        // Period Notifications
        @GetMapping("/period-notifications")
        @PreAuthorize("isAuthenticated()")
        public List<PeriodNotification> getPeriodNotifications() {
                return service.getAllPeriodNotifications();
        }

        @PostMapping("/period-notifications")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> savePeriodNotification(@RequestBody PeriodNotification notif,
                        Authentication authentication) {
                if (isFacultyRoleOnly(authentication)) {
                        String src = notif.getSource() != null ? notif.getSource().trim().toLowerCase(Locale.ROOT) : "";
                        if ("leave_approved".equals(src) || "leave_rejected".equals(src)
                                        || "sub_approved".equals(src) || "sub_rejected".equals(src)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Only Admin can issue approval or rejection alerts."));
                        }
                        if ("leave".equals(src) || "substitution".equals(src)) {
                                Teacher self = resolveFacultyActor(authentication);
                                if (self == null || !matchesTeacher(self, notif.getOriginalFaculty())) {
                                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                        .body(Map.of("error",
                                                                        "Faculty can only notify leave or substitution for their own periods."));
                                }
                        }
                }
                return ResponseEntity.ok(service.savePeriodNotification(notif));
        }

        @DeleteMapping("/period-notifications/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> deletePeriodNotification(@PathVariable Long id, Authentication authentication) {
                PeriodNotification existing = periodNotificationRepository != null
                                ? periodNotificationRepository.findById(id).orElse(null) : null;
                if (existing == null) {
                        return ResponseEntity.notFound().build();
                }
                if (isFacultyRoleOnly(authentication)) {
                        String src = existing.getSource() != null ? existing.getSource().trim().toLowerCase(Locale.ROOT) : "";
                        if ("leave_approved".equals(src) || "leave_rejected".equals(src)
                                        || "sub_approved".equals(src) || "sub_rejected".equals(src)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Only Admin can remove approval/rejection alerts."));
                        }
                        Teacher self = resolveFacultyActor(authentication);
                        if (self == null || (!matchesTeacher(self, existing.getStaff()) && !matchesTeacher(self, existing.getOriginalFaculty()))) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Faculty can only delete their own notifications."));
                        }
                }
                service.deletePeriodNotification(id);
                return ResponseEntity.noContent().build();
        }

        // Faculty Personal Timetables (viewable/editable by Admin and the owning
        // Faculty)
        @GetMapping("/faculty-timetables/{username}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<java.util.Map<String, Object>> getFacultyTimetable(@PathVariable String username) {
                return service.getFacultyTimetable(username).<ResponseEntity<java.util.Map<String, Object>>>map(
                                ft -> ResponseEntity.ok(java.util.Map.of(
                                                "username", ft.getUsername(),
                                                "dataJson", ft.getDataJson(),
                                                "updatedBy", ft.getUpdatedBy() != null ? ft.getUpdatedBy() : "",
                                                "updatedAt",
                                                ft.getUpdatedAt() != null ? ft.getUpdatedAt().toString() : "")))
                                .orElseGet(() -> ResponseEntity.ok(java.util.Map.of(
                                                "username", username.toLowerCase(Locale.ROOT),
                                                "dataJson", "{}")));
        }

        @PostMapping("/faculty-timetables/{username}")
        @org.springframework.security.access.prepost.PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> saveFacultyTimetable(
                        @PathVariable String username,
                        @RequestBody java.util.Map<String, String> payload,
                        org.springframework.security.core.Authentication authentication) {
                boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
                                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
                String actor = authentication != null ? authentication.getName() : "";
                if (!isAdmin && !actor.equalsIgnoreCase(username)) {
                        return ResponseEntity.status(403)
                                        .body(java.util.Map.of("error", "Faculty can only edit their own timetable."));
                }
                String dataJson = payload != null && payload.get("dataJson") != null ? payload.get("dataJson") : "{}";
                try {
                        Map<String, Object> result = facultyTimetableSyncService.saveAndSyncFacultyTimetable(username, dataJson, actor);
                        return ResponseEntity.ok(result);
                } catch (FacultyTimetableSyncService.FacultyConflictException conflictEx) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(java.util.Map.of(
                                        "error", conflictEx.getMessage(),
                                        "conflicts", conflictEx.getConflicts()));
                } catch (IllegalArgumentException badReq) {
                        return ResponseEntity.badRequest().body(java.util.Map.of(
                                        "error", badReq.getMessage()));
                }
        }

        @PostMapping("/sync-faculty-timetables")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<Map<String, Object>> syncFacultyTimetablesFromStudentTimetables() {
                return ResponseEntity.ok(facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables());
        }

        @GetMapping("/tt-suggestions")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<java.util.Map<String, Object>> getLiveSuggestions() {
                return ResponseEntity.ok(service.getLiveSuggestions());
        }

        @PostMapping("/notify-class-leave-or-sub")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> notifyClassLeaveOrSub(
                        @RequestBody Map<String, Object> payload,
                        Authentication authentication) {
                String eventType = payload.get("eventType") != null ? payload.get("eventType").toString().trim()
                                : "ABSENT";
                String sectionName = payload.get("sectionName") != null ? payload.get("sectionName").toString().trim()
                                : "";
                String dateStr = payload.get("date") != null ? payload.get("date").toString().trim() : "";
                String dayName = payload.get("day") != null ? payload.get("day").toString().trim() : "";
                Integer periodNumber = null;
                if (payload.get("periodNumber") != null && !payload.get("periodNumber").toString().isBlank()) {
                        try {
                                periodNumber = Integer.valueOf(payload.get("periodNumber").toString().trim());
                        } catch (NumberFormatException ignored) {
                                return ResponseEntity.badRequest().body(Map.of("error", "Invalid periodNumber."));
                        }
                }
                String subject = payload.get("subject") != null ? payload.get("subject").toString().trim() : "";
                String venue = payload.get("venue") != null ? payload.get("venue").toString().trim() : "";
                String originalFaculty = payload.get("originalFaculty") != null
                                ? payload.get("originalFaculty").toString().trim()
                                : "";
                String substituteFaculty = payload.get("substituteFaculty") != null
                                ? payload.get("substituteFaculty").toString().trim()
                                : "";
                String reason = payload.get("reason") != null ? payload.get("reason").toString().trim() : "";

                if (isFacultyRoleOnly(authentication)) {
                        Teacher self = resolveFacultyActor(authentication);
                        if (self == null || !matchesTeacher(self, originalFaculty)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error",
                                                                "Faculty can only notify leave or substitution for their own periods."));
                        }
                }
                if (sectionName.isEmpty()) {
                        return ResponseEntity.badRequest().body(Map.of("error",
                                        "sectionName is required so only that class's students are notified."));
                }

                Map<String, Object> result = emailNotificationService.dispatchClassLeaveOrSubstitutionEmails(
                                eventType, sectionName, dateStr, dayName, periodNumber, subject, venue, originalFaculty,
                                substituteFaculty, reason);
                return ResponseEntity.ok(result);
        }

        @GetMapping("/download-tt-setting")
        @org.springframework.security.access.prepost.PreAuthorize("isAuthenticated()")
        public ResponseEntity<Map<String, Object>> getDownloadTtSetting() {
                return ResponseEntity.ok(Map.of("downloadTtEnabled", quizVisibilityService.isDownloadTtEnabled()));
        }

        @PutMapping("/download-tt-setting")
        @PreAuthorize("hasAuthority('ROLE_ADMIN')")
        public ResponseEntity<Map<String, Object>> updateDownloadTtSetting(
                        @RequestBody(required = false) Map<String, Object> body,
                        Authentication authentication) {
                if (body == null || !body.containsKey("enabled") || body.get("enabled") == null) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Boolean 'enabled' field is required."));
                }
                boolean enabled = Boolean.parseBoolean(String.valueOf(body.get("enabled")));
                String actor = authentication != null ? authentication.getName() : "admin";
                return ResponseEntity.ok(quizVisibilityService.setDownloadTtEnabled(enabled, actor));
        }

        // =========================================================================
        // PERIOD INTERCHANGE (MUTUAL PERIOD SWAP)
        // =========================================================================

        @GetMapping("/interchange/day-slots")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> getInterchangeDaySlots(
                        @RequestParam(required = false) String date,
                        @RequestParam(required = false) Long teacherId,
                        Authentication authentication) {
                java.time.LocalDate targetDate = service.collegeToday();
                if (date != null && !date.isBlank()) {
                        try {
                                targetDate = java.time.LocalDate.parse(date.trim());
                        } catch (Exception ignored) {
                                return ResponseEntity.badRequest().body(Map.of("error", "Invalid date format (expected YYYY-MM-DD)."));
                        }
                }
                Teacher actor;
                if (isFacultyRoleOnly(authentication)) {
                        actor = resolveFacultyActor(authentication);
                        if (actor == null) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Faculty profile not found for signed-in user."));
                        }
                } else {
                        actor = teacherId != null ? teacherRepository.findById(teacherId).orElse(null) : resolveFacultyActor(authentication);
                        if (actor == null) {
                                if (teacherId != null) {
                                        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                                                        .body(Map.of("error", "Faculty not found for teacherId=" + teacherId));
                                }
                                return ResponseEntity.ok(Map.of(
                                                "date", targetDate.toString(),
                                                "dayOfWeek", targetDate.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH),
                                                "facultyId", "",
                                                "facultyName", "",
                                                "mySlots", List.of(),
                                                "peerSlotsBySection", Map.of()));
                        }
                }
                return ResponseEntity.ok(service.getInterchangeDaySlots(actor, targetDate));
        }

        @GetMapping("/interchange/requests")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> listInterchangeRequests(Authentication authentication) {
                boolean isAdmin = !isFacultyRoleOnly(authentication);
                Teacher actor = resolveFacultyActor(authentication);
                return ResponseEntity.ok(service.getInterchangeRequestsForActor(actor, isAdmin));
        }

        @PostMapping("/interchange/requests")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> createInterchangeRequest(
                        @RequestBody Map<String, Object> payload,
                        Authentication authentication) {
                boolean isFacultyOnly = isFacultyRoleOnly(authentication);
                Teacher requester;
                if (isFacultyOnly) {
                        requester = resolveFacultyActor(authentication);
                        if (requester == null) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body(Map.of("error", "Faculty profile not found for signed-in user."));
                        }
                } else {
                        Long reqTid = parseOptionalLong(payload != null ? payload.get("requesterTeacherId") : null);
                        requester = reqTid != null
                                        ? teacherRepository.findById(reqTid).orElse(null)
                                        : resolveFacultyActor(authentication);
                }
                if (payload == null) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Request body is required."));
                }
                java.time.LocalDate date;
                try {
                        date = java.time.LocalDate.parse(String.valueOf(payload.getOrDefault("date", "")).trim());
                } catch (Exception ignored) {
                        return ResponseEntity.badRequest().body(Map.of("error", "Valid interchange date (YYYY-MM-DD) is required."));
                }
                String sectionName = payload.get("sectionName") != null ? payload.get("sectionName").toString().trim() : "";
                Integer reqIdx = parseOptionalInt(payload.get("requesterPeriodIndex"));
                Integer tgtIdx = parseOptionalInt(payload.get("targetPeriodIndex"));
                String reason = payload.get("reason") != null ? payload.get("reason").toString().trim() : "";
                String actorUsername = authentication != null ? authentication.getName() : "faculty";
                try {
                        PeriodInterchangeRequest created = service.createInterchangeRequest(
                                        requester, actorUsername, !isFacultyOnly, date, sectionName, reqIdx, tgtIdx, reason);
                        return ResponseEntity.ok(created);
                } catch (SecurityException secEx) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", secEx.getMessage()));
                } catch (IllegalStateException stateEx) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", stateEx.getMessage()));
                } catch (IllegalArgumentException argEx) {
                        return ResponseEntity.badRequest().body(Map.of("error", argEx.getMessage()));
                }
        }

        @PostMapping("/interchange/requests/{id}/respond")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> respondToInterchangeRequest(
                        @PathVariable Long id,
                        @RequestBody(required = false) Map<String, Object> body,
                        Authentication authentication) {
                boolean approve = body != null && Boolean.parseBoolean(String.valueOf(body.get("approve")));
                boolean isFacultyOnly = isFacultyRoleOnly(authentication);
                Teacher actor = resolveFacultyActor(authentication);
                if (isFacultyOnly && actor == null) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                        .body(Map.of("error", "Faculty profile not found for signed-in user."));
                }
                String actorUsername = authentication != null ? authentication.getName() : "faculty";
                try {
                        return ResponseEntity.ok(service.respondToInterchangeRequest(id, approve, actor, actorUsername, !isFacultyOnly));
                } catch (SecurityException secEx) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", secEx.getMessage()));
                } catch (IllegalStateException stateEx) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", stateEx.getMessage()));
                } catch (IllegalArgumentException argEx) {
                        return ResponseEntity.badRequest().body(Map.of("error", argEx.getMessage()));
                }
        }

        @DeleteMapping("/interchange/requests/{id}")
        @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
        public ResponseEntity<?> cancelInterchangeRequest(
                        @PathVariable Long id,
                        Authentication authentication) {
                boolean isFacultyOnly = isFacultyRoleOnly(authentication);
                Teacher actor = resolveFacultyActor(authentication);
                if (isFacultyOnly && actor == null) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                        .body(Map.of("error", "Faculty profile not found for signed-in user."));
                }
                String actorUsername = authentication != null ? authentication.getName() : "faculty";
                try {
                        return ResponseEntity.ok(service.cancelInterchangeRequest(id, actor, actorUsername, !isFacultyOnly));
                } catch (SecurityException secEx) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", secEx.getMessage()));
                } catch (IllegalStateException stateEx) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", stateEx.getMessage()));
                } catch (IllegalArgumentException argEx) {
                        return ResponseEntity.badRequest().body(Map.of("error", argEx.getMessage()));
                }
        }

        private static Integer parseOptionalInt(Object raw) {
                if (raw == null || raw.toString().isBlank()) return null;
                try {
                        return Integer.valueOf(raw.toString().trim());
                } catch (NumberFormatException ignored) {
                        return null;
                }
        }

        private static Long parseOptionalLong(Object raw) {
                if (raw == null || raw.toString().isBlank()) return null;
                try {
                        return Long.valueOf(raw.toString().trim());
                } catch (NumberFormatException ignored) {
                        return null;
                }
        }
}
