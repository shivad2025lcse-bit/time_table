package com.smarttimetable.student.controller;

import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.service.StudentService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/students")
@CrossOrigin(origins = "*")
public class StudentController {

    @Autowired
    private StudentService studentService;

    @GetMapping
    public ResponseEntity<List<Student>> getAllStudents() {
        return ResponseEntity.ok(studentService.getAllStudents());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Student> getStudentById(@PathVariable Long id) {
        return studentService.getStudentById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> createStudent(@RequestBody Student student) {
        try {
            return ResponseEntity.ok(studentService.saveStudent(student));
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.badRequest().body("Failed: A student with this Register Number or Email already exists!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Failed: " + e.getMessage());
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
    public ResponseEntity<Student> updateStudent(@PathVariable Long id, @RequestBody Student studentDetails, Authentication authentication) {
        return studentService.getStudentById(id)
                .map(existing -> {
                    boolean isStudent = authentication != null && authentication.getAuthorities().stream()
                            .anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"));
                    if (isStudent && (existing.getUser() == null || !existing.getUser().getUsername().equals(authentication.getName()))) {
                        return ResponseEntity.status(403).body((Student) null);
                    }
                    
                    existing.setFirstName(studentDetails.getFirstName());
                    existing.setLastName(studentDetails.getLastName());
                    existing.setEmail(studentDetails.getEmail());
                    existing.setCollegeEmail(studentDetails.getCollegeEmail());
                    existing.setPhone(studentDetails.getPhone());
                    existing.setParentPhone1(studentDetails.getParentPhone1());
                    existing.setParentPhone2(studentDetails.getParentPhone2());
                    existing.setResidentType(studentDetails.getResidentType());
                    existing.setHostelBlock(studentDetails.getHostelBlock());
                    existing.setRoomNumber(studentDetails.getRoomNumber());
                    // Students shouldn't change their semester/section, only Admin/Faculty
                    if (!isStudent) {
                        if (studentDetails.getSemester() != null) {
                            existing.setSemester(studentDetails.getSemester());
                        }
                        if (studentDetails.getSection() != null) {
                            existing.setSection(studentDetails.getSection());
                        }
                    }
                    return ResponseEntity.ok(studentService.saveStudent(existing));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/bulk-semester")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> bulkUpdateSemester(@RequestBody java.util.Map<String, Object> request) {
        try {
            @SuppressWarnings("unchecked")
            List<Object> rawIds = (List<Object>) request.get("studentIds");
            List<Long> studentIds = new java.util.ArrayList<>();
            if (rawIds != null) {
                for (Object idObj : rawIds) {
                    if (idObj != null) studentIds.add(Long.valueOf(idObj.toString()));
                }
            }
            Object semObj = request.get("newSemester");
            Integer newSemester = semObj != null ? Integer.valueOf(semObj.toString()) : null;
            String note = request.get("note") != null ? request.get("note").toString() : "";
            boolean completedSem8 = Boolean.TRUE.equals(request.get("completedSem8"));
            if (completedSem8 && newSemester == null) {
                newSemester = 8;
            }
            if (completedSem8 && (note == null || note.trim().isEmpty())) {
                note = "Sem 8 Completed";
            }

            List<Student> updated = studentService.updateStudentsSemester(studentIds, newSemester, note);
            return ResponseEntity.ok(java.util.Map.of(
                    "updatedCount", updated.size(),
                    "newSemester", newSemester,
                    "completedSem8", completedSem8,
                    "students", updated
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", e.getMessage() != null ? e.getMessage() : "Semester update failed"));
        }
    }

    @PostMapping("/bulk-delete")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> bulkDeleteStudents(@RequestBody java.util.Map<String, Object> request) {
        try {
            @SuppressWarnings("unchecked")
            List<Object> rawIds = (List<Object>) request.get("studentIds");
            List<Long> studentIds = new java.util.ArrayList<>();
            if (rawIds != null) {
                for (Object idObj : rawIds) {
                    if (idObj != null) studentIds.add(Long.valueOf(idObj.toString()));
                }
            }
            java.util.Map<String, Object> result = studentService.deleteStudentsBulk(studentIds);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", e.getMessage() != null ? e.getMessage() : "Bulk delete failed"));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<Void> deleteStudent(@PathVariable Long id) {
        studentService.deleteStudent(id);
        return ResponseEntity.noContent().build();
    }
}
