package com.smarttimetable.student.service;

import com.smarttimetable.student.entity.Student;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.repository.StudentRepository;
import org.springframework.stereotype.Service;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import java.util.List;
import java.util.Optional;

@Service
public class StudentService {

    @org.springframework.beans.factory.annotation.Autowired
    private StudentRepository studentRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private DepartmentRepository departmentRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private CourseRepository courseRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private SectionRepository sectionRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarttimetable.common.repository.UserRepository userRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarttimetable.student.repository.QuizSubmissionRepository quizSubmissionRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarttimetable.student.repository.TopicPerformanceRepository topicPerformanceRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarttimetable.student.repository.EmailSubscriptionRepository emailSubscriptionRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarttimetable.student.repository.EmailNotificationLogRepository emailNotificationLogRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.smarttimetable.student.repository.StudentNotificationRepository studentNotificationRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.smarttimetable.faculty.repository.TeacherRepository teacherRepository;

    public List<Student> getAllStudents() {
        return studentRepository.findAll();
    }

    public Optional<Student> getStudentById(Long id) {
        return studentRepository.findById(id);
    }
    @org.springframework.transaction.annotation.Transactional
    public Student saveStudent(Student student) {
        if (student.getId() == null && student.getRegisterNumber() != null) {
            if (studentRepository.findByRegisterNumber(student.getRegisterNumber()).isPresent()) {
                throw new IllegalArgumentException("A student with Register Number " + student.getRegisterNumber() + " already exists!");
            }
        }
        if (teacherRepository != null) {
            String pMail = student.getEmail() != null ? student.getEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
            String cMail = student.getCollegeEmail() != null ? student.getCollegeEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
            for (com.smarttimetable.faculty.entity.Teacher t : teacherRepository.findAll()) {
                String tp = t.getPersonalEmail() != null ? t.getPersonalEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
                String tc = t.getCollegeEmail() != null ? t.getCollegeEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
                if ((!pMail.isEmpty() && (pMail.equals(tp) || pMail.equals(tc)))
                        || (!cMail.isEmpty() && (cMail.equals(tp) || cMail.equals(tc)))) {
                    throw new IllegalArgumentException("This email belongs to a Faculty member and cannot be registered as a Student.");
                }
            }
        }
        com.smarttimetable.admin.entity.Department resolvedDept = resolveOrCreateDepartment(student.getDepartment());
        if (resolvedDept != null) student.setDepartment(resolvedDept);

        com.smarttimetable.admin.entity.Course resolvedCourse = resolveOrCreateCourse(student.getCourse(), student.getDepartment());
        if (resolvedCourse != null) student.setCourse(resolvedCourse);

        com.smarttimetable.advisor.entity.Section resolvedSec = resolveOrCreateSection(
                student.getSection(), student.getDepartment(), student.getCourse(), student.getSemester());
        if (resolvedSec != null) student.setSection(resolvedSec);

        if (student.getId() == null && student.getSection() != null && student.getSection().getId() != null) {
            long currentCount = studentRepository.countBySectionId(student.getSection().getId());
            if (currentCount >= 80) {
                throw new IllegalStateException("Section has reached its maximum capacity of 80 students.");
            }
        }
        
        if (student.getId() == null && student.getUser() == null) {
            String username = student.getRegisterNumber().toLowerCase();
            String firstName = student.getFirstName() != null ? student.getFirstName().toUpperCase().split(" ")[0] : "";
            String phone = student.getPhone() != null ? student.getPhone().replaceAll("\\D", "") : "";
            String last4 = phone.length() >= 4 ? phone.substring(phone.length() - 4) : "0000";
            String password = firstName + last4;
            
            // Check for orphaned user record from previous deletion before cascade was added
            com.smarttimetable.common.entity.User user = userRepository.findByUsername(username).orElse(null);
            
            if (user == null) {
                user = new com.smarttimetable.common.entity.User(
                    username,
                    passwordEncoder.encode(password),
                    password,
                    com.smarttimetable.common.entity.Role.ROLE_STUDENT,
                    student.getEmail(),
                    true
                );
            } else {
                if (user.getRole() != null && user.getRole() != com.smarttimetable.common.entity.Role.ROLE_STUDENT) {
                    throw new IllegalArgumentException("Username '" + username + "' already belongs to a " + user.getRole().name() + " account.");
                }
                // Reuse orphaned user and reset password/email
                user.setPassword(passwordEncoder.encode(password));
                user.setRawPassword(password);
                user.setEmail(student.getEmail());
                user.setRole(com.smarttimetable.common.entity.Role.ROLE_STUDENT);
                user.setActive(true);
            }
            user = userRepository.save(user);
            student.setUser(user);
        }
        
        return studentRepository.save(student);
    }

