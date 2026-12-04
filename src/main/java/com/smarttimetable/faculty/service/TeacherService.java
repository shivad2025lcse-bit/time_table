package com.smarttimetable.faculty.service;

import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.entity.FacultyTimetable;
import com.smarttimetable.faculty.repository.FacultyTimetableRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.entity.CustomVenue;
import com.smarttimetable.admin.repository.CustomVenueRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.repository.QuizRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.faculty.repository.FacultyAvailabilityRepository;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.common.entity.User;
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

    @Autowired(required = false)
    private StudentRepository studentRepository;

    @Autowired(required = false)
    private FacultyTimetableRepository facultyTimetableRepository;

    @Autowired(required = false)
    private CustomVenueRepository customVenueRepository;

    @Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public Teacher updateTeacherDetails(Teacher existing, Teacher teacherDetails) {
        if (teacherDetails.getEmployeeId() != null && !teacherDetails.getEmployeeId().isEmpty()) {
            existing.setEmployeeId(teacherDetails.getEmployeeId().trim());
        }
        existing.setFirstName(teacherDetails.getFirstName() != null ? teacherDetails.getFirstName().trim() : "");
        existing.setLastName(teacherDetails.getLastName() != null ? teacherDetails.getLastName().trim() : "");
        if (teacherDetails.getDesignation() != null) {
            existing.setDesignation(teacherDetails.getDesignation().trim());
        }
        if (teacherDetails.getDisplayName() != null && !teacherDetails.getDisplayName().isBlank()) {
            existing.setDisplayName(teacherDetails.getDisplayName().trim());
        } else {
            String ln = existing.getLastName() != null && !existing.getLastName().equals(".") ? existing.getLastName() : "";
            String fullName = (existing.getFirstName() + (ln.isEmpty() ? "" : " " + ln)).trim();
            if (!fullName.isEmpty()) existing.setDisplayName(fullName);
        }
        if (teacherDetails.getPersonalEmail() != null) {
            existing.setPersonalEmail(teacherDetails.getPersonalEmail().trim());
        }
        existing.setCollegeEmail(teacherDetails.getCollegeEmail() != null ? teacherDetails.getCollegeEmail().trim() : "");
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

    private static String normPersonName(String first, String last) {
        return ((first != null ? first : "") + " " + (last != null ? last : ""))
                .trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private void assertNotStudentAccount(Teacher teacher) {
        if (teacher == null) return;
        String empId = teacher.getEmployeeId() != null ? teacher.getEmployeeId().trim() : "";
        String pEmail = teacher.getPersonalEmail() != null ? teacher.getPersonalEmail().trim().toLowerCase(Locale.ROOT) : "";
        String cEmail = teacher.getCollegeEmail() != null ? teacher.getCollegeEmail().trim().toLowerCase(Locale.ROOT) : "";

        if (studentRepository != null) {
            for (Student s : studentRepository.findAll()) {
                if (!empId.isEmpty() && s.getRegisterNumber() != null
                        && empId.equalsIgnoreCase(s.getRegisterNumber().trim())) {
                    throw new IllegalArgumentException(
                            "Register Number '" + empId + "' belongs to an enrolled Student and cannot be added as Faculty.");
                }
                String sEmail = s.getEmail() != null ? s.getEmail().trim().toLowerCase(Locale.ROOT) : "";
                String sColEmail = s.getCollegeEmail() != null ? s.getCollegeEmail().trim().toLowerCase(Locale.ROOT) : "";
                if ((!pEmail.isEmpty() && (pEmail.equals(sEmail) || pEmail.equals(sColEmail)))
                        || (!cEmail.isEmpty() && (cEmail.equals(sEmail) || cEmail.equals(sColEmail)))) {
                    throw new IllegalArgumentException(
                            "Student email '" + (!cEmail.isEmpty() ? cEmail : pEmail) + "' cannot be registered as Faculty.");
                }
            }
        }
    }

    public void alignFacultySchemaOnStartup() {
        if (jdbcTemplate == null) return;
        try { jdbcTemplate.execute("ALTER TABLE teachers ALTER COLUMN personal_email SET NULL"); } catch (Exception ignored) {}
        try { jdbcTemplate.execute("ALTER TABLE teachers ALTER COLUMN last_name SET NULL"); } catch (Exception ignored) {}
        try { jdbcTemplate.execute("UPDATE teachers SET personal_email = NULL WHERE personal_email IS NOT NULL"); } catch (Exception ignored) {}
    }

    public Teacher saveTeacher(Teacher teacher) {
        if (teacher.getFirstName() != null) teacher.setFirstName(teacher.getFirstName().trim());
        if (teacher.getLastName() == null) teacher.setLastName("");
        else teacher.setLastName(teacher.getLastName().trim());
        if (teacher.getEmployeeId() != null) teacher.setEmployeeId(teacher.getEmployeeId().trim());
        if (teacher.getDesignation() != null) teacher.setDesignation(teacher.getDesignation().trim());
        if (teacher.getDisplayName() == null || teacher.getDisplayName().isBlank()) {
            String ln = teacher.getLastName() != null && !teacher.getLastName().equals(".") ? teacher.getLastName() : "";
            String full = ((teacher.getFirstName() != null ? teacher.getFirstName() : "") + (ln.isEmpty() ? "" : " " + ln)).trim();
            if (!full.isEmpty()) teacher.setDisplayName(full);
        }
        assertNotStudentAccount(teacher);
        Department resolvedDept = resolveOrCreateDepartment(teacher.getDepartment());
        if (resolvedDept != null) {
            teacher.setDepartment(resolvedDept);
        }
        if (teacher.getId() == null && teacher.getUser() == null) {
            String rawFull = teacher.getFirstName() != null ? teacher.getFirstName() : "";
            String cleanForSplit = rawFull.replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "").trim();
            String[] words = cleanForSplit.split("\\s+");
            String firstWord = words.length > 0 ? words[0] : "";
            String lastWord = (teacher.getLastName() != null && !teacher.getLastName().isBlank())
                    ? teacher.getLastName()
                    : (words.length > 1 ? words[words.length - 1] : "");

            String firstName = firstWord.toLowerCase().replaceAll("[^a-z]", "");
            String lastName = lastWord.toLowerCase().replaceAll("[^a-z]", "");
            
            String firstPart = firstName.length() >= 4 ? firstName.substring(0, 4) : firstName;
            String lastPart = lastName.length() >= 1 ? lastName.substring(0, 1) : lastName;
            
            String baseUser = firstPart + lastPart + "012345";
            String username = "f" + baseUser;
            String initialPassword = "password123";
            
            User user = userRepository.findByUsernameIgnoreCase(username).orElse(null);
            
            if (user == null) {
                user = new User(
                    username, 
                    passwordEncoder.encode(initialPassword), 
                    initialPassword,
                    Role.ROLE_FACULTY, 
                    teacher.getCollegeEmail(), 
                    true
                );
            } else {
                if (user.getRole() != null && user.getRole() != Role.ROLE_FACULTY) {
                    throw new IllegalArgumentException(
                            "Account '" + username + "' already exists as " + user.getRole().name() + " and cannot be converted to Faculty.");
                }
                user.setPassword(passwordEncoder.encode(initialPassword));
                user.setRawPassword(initialPassword);
                user.setEmail(teacher.getCollegeEmail());
                user.setRole(Role.ROLE_FACULTY);
                user.setActive(true);
            }
            
            user = userRepository.save(user);
            teacher.setUser(user);
        }
        return teacherRepository.save(teacher);
    }

    @Transactional
    public Map<String, Object> purgeMisplacedStudentTeachers() {
        int removedTeachers = 0;
        int removedFacultyTimetables = 0;
        int removedInvalidVenues = 0;

        Set<String> studentEmails = new HashSet<>();
        Set<String> studentRegNums = new HashSet<>();
        Set<Long> studentUserIds = new HashSet<>();
        Set<String> studentUsernames = new HashSet<>();
        Set<String> studentFullNames = new HashSet<>();

        if (studentRepository != null) {
            for (Student s : studentRepository.findAll()) {
                if (s.getRegisterNumber() != null && !s.getRegisterNumber().isBlank()) {
                    String reg = s.getRegisterNumber().trim().toLowerCase(Locale.ROOT);
                    studentRegNums.add(reg);
                    studentUsernames.add(reg);
                }
                if (s.getEmail() != null && !s.getEmail().isBlank()) {
                    studentEmails.add(s.getEmail().trim().toLowerCase(Locale.ROOT));
                }
                if (s.getCollegeEmail() != null && !s.getCollegeEmail().isBlank()) {
                    studentEmails.add(s.getCollegeEmail().trim().toLowerCase(Locale.ROOT));
                }
                if (s.getUser() != null) {
                    studentUserIds.add(s.getUser().getId());
                    if (s.getUser().getUsername() != null) {
                        studentUsernames.add(s.getUser().getUsername().trim().toLowerCase(Locale.ROOT));
                    }
                }
                String full = normPersonName(s.getFirstName(), s.getLastName());
                if (!full.isBlank()) {
                    studentFullNames.add(full);
                }
            }
        }

        for (User u : userRepository.findAll()) {
            if (u.getRole() == Role.ROLE_STUDENT) {
                studentUserIds.add(u.getId());
                if (u.getUsername() != null && !u.getUsername().isBlank()) {
                    studentUsernames.add(u.getUsername().trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        Set<String> purgedTeacherKeys = new HashSet<>(studentUsernames);
        for (Teacher t : new ArrayList<>(teacherRepository.findAll())) {
            String emp = t.getEmployeeId() != null ? t.getEmployeeId().trim() : "";
            String pEmail = t.getPersonalEmail() != null ? t.getPersonalEmail().trim().toLowerCase(Locale.ROOT) : "";
            String cEmail = t.getCollegeEmail() != null ? t.getCollegeEmail().trim().toLowerCase(Locale.ROOT) : "";
            String full = normPersonName(t.getFirstName(), t.getLastName());
            String subj = t.getSubjectHandling() != null ? t.getSubjectHandling().trim() : "";

            boolean userMatch = t.getUser() != null && studentUserIds.contains(t.getUser().getId());
            boolean regMatch = !emp.isEmpty() && studentRegNums.contains(emp.toLowerCase(Locale.ROOT));
            boolean emailMatch = (!pEmail.isEmpty() && studentEmails.contains(pEmail))
                    || (!cEmail.isEmpty() && studentEmails.contains(cEmail));
            boolean syntheticStudentImportMatch = emp.matches("^EMP\\d+$")
                    && "General".equalsIgnoreCase(subj)
                    && !full.isBlank()
                    && studentFullNames.contains(full);

            if (userMatch || regMatch || emailMatch || syntheticStudentImportMatch) {
                if (t.getUser() != null && t.getUser().getUsername() != null) {
                    purgedTeacherKeys.add(t.getUser().getUsername().trim().toLowerCase(Locale.ROOT));
                }
                if (!emp.isEmpty()) {
                    purgedTeacherKeys.add(emp.toLowerCase(Locale.ROOT));
                }
                deleteTeacher(t.getId());
                removedTeachers++;
            }
        }

        if (facultyTimetableRepository != null) {
            for (FacultyTimetable ft : new ArrayList<>(facultyTimetableRepository.findAll())) {
                String uname = ft.getUsername() != null ? ft.getUsername().trim().toLowerCase(Locale.ROOT) : "";
                if (!uname.isEmpty() && purgedTeacherKeys.contains(uname)) {
                    facultyTimetableRepository.delete(ft);
                    removedFacultyTimetables++;
                }
            }
        }

        if (customVenueRepository != null) {
            for (CustomVenue cv : new ArrayList<>(customVenueRepository.findAll())) {
                String name = cv.getName() != null ? cv.getName() : "";
                String block = cv.getBlock() != null ? cv.getBlock() : "";
                String cap = cv.getCapacity() != null ? cv.getCapacity() : "";
                String vType = cv.getVenueType() != null ? cv.getVenueType() : "";
                if (name.contains("@") || block.contains("@") || cap.contains("@") || vType.contains("@")) {
                    customVenueRepository.delete(cv);
                    removedInvalidVenues++;
                }
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("removedTeachers", removedTeachers);
        summary.put("removedFacultyTimetables", removedFacultyTimetables);
        summary.put("removedInvalidVenues", removedInvalidVenues);
        return summary;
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

            if (facultyTimetableRepository != null) {
                if (teacher.getUser() != null && teacher.getUser().getUsername() != null) {
                    facultyTimetableRepository.findByUsernameIgnoreCase(teacher.getUser().getUsername().trim())
                            .ifPresent(facultyTimetableRepository::delete);
                }
                if (teacher.getEmployeeId() != null && !teacher.getEmployeeId().isBlank()) {
                    facultyTimetableRepository.findByUsernameIgnoreCase(teacher.getEmployeeId().trim())
                            .ifPresent(facultyTimetableRepository::delete);
                }
            }
            
            // Delete teacher
            teacherRepository.deleteById(id);
            
            // Delete user if exists and not a Student/Admin account
            if (teacher.getUser() != null && teacher.getUser().getRole() == Role.ROLE_FACULTY) {
                userRepository.deleteById(teacher.getUser().getId());
            }
        }
    }
}
