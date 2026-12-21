package com.smarttimetable.faculty.controller;

import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.faculty.service.TeacherService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/teachers")
@CrossOrigin(origins = "*")
public class TeacherController {

    @Autowired
    private TeacherService teacherService;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired(required = false)
    private com.smarttimetable.faculty.service.FacultyTimetableSyncService facultyTimetableSyncService;

    @Autowired
    private UserRepository userRepository;

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('ROLE_FACULTY')")
    public ResponseEntity<Map<String, Object>> getMyTeacherProfile(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).build();
        }
        User user = userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null);
        if (user == null) {
            return ResponseEntity.notFound().build();
        }
        Teacher teacher = teacherRepository.findByUserId(user.getId()).orElse(null);
        if (teacher == null) {
            return ResponseEntity.notFound().build();
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", teacher.getId());
        response.put("employeeId", teacher.getEmployeeId());
        response.put("firstName", teacher.getFirstName());
        response.put("lastName", teacher.getLastName());
        response.put("displayName", teacher.getDisplayName());
        response.put("designation", teacher.getDesignation());
        response.put("classAdvisorFor", teacher.getClassAdvisorFor());
        response.put("tutorFor", teacher.getTutorFor());
        response.put("collegeEmail", teacher.getCollegeEmail());
        if (teacher.getDepartment() != null) {
            Map<String, String> department = new LinkedHashMap<>();
            department.put("code", teacher.getDepartment().getCode());
            department.put("name", teacher.getDepartment().getName());
            response.put("department", department);
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<List<Teacher>> getAllTeachers() {
        return ResponseEntity.ok(teacherService.getAllTeachers());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Teacher> getTeacherById(@PathVariable Long id) {
        return teacherService.getTeacherById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> createTeacher(@RequestBody Teacher teacher) {
        try {
            Teacher saved = teacherService.saveTeacher(teacher);
            if (facultyTimetableSyncService != null) {
                facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables();
            }
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/{id}/class-advisor")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Transactional
    public ResponseEntity<?> assignClassAdvisor(@PathVariable Long id, @RequestBody Map<String, String> request) {
        String sectionName = request.get("sectionName");
        if (sectionName == null || sectionName.isBlank()) {
            return ResponseEntity.badRequest().body("Class/section is required.");
        }

        Teacher advisor = teacherRepository.findById(id).orElse(null);
        if (advisor == null) {
            return ResponseEntity.notFound().build();
        }
        if (advisor.getTutorFor() != null && !advisor.getTutorFor().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error",
                    advisor.getName() + " is already assigned as Tutor for " + advisor.getTutorFor() + " and cannot be both Class Advisor and Tutor."
            ));
        }

        String assignedSection = sectionName.trim();
        if (advisor.getClassAdvisorFor() != null && !advisor.getClassAdvisorFor().trim().isEmpty()
                && !assignedSection.equalsIgnoreCase(advisor.getClassAdvisorFor().trim())) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error",
                    advisor.getName() + " is already Class Advisor for " + advisor.getClassAdvisorFor() + " and cannot be assigned to another class."
            ));
        }
        for (Teacher teacher : teacherRepository.findAll()) {
            if (!id.equals(teacher.getId())
                    && teacher.getClassAdvisorFor() != null
                    && assignedSection.equalsIgnoreCase(teacher.getClassAdvisorFor().trim())) {
                teacher.setClassAdvisorFor("");
                teacherRepository.save(teacher);
            }
        }

        advisor.setClassAdvisorFor(assignedSection);
        return ResponseEntity.ok(teacherRepository.save(advisor));
    }

    @PutMapping("/class-mentors")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @Transactional
    public ResponseEntity<?> assignClassMentors(@RequestBody Map<String, Object> request) {
        String sectionName = request.get("sectionName") != null ? request.get("sectionName").toString().trim() : "";
        if (sectionName.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Class / section is required."));
        }

        Long advisorId = parseOptionalTeacherId(request.get("advisorId"));
        Long tutor1Id = parseOptionalTeacherId(request.get("tutor1Id"));
        Long tutor2Id = parseOptionalTeacherId(request.get("tutor2Id"));

        if (advisorId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please select a Class Advisor from the faculty list."));
        }
        if (advisorId.equals(tutor1Id) || advisorId.equals(tutor2Id)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Same faculty cannot be assigned as both Class Advisor and Tutor."));
        }
        if (tutor1Id != null && tutor1Id.equals(tutor2Id)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Tutor 1 and Tutor 2 must be different faculty members."));
        }

        Teacher advisor = teacherRepository.findById(advisorId).orElse(null);
        if (advisor == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Selected Class Advisor was not found."));
        }
        if (advisor.getTutorFor() != null && !advisor.getTutorFor().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error",
                    advisor.getName() + " is already assigned as a Tutor for " + advisor.getTutorFor() + " and cannot be both Class Advisor and Tutor."
            ));
        }
        if (advisor.getClassAdvisorFor() != null && !advisor.getClassAdvisorFor().trim().isEmpty()
                && !sectionName.equalsIgnoreCase(advisor.getClassAdvisorFor().trim())) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error",
                    advisor.getName() + " is already Class Advisor for " + advisor.getClassAdvisorFor() + " and cannot be assigned to another class."
            ));
        }

        java.util.List<Teacher> tutors = new java.util.ArrayList<>();
        for (Long tId : new Long[] { tutor1Id, tutor2Id }) {
            if (tId == null) continue;
            Teacher tutor = teacherRepository.findById(tId).orElse(null);
            if (tutor == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Selected Tutor was not found."));
            }
            if (tutor.getClassAdvisorFor() != null && !tutor.getClassAdvisorFor().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error",
                        tutor.getName() + " is already Class Advisor for " + tutor.getClassAdvisorFor() + " and cannot be both Class Advisor and Tutor."
                ));
            }
            if (tutor.getTutorFor() != null && !tutor.getTutorFor().trim().isEmpty()
                    && !sectionName.equalsIgnoreCase(tutor.getTutorFor().trim())) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error",
                        tutor.getName() + " is already assigned as Tutor for " + tutor.getTutorFor() + "."
                ));
            }
            tutors.add(tutor);
        }

        if (tutors.size() > 2) {
            return ResponseEntity.badRequest().body(Map.of("error", "A class can have at most 2 Tutors."));
        }

        for (Teacher teacher : teacherRepository.findAll()) {
            boolean changed = false;
            if (!advisorId.equals(teacher.getId())
                    && teacher.getClassAdvisorFor() != null
                    && sectionName.equalsIgnoreCase(teacher.getClassAdvisorFor().trim())) {
                teacher.setClassAdvisorFor("");
                changed = true;
            }
            if (!java.util.Objects.equals(teacher.getId(), tutor1Id)
                    && !java.util.Objects.equals(teacher.getId(), tutor2Id)
                    && teacher.getTutorFor() != null
                    && sectionName.equalsIgnoreCase(teacher.getTutorFor().trim())) {
                teacher.setTutorFor("");
                changed = true;
            }
            if (changed) {
                teacherRepository.save(teacher);
            }
        }

        advisor.setClassAdvisorFor(sectionName);
        teacherRepository.save(advisor);

        for (Teacher tutor : tutors) {
            tutor.setTutorFor(sectionName);
            teacherRepository.save(tutor);
        }

        return ResponseEntity.ok(Map.of(
                "sectionName", sectionName,
                "advisorId", advisor.getId(),
                "tutorIds", tutors.stream().map(Teacher::getId).toList()
        ));
    }

    private static Long parseOptionalTeacherId(Object raw) {
        if (raw == null) return null;
        String s = raw.toString().trim();
        if (s.isEmpty()) return null;
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @DeleteMapping("/{id}/class-advisor")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Void> removeClassAdvisor(@PathVariable Long id) {
        Teacher advisor = teacherRepository.findById(id).orElse(null);
        if (advisor == null) {
            return ResponseEntity.notFound().build();
        }

        advisor.setClassAdvisorFor("");
        teacherRepository.save(advisor);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/tutor")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Void> removeClassTutor(@PathVariable Long id) {
        Teacher tutor = teacherRepository.findById(id).orElse(null);
        if (tutor == null) {
            return ResponseEntity.notFound().build();
        }

        tutor.setTutorFor("");
        teacherRepository.save(tutor);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> updateTeacher(@PathVariable Long id, @RequestBody Teacher teacherDetails) {
        return teacherService.getTeacherById(id)
                .map(existing -> {
                    org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                    boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
                            .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
                    boolean isFaculty = !isAdmin && authentication != null && authentication.getAuthorities().stream()
                            .anyMatch(a -> a.getAuthority().equals("ROLE_FACULTY"));
                    if (isFaculty && authentication != null && (existing.getUser() == null
                            || !existing.getUser().getUsername().equalsIgnoreCase(authentication.getName()))) {
                        return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN)
                                .<Object>body(Map.of("error", "Faculty can only update their own profile."));
                    }
                    Teacher saved = teacherService.updateTeacherDetails(existing, teacherDetails);
                    if (facultyTimetableSyncService != null) {
                        facultyTimetableSyncService.syncAllFacultyTimetablesFromStudentTimetables();
                    }
                    return ResponseEntity.ok((Object) saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Void> deleteTeacher(@PathVariable Long id) {
        teacherService.deleteTeacher(id);
        return ResponseEntity.noContent().build();
    }
}