    @org.springframework.transaction.annotation.Transactional
    public Student updateStudentDetails(Student existing, Student studentDetails, boolean allowAcademicUpdate) {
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

        if (allowAcademicUpdate) {
            if (studentDetails.getSemester() != null) {
                existing.setSemester(studentDetails.getSemester());
            }
            com.smarttimetable.admin.entity.Department resolvedDept = resolveOrCreateDepartment(studentDetails.getDepartment());
            if (resolvedDept != null) existing.setDepartment(resolvedDept);

            com.smarttimetable.admin.entity.Course resolvedCourse = resolveOrCreateCourse(studentDetails.getCourse(), existing.getDepartment());
            if (resolvedCourse != null) existing.setCourse(resolvedCourse);

            com.smarttimetable.advisor.entity.Section resolvedSec = resolveOrCreateSection(
                    studentDetails.getSection(), existing.getDepartment(), existing.getCourse(), existing.getSemester());
            if (resolvedSec != null) existing.setSection(resolvedSec);
        }

        if (existing.getUser() != null) {
            String syncedEmail = (studentDetails.getEmail() != null && !studentDetails.getEmail().isBlank())
                    ? studentDetails.getEmail()
                    : studentDetails.getCollegeEmail();
            if (syncedEmail != null && !syncedEmail.isBlank()) {
                existing.getUser().setEmail(syncedEmail);
            }
        }
        return studentRepository.save(existing);
    }

    private com.smarttimetable.admin.entity.Department resolveOrCreateDepartment(com.smarttimetable.admin.entity.Department dept) {
        if (dept == null) return null;
        if (dept.getId() != null) return dept;
        String key = (dept.getCode() != null && !dept.getCode().isBlank()) ? dept.getCode().trim() : dept.getName();
        if (key == null || key.isBlank()) return null;
        String cleanKey = key.trim();
        return departmentRepository.findByCode(cleanKey)
                .or(() -> departmentRepository.findByCode(cleanKey.toUpperCase()))
                .or(() -> departmentRepository.findByName(cleanKey))
                .orElseGet(() -> {
                    com.smarttimetable.admin.entity.Department d = new com.smarttimetable.admin.entity.Department();
                    d.setName(dept.getName() != null && !dept.getName().isBlank() ? dept.getName().trim() : cleanKey);
                    d.setCode(cleanKey.toUpperCase());
                    return departmentRepository.save(d);
                });
    }

    private com.smarttimetable.admin.entity.Course resolveOrCreateCourse(com.smarttimetable.admin.entity.Course course, com.smarttimetable.admin.entity.Department dept) {
        if (course == null) return null;
        if (course.getId() != null) return course;
        String key = (course.getCode() != null && !course.getCode().isBlank()) ? course.getCode().trim() : course.getName();
        if (key == null || key.isBlank()) return null;
        String cleanKey = key.trim();
        return courseRepository.findByCode(cleanKey)
                .or(() -> courseRepository.findByCode(cleanKey.toUpperCase()))
                .or(() -> courseRepository.findByName(cleanKey))
                .orElseGet(() -> {
                    com.smarttimetable.admin.entity.Course c = new com.smarttimetable.admin.entity.Course();
                    c.setName(course.getName() != null && !course.getName().isBlank() ? course.getName().trim() : cleanKey);
                    c.setCode(cleanKey.toUpperCase());
                    c.setDepartment(dept);
                    return courseRepository.save(c);
                });
    }

    private com.smarttimetable.advisor.entity.Section resolveOrCreateSection(
            com.smarttimetable.advisor.entity.Section sec,
            com.smarttimetable.admin.entity.Department dept,
            com.smarttimetable.admin.entity.Course course,
            Integer semester) {
        if (sec == null || sec.getSectionName() == null || sec.getSectionName().isBlank()) return null;
        if (sec.getId() != null) return sec;
        String normalizedSec = normalizeSectionName(
                sec.getSectionName(),
                dept != null ? dept.getCode() : null,
                semester
        );
        return sectionRepository.findAll().stream()
                .filter(s -> s.getSectionName() != null && s.getSectionName().equalsIgnoreCase(normalizedSec))
                .findFirst()
                .orElseGet(() -> {
                    com.smarttimetable.advisor.entity.Section s = new com.smarttimetable.advisor.entity.Section();
                    s.setSectionName(normalizedSec);
                    s.setCourse(course);
                    s.setSemester(semester != null ? semester : 3);
                    return sectionRepository.save(s);
                });
    }

    private String normalizeSectionName(String raw, String deptCode, Integer semester) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        // If duplicated like "2 CSE II CSE A" or "BTECH-CSE CSE II CSE A", keep the canonical trailing section
        java.util.regex.Matcher trail = java.util.regex.Pattern
                .compile("\\b(I|II|III|IV|[1-4])\\s+([A-Za-z&.-]+)\\s+([A-Za-z0-9]+)$", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(s);
        if (trail.find()) {
            return toRomanYear(trail.group(1)) + " " + trail.group(2).toUpperCase() + " " + trail.group(3).toUpperCase();
        }
        String dept = (deptCode != null && !deptCode.trim().isEmpty()) ? deptCode.trim().toUpperCase() : "CSE";
        int sem = semester != null ? semester : 3;
        String yr = toRomanYear(String.valueOf((sem + 1) / 2));
        if (s.matches("^[A-Za-z]$")) {
            return yr + " " + dept + " " + s.toUpperCase();
        }
        return s;
    }

