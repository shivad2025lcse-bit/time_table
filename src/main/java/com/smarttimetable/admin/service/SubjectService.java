package com.smarttimetable.admin.service;

import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Locale;

@Service
public class SubjectService {

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    public List<Subject> getAllSubjects() {
        return subjectRepository.findAll();
    }

    public Optional<Subject> getSubjectById(Long id) {
        return subjectRepository.findById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Subject saveSubject(Subject subject) {
        if (subject == null) {
            throw new IllegalArgumentException("Subject payload must not be null.");
        }
        if (subject.getSubjectCode() != null) {
            subject.setSubjectCode(subject.getSubjectCode().trim());
        }
        if (subject.getSubjectName() != null) {
            subject.setSubjectName(subject.getSubjectName().trim());
        }
        if (subject.getId() == null && (subject.getSubjectCode() == null || subject.getSubjectCode().isBlank()
                || subject.getSubjectName() == null || subject.getSubjectName().isBlank())) {
            throw new IllegalArgumentException("Subject code and subject name are required.");
        }
        if (subject.getWeeklyHours() == null) {
            subject.setWeeklyHours(4);
        }
        if (subject.getType() == null) {
            subject.setType(com.smarttimetable.admin.entity.SubjectType.THEORY);
        }
        if (subject.getDepartment() == null) {
            Department defaultDept = departmentRepository.findAll().stream().findFirst().orElseGet(() -> {
                Department d = new Department();
                d.setCode("CSE");
                d.setName("Computer Science and Engineering");
                return departmentRepository.save(d);
            });
            subject.setDepartment(defaultDept);
        } else if (subject.getDepartment().getId() == null) {
            String code = subject.getDepartment().getCode() != null ? subject.getDepartment().getCode().trim() : null;
            String name = subject.getDepartment().getName() != null ? subject.getDepartment().getName().trim() : null;
            Department resolved = (code != null && !code.isEmpty() ? departmentRepository.findByCode(code) : Optional.<Department>empty())
                    .or(() -> name != null && !name.isEmpty() ? departmentRepository.findByName(name) : Optional.empty())
                    .orElseGet(() -> {
                        Department d = new Department();
                        String c = code != null && !code.isBlank() ? code.trim().toUpperCase(Locale.ROOT) : "CSE";
                        d.setCode(c);
                        d.setName(name != null && !name.isBlank() ? name.trim() : c);
                        return departmentRepository.save(d);
                    });
            subject.setDepartment(resolved);
        }

        if (subject.getId() == null && subject.getSubjectCode() != null && !subject.getSubjectCode().isBlank()) {
            String cleanCode = subject.getSubjectCode().trim();
            Subject existing = subjectRepository.findAll().stream()
                    .filter(s -> s.getSubjectCode() != null && s.getSubjectCode().trim().equalsIgnoreCase(cleanCode))
                    .findFirst().orElse(null);
            if (existing != null) {
                existing.setSubjectCode(cleanCode);
                if (subject.getSubjectName() != null && !subject.getSubjectName().isBlank()) {
                    existing.setSubjectName(subject.getSubjectName().trim());
                }
                if (subject.getType() != null) existing.setType(subject.getType());
                if (subject.getCredits() != null) existing.setCredits(subject.getCredits());
                if (subject.getWeeklyHours() != null) existing.setWeeklyHours(subject.getWeeklyHours());
                if (subject.getSemester() != null) existing.setSemester(subject.getSemester());
                if (subject.getAssignedTeacher() != null) existing.setAssignedTeacher(subject.getAssignedTeacher());
                existing.setDepartment(subject.getDepartment());
                return subjectRepository.save(existing);
            }
        }
        return subjectRepository.save(subject);
    }

    public void deleteSubject(Long id) {
        subjectRepository.deleteById(id);
    }
}
