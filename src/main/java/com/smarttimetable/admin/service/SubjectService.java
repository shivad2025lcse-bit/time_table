package com.smarttimetable.admin.service;

import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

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

    public Subject saveSubject(Subject subject) {
        if (subject.getDepartment() == null) {
            Department defaultDept = departmentRepository.findAll().stream().findFirst().orElseGet(() -> {
                Department d = new Department();
                d.setCode("CSE");
                d.setName("Computer Science and Engineering");
                return departmentRepository.save(d);
            });
            subject.setDepartment(defaultDept);
        } else if (subject.getDepartment().getId() == null) {
            String code = subject.getDepartment().getCode();
            String name = subject.getDepartment().getName();
            Department resolved = (code != null ? departmentRepository.findByCode(code) : Optional.<Department>empty())
                    .or(() -> name != null ? departmentRepository.findByName(name) : Optional.empty())
                    .orElseGet(() -> {
                        Department d = new Department();
                        String c = code != null && !code.isBlank() ? code.trim().toUpperCase() : "CSE";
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
                existing.setSubjectName(subject.getSubjectName());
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
