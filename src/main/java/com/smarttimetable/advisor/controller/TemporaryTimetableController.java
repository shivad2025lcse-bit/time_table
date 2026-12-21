package com.smarttimetable.advisor.controller;

import com.smarttimetable.common.entity.Role;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.entity.TemporaryChangeStatus;
import com.smarttimetable.faculty.entity.TemporaryChangeType;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.faculty.service.TemporaryTimetableService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/temp-timetable")
@CrossOrigin(origins = "*")
public class TemporaryTimetableController {

    @Autowired private TemporaryTimetableService tempService;
    @Autowired private UserRepository userRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private TeacherRepository teacherRepository;

    @GetMapping("/effective")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
    public ResponseEntity<?> getEffectiveTimetable(
            @RequestParam(required = false) Long sectionId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer semester,
            Authentication authentication
    ) {
        try {
            User actor = requireUser(authentication);
            if (actor.getRole() == Role.ROLE_STUDENT) {
                Student st = studentRepository.findByUserId(actor.getId())
                        .orElseThrow(() -> new IllegalStateException("Student profile not found."));
                Long studentSecId = st.getSection() != null ? st.getSection().getId() : null;
                if (studentSecId == null) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Student has no assigned section."));
                }
                Integer stSem = st.getSemester() != null ? st.getSemester() : st.getSection().getSemester();
                return ResponseEntity.ok(tempService.getEffectiveSectionTimetable(studentSecId, date, stSem, st.getAcademicYear()));
            }
            if (sectionId == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "sectionId is required."));
            }
            return ResponseEntity.ok(tempService.getEffectiveSectionTimetable(sectionId, date, semester));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorBody(ex));
        }
    }

    private static Map<String, Object> errorBody(Exception ex) {
        String msg = (ex != null && ex.getMessage() != null && !ex.getMessage().isBlank())
                ? ex.getMessage()
                : "Operation failed.";
        return Map.of("error", msg);
    }

    @GetMapping("/faculty/effective")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> getFacultyEffectiveTimetable(
            @RequestParam(required = false) Long teacherId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Authentication authentication
    ) {
        try {
            User actor = requireUser(authentication);
            Teacher target = null;
            if (actor.getRole() == Role.ROLE_FACULTY) {
                target = teacherRepository.findByUserId(actor.getId()).orElse(null);
            } else if (teacherId != null) {
                target = teacherRepository.findById(teacherId).orElse(null);
            }
            if (target == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Faculty profile not found."));
            }
            return ResponseEntity.ok(tempService.getEffectiveFacultyTimetable(target, date));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @GetMapping("/admin/overview")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> getAdminOverview(
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String academicYear,
            @RequestParam(required = false) Long sectionId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String faculty,
            @RequestParam(required = false) TemporaryChangeType changeType,
            @RequestParam(required = false) TemporaryChangeStatus status
    ) {
        return ResponseEntity.ok(tempService.getAdminDashboardOverview(
                departmentId, academicYear, sectionId, date, faculty, changeType, status
        ));
    }

    @GetMapping("/admin/preview-slot")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> previewSlot(
            @RequestParam Long sectionId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam Integer periodNumber
    ) {
        try {
            return ResponseEntity.ok(tempService.previewAffectedSlot(sectionId, date, periodNumber));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> createAdminTempChange(@RequestBody Map<String, Object> request, Authentication authentication) {
        try {
            User actor = requireUser(authentication);
            List<Map<String, Object>> created = tempService.createChanges(request, actor, false);
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "createdCount", created.size(),
                    "changes", created
            ));
        } catch (TemporaryTimetableService.ConflictException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(errorBody(ex));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @PostMapping("/faculty-request")
    @PreAuthorize("hasAnyAuthority('ROLE_FACULTY', 'ROLE_ADMIN')")
    public ResponseEntity<?> submitFacultyRequest(@RequestBody Map<String, Object> request, Authentication authentication) {
        try {
            User actor = requireUser(authentication);
            List<Map<String, Object>> created = tempService.createChanges(request, actor, true);
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "createdCount", created.size(),
                    "changes", created,
                    "message", "Substitution/change request submitted for Admin approval."
            ));
        } catch (TemporaryTimetableService.ConflictException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(errorBody(ex));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> updateTempChange(@PathVariable Long id, @RequestBody Map<String, Object> request, Authentication authentication) {
        try {
            User actor = requireUser(authentication);
            return ResponseEntity.ok(tempService.updateChange(id, request, actor));
        } catch (TemporaryTimetableService.ConflictException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(errorBody(ex));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> publishTempChange(@PathVariable Long id, Authentication authentication) {
        try {
            User actor = requireUser(authentication);
            return ResponseEntity.ok(tempService.publishChange(id, actor));
        } catch (TemporaryTimetableService.ConflictException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(errorBody(ex));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> cancelTempChange(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication
    ) {
        try {
            User actor = requireUser(authentication);
            String reason = body != null && body.get("reason") != null ? body.get("reason").toString() : "";
            return ResponseEntity.ok(tempService.cancelChange(id, actor, reason));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> rejectFacultyRequest(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication
    ) {
        try {
            User actor = requireUser(authentication);
            String reason = body != null && body.get("reason") != null ? body.get("reason").toString() : "";
            return ResponseEntity.ok(tempService.rejectFacultyRequest(id, actor, reason));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> deleteTempChange(@PathVariable Long id, Authentication authentication) {
        try {
            User actor = requireUser(authentication);
            tempService.deleteChange(id, actor);
            return ResponseEntity.ok(Map.of("deletedId", id));
        } catch (SecurityException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorBody(ex));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(errorBody(ex));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(errorBody(ex));
        }
    }

    private User requireUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new SecurityException("Authentication required.");
        }
        String name = authentication.getName();
        return userRepository.findByUsername(name)
                .or(() -> userRepository.findAllByUsernameIgnoreCase(name).stream().findFirst())
                .orElseThrow(() -> new SecurityException("Authenticated user not found."));
    }
}
