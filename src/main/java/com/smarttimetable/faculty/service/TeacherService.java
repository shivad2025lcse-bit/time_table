package com.smarttimetable.faculty.service;

import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import com.smarttimetable.student.repository.QuizRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.faculty.repository.FacultyAvailabilityRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.student.service.QuizService;
import com.smarttimetable.admin.entity.Department;
@Service
public class TeacherService {

    @Autowired
    private TeacherRepository teacherRepository;

    public List<Teacher> getAllTeachers() {
        return teacherRepository.findAll();
    }

    public Optional<Teacher> getTeacherById(Long id) {
        return teacherRepository.findById(id);
    }

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Autowired
    private TimetableRepository timetableRepository;
    
    @Autowired
    private FacultyAvailabilityRepository facultyAvailabilityRepository;
    
    @Autowired
    private QuizService quizService;
    
    @Autowired
    private QuizRepository quizRepository;

    public Teacher updateTeacherDetails(Teacher existing, Teacher teacherDetails) {
        if (teacherDetails.getEmployeeId() != null && !teacherDetails.getEmployeeId().isEmpty()) {
            existing.setEmployeeId(teacherDetails.getEmployeeId());
        }
        existing.setFirstName(teacherDetails.getFirstName());
        existing.setLastName(teacherDetails.getLastName());
        if (teacherDetails.getDisplayName() != null && !teacherDetails.getDisplayName().isBlank()) {
            existing.setDisplayName(teacherDetails.getDisplayName().trim());
        } else if (teacherDetails.getFirstName() != null) {
            String fullName = (teacherDetails.getFirstName() + " " + (teacherDetails.getLastName() != null ? teacherDetails.getLastName() : "")).trim();
            if (!fullName.isEmpty()) existing.setDisplayName(fullName);
        }
        existing.setPersonalEmail(teacherDetails.getPersonalEmail());
        existing.setCollegeEmail(teacherDetails.getCollegeEmail());
        existing.setPhone1(teacherDetails.getPhone1());
        existing.setPhone2(teacherDetails.getPhone2());
        existing.setSubjectHandling(teacherDetails.getSubjectHandling());

        Department resolvedDept = resolveOrCreateDepartment(teacherDetails.getDepartment());
        if (resolvedDept != null) {
            existing.setDepartment(resolvedDept);
        }
        if (existing.getUser() != null && teacherDetails.getCollegeEmail() != null && !teacherDetails.getCollegeEmail().isBlank()) {
            existing.getUser().setEmail(teacherDetails.getCollegeEmail());
        }
        return teacherRepository.save(existing);
    }

    private Department resolveOrCreateDepartment(Department dept) {
        if (dept == null) return null;
        if (dept.getId() != null) return dept;
        Department existingDept = null;
        if (dept.getCode() != null && !dept.getCode().isBlank()) {
            existingDept = departmentRepository.findByCode(dept.getCode().trim()).orElse(null);
        } else if (dept.getName() != null && !dept.getName().isBlank()) {
            existingDept = departmentRepository.findByName(dept.getName().trim()).orElse(null);
        }
        if (existingDept != null) return existingDept;

        if (dept.getName() == null && dept.getCode() != null) {
            dept.setName(dept.getCode().trim());
        } else if (dept.getCode() == null && dept.getName() != null) {
            dept.setCode(dept.getName().substring(0, Math.min(4, dept.getName().length())).toUpperCase());
        }
        return departmentRepository.save(dept);
    }

    public Teacher saveTeacher(Teacher teacher) {
        Department resolvedDept = resolveOrCreateDepartment(teacher.getDepartment());
        if (resolvedDept != null) {
            teacher.setDepartment(resolvedDept);
        }
        if (teacher.getId() == null && teacher.getUser() == null) {
            String firstName = teacher.getFirstName() != null ? teacher.getFirstName().toLowerCase().replaceAll("[^a-z]", "") : "";
            String lastName = teacher.getLastName() != null ? teacher.getLastName().toLowerCase().replaceAll("[^a-z]", "") : "";
            
            String firstPart = firstName.length() >= 4 ? firstName.substring(0, 4) : firstName;
            String lastPart = lastName.length() >= 1 ? lastName.substring(0, 1) : lastName;
            
            String baseUser = firstPart + lastPart + "012345";
            String username = "f" + baseUser;
            String initialPassword = "password123";
            
            com.smarttimetable.common.entity.User user = userRepository.findByUsernameIgnoreCase(username).orElse(null);
            
            if (user == null) {
                user = new com.smarttimetable.common.entity.User(
                    username, 
                    passwordEncoder.encode(initialPassword), 
                    initialPassword,
                    com.smarttimetable.common.entity.Role.ROLE_FACULTY, 
                    teacher.getCollegeEmail(), 
                    true
                );
            } else {
                user.setPassword(passwordEncoder.encode(initialPassword));
                user.setRawPassword(initialPassword);
                user.setEmail(teacher.getCollegeEmail());
                user.setRole(com.smarttimetable.common.entity.Role.ROLE_FACULTY);
                user.setActive(true);
            }
            
            user = userRepository.save(user);
            teacher.setUser(user);
        }
        return teacherRepository.save(teacher);
    }

    public void deleteTeacher(Long id) {
        Teacher teacher = teacherRepository.findById(id).orElse(null);
        if (teacher != null) {
            // Cascade delete quizzes
            quizRepository.findByTeacherId(id).forEach(q -> {
                quizService.deleteQuiz(q.getId());
            });
            
            // Cascade delete timetables
            timetableRepository.deleteAll(timetableRepository.findByTeacherId(id));
            
            // Cascade delete availability
            facultyAvailabilityRepository.deleteAll(facultyAvailabilityRepository.findByTeacherId(id));
            
            // Delete teacher
            teacherRepository.deleteById(id);
            
            // Delete user if exists
            if (teacher.getUser() != null) {
                userRepository.deleteById(teacher.getUser().getId());
            }
        }
    }
}
