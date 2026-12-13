package com.smarttimetable.admin.controller;

import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.service.SubjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/subjects")
@CrossOrigin(origins = "*")
public class SubjectController {

    @Autowired
    private SubjectService subjectService;

    @GetMapping
    public ResponseEntity<List<Subject>> getAllSubjects() {
        return ResponseEntity.ok(subjectService.getAllSubjects());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Subject> createSubject(@RequestBody Subject subject) {
        return ResponseEntity.ok(subjectService.saveSubject(subject));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Subject> updateSubject(@PathVariable Long id, @RequestBody Subject subjectDetails) {
        return subjectService.getSubjectById(id)
                .map(existing -> {
                    if (subjectDetails.getSubjectName() != null && !subjectDetails.getSubjectName().isBlank()) {
                        existing.setSubjectName(subjectDetails.getSubjectName().trim());
                    }
                    if (subjectDetails.getSubjectCode() != null && !subjectDetails.getSubjectCode().isBlank()) {
                        existing.setSubjectCode(subjectDetails.getSubjectCode().trim());
                    }
                    if (subjectDetails.getCredits() != null) {
                        existing.setCredits(subjectDetails.getCredits());
                    }
                    if (subjectDetails.getWeeklyHours() != null) {
                        existing.setWeeklyHours(subjectDetails.getWeeklyHours());
                    }
                    if (subjectDetails.getType() != null) {
                        existing.setType(subjectDetails.getType());
                    }
                    if (subjectDetails.getSemester() != null) {
                        existing.setSemester(subjectDetails.getSemester());
                    }
                    if (subjectDetails.getDepartment() != null) {
                        existing.setDepartment(subjectDetails.getDepartment());
                    }
                    if (subjectDetails.getAssignedTeacher() != null) {
                        existing.setAssignedTeacher(subjectDetails.getAssignedTeacher());
                    }
                    return ResponseEntity.ok(subjectService.saveSubject(existing));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Void> deleteSubject(@PathVariable Long id) {
        subjectService.deleteSubject(id);
        return ResponseEntity.noContent().build();
    }
}