    private String toRomanYear(String y) {
        String u = y == null ? "" : y.trim().toUpperCase();
        switch (u) {
            case "1": case "I": return "I";
            case "2": case "II": return "II";
            case "3": case "III": return "III";
            case "4": case "IV": return "IV";
            default: return u.isEmpty() ? "II" : u;
        }
    }

    @org.springframework.transaction.annotation.Transactional
    public List<Student> updateStudentsSemester(List<Long> studentIds, Integer newSemester, String note) {
        if (studentIds == null || studentIds.isEmpty()) {
            throw new IllegalArgumentException("Please select at least one student.");
        }
        if (newSemester == null || newSemester < 1 || newSemester > 8) {
            throw new IllegalArgumentException("Semester must be between 1 and 8.");
        }
        List<Student> targets = studentRepository.findAllById(studentIds);
        String cleanNote = (note != null && !note.trim().isEmpty()) ? (" - " + note.trim()) : "";
        String today = java.time.LocalDate.now().toString();
        for (Student st : targets) {
            Integer prevSem = st.getSemester();
            st.setSemester(newSemester);
            st.setSemesterMarked(true);
            String changeLabel = (prevSem != null ? ("Sem " + prevSem + " -> " + newSemester) : ("Sem " + newSemester))
                    + " (" + today + ")" + cleanNote;
            st.setSemesterChangeNote(changeLabel);
        }
        return studentRepository.saveAll(targets);
    }

    @org.springframework.transaction.annotation.Transactional
    public void deleteStudent(Long id) {
        if (id == null) return;
        Student student = studentRepository.findById(id).orElse(null);
        if (student == null) return;

        // Remove dependent quiz and notification records so deletion succeeds cleanly
        var submissions = quizSubmissionRepository.findByStudentId(id);
        if (submissions != null && !submissions.isEmpty()) {
            quizSubmissionRepository.deleteAll(submissions);
        }
        var topicPerfs = topicPerformanceRepository.findByStudentId(id);
        if (topicPerfs != null && !topicPerfs.isEmpty()) {
            topicPerformanceRepository.deleteAll(topicPerfs);
        }
        for (String mail : java.util.Arrays.asList(student.getEmail(), student.getCollegeEmail())) {
            if (mail != null && !mail.trim().isEmpty()) {
                var regs = studentNotificationRepository.findByEmail(mail.trim());
                if (regs != null && !regs.isEmpty()) {
                    studentNotificationRepository.deleteAll(regs);
                }
            }
        }

        // Gather linked website login account + any student user matching register number
        java.util.LinkedHashMap<Long, User> usersToDelete = new java.util.LinkedHashMap<>();
        if (student.getUser() != null && student.getUser().getId() != null) {
            usersToDelete.put(student.getUser().getId(), student.getUser());
        }
        if (student.getRegisterNumber() != null && !student.getRegisterNumber().trim().isEmpty()) {
            userRepository.findByUsernameIgnoreCase(student.getRegisterNumber().trim())
                    .filter(u -> u.getRole() == com.smarttimetable.common.entity.Role.ROLE_STUDENT)
                    .ifPresent(u -> usersToDelete.put(u.getId(), u));
        }

        student.setUser(null);
        studentRepository.save(student);
        studentRepository.delete(student);
        studentRepository.flush();

        for (User u : usersToDelete.values()) {
            emailSubscriptionRepository.findByUserId(u.getId())
                    .ifPresent(emailSubscriptionRepository::delete);
            var emailLogs = emailNotificationLogRepository.findByUserId(u.getId());
            if (emailLogs != null && !emailLogs.isEmpty()) {
                emailLogs.forEach(log -> log.setUser(null));
                emailNotificationLogRepository.saveAll(emailLogs);
            }
            userRepository.delete(u);
        }
        userRepository.flush();
    }

    @org.springframework.transaction.annotation.Transactional
    public java.util.Map<String, Object> deleteStudentsBulk(List<Long> studentIds) {
        if (studentIds == null || studentIds.isEmpty()) {
            throw new IllegalArgumentException("Please select at least one student to delete.");
        }
        List<Student> targets = studentRepository.findAllById(studentIds);
        List<String> deletedRolls = new java.util.ArrayList<>();
        List<String> deletedUsers = new java.util.ArrayList<>();
        int deletedCount = 0;

        for (Student st : targets) {
            if (st.getRegisterNumber() != null) {
                deletedRolls.add(st.getRegisterNumber());
            }
            if (st.getUser() != null && st.getUser().getUsername() != null) {
                deletedUsers.add(st.getUser().getUsername());
            }
            deleteStudent(st.getId());
            deletedCount++;
        }

        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("deletedCount", deletedCount);
        result.put("deletedRegisterNumbers", deletedRolls);
        result.put("removedUsernames", deletedUsers);
        result.put("message", "Permanently deleted " + deletedCount + " student(s) from database and revoked their website login access.");
        return result;
    }
}
