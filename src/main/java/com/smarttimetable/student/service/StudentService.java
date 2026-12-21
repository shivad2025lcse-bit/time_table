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
import java.util.Locale;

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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.smarttimetable.student.repository.QuizRetestRequestRepository quizRetestRequestRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.smarttimetable.faculty.repository.TeacherRepository teacherRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository sectionSemesterTimetableRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.smarttimetable.admin.service.AcademicCalendarService academicCalendarService;

    public List<Student> getAllStudents() {
        return studentRepository.findAll();
    }

    public Optional<Student> getStudentById(Long id) {
        return studentRepository.findById(id);
    }

    public Optional<Student> getStudentByUsername(String username) {
        if (username == null || username.isBlank()) return Optional.empty();
        String trimmed = username.trim();
        return userRepository.findByUsername(trimmed)
                .or(() -> userRepository.findByUsernameIgnoreCase(trimmed))
                .or(() -> userRepository.findByUsername(trimmed.toLowerCase(java.util.Locale.ROOT)))
                .flatMap(u -> studentRepository.findByUserId(u.getId()))
                .or(() -> studentRepository.findByRegisterNumberIgnoreCase(trimmed).stream().findFirst());
    }
    @org.springframework.transaction.annotation.Transactional
    public Student saveStudent(Student student) {
        if (student.getFirstName() != null) {
            student.setFirstName(student.getFirstName().trim());
        }
        if (student.getLastName() == null) {
            student.setLastName("");
        } else {
            student.setLastName(student.getLastName().trim());
        }
        String cleanReg = student.getRegisterNumber() != null ? student.getRegisterNumber().trim() : "";
        if (cleanReg.isEmpty()) {
            throw new IllegalArgumentException("Student Register Number is required.");
        }
        student.setRegisterNumber(cleanReg);
        if (student.getRollNumber() != null) {
            student.setRollNumber(student.getRollNumber().trim());
        }
        if (student.getId() == null) {
            boolean regExists = studentRepository.findByRegisterNumber(cleanReg).isPresent()
                    || !studentRepository.findByRegisterNumberIgnoreCase(cleanReg).isEmpty();
            if (regExists) {
                throw new IllegalArgumentException("A student with Register Number " + cleanReg + " already exists!");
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

        applyEnrollmentBatchAndSemesterAlignment(student, resolvedSec);

        if (student.getId() == null && student.getSection() != null && student.getSection().getId() != null) {
            long currentCount = studentRepository.countBySectionId(student.getSection().getId());
            if (currentCount >= 80) {
                throw new IllegalStateException("Section has reached its maximum capacity of 80 students.");
            }
        }
        
        if (student.getId() == null && student.getUser() == null) {
            String username = student.getRegisterNumber().toLowerCase(Locale.ROOT);
            String firstName = student.getFirstName() != null ? student.getFirstName().toUpperCase(Locale.ROOT).split(" ")[0] : "";
            String phone = student.getPhone() != null ? student.getPhone().replaceAll("\\D", "") : "";
            String last4 = phone.length() >= 4 ? phone.substring(phone.length() - 4) : "0000";
            String password = firstName + last4;
            
            String userEmail = (student.getEmail() != null && !student.getEmail().isBlank())
                    ? student.getEmail().trim()
                    : ((student.getCollegeEmail() != null && !student.getCollegeEmail().isBlank())
                        ? student.getCollegeEmail().trim()
                        : (username + "@sece.ac.in"));
            if (student.getEmail() == null || student.getEmail().isBlank()) {
                student.setEmail(userEmail);
            }
            if (student.getCollegeEmail() == null || student.getCollegeEmail().isBlank()) {
                student.setCollegeEmail(userEmail);
            }

            // Check for orphaned user record from previous deletion before cascade was added
            com.smarttimetable.common.entity.User user = userRepository.findByUsername(username).orElse(null);
            
            if (user == null) {
                user = new com.smarttimetable.common.entity.User(
                    username,
                    passwordEncoder.encode(password),
                    password,
                    com.smarttimetable.common.entity.Role.ROLE_STUDENT,
                    userEmail,
                    true
                );
            } else {
                if (user.getRole() != null && user.getRole() != com.smarttimetable.common.entity.Role.ROLE_STUDENT) {
                    throw new IllegalArgumentException("Username '" + username + "' already belongs to a " + user.getRole().name() + " account.");
                }
                if (studentRepository.findByUserId(user.getId()).isPresent()) {
                    throw new IllegalArgumentException("A student account with username '" + username + "' already exists!");
                }
                // Reuse orphaned user and reset password/email
                user.setPassword(passwordEncoder.encode(password));
                user.setRawPassword(password);
                user.setEmail(userEmail);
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
        if (studentDetails.getFirstName() != null && !studentDetails.getFirstName().trim().isEmpty()) {
            existing.setFirstName(studentDetails.getFirstName().trim());
        }
        if (studentDetails.getLastName() != null) {
            existing.setLastName(studentDetails.getLastName().trim());
        }
        if (studentDetails.getRollNumber() != null) {
            existing.setRollNumber(studentDetails.getRollNumber().trim());
        }
        if (studentDetails.getEmail() != null && !studentDetails.getEmail().trim().isEmpty()) {
            existing.setEmail(studentDetails.getEmail().trim());
        }
        if (studentDetails.getCollegeEmail() != null && !studentDetails.getCollegeEmail().trim().isEmpty()) {
            existing.setCollegeEmail(studentDetails.getCollegeEmail().trim());
        }
        if (teacherRepository != null) {
            String pMail = existing.getEmail() != null ? existing.getEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
            String cMail = existing.getCollegeEmail() != null ? existing.getCollegeEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
            for (com.smarttimetable.faculty.entity.Teacher t : teacherRepository.findAll()) {
                String tp = t.getPersonalEmail() != null ? t.getPersonalEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
                String tc = t.getCollegeEmail() != null ? t.getCollegeEmail().trim().toLowerCase(java.util.Locale.ROOT) : "";
                if ((!pMail.isEmpty() && (pMail.equals(tp) || pMail.equals(tc)))
                        || (!cMail.isEmpty() && (cMail.equals(tp) || cMail.equals(tc)))) {
                    throw new IllegalArgumentException("This email belongs to a Faculty member and cannot be registered as a Student.");
                }
            }
        }
        if (studentDetails.getPhone() != null) existing.setPhone(studentDetails.getPhone().trim());
        if (studentDetails.getParentPhone1() != null) existing.setParentPhone1(studentDetails.getParentPhone1().trim());
        if (studentDetails.getParentPhone2() != null) {
            existing.setParentPhone2(!studentDetails.getParentPhone2().trim().isEmpty()
                    ? studentDetails.getParentPhone2().trim() : null);
        }
        if (studentDetails.getResidentType() != null) existing.setResidentType(studentDetails.getResidentType().trim());
        if (studentDetails.getHostelBlock() != null) {
            existing.setHostelBlock(!studentDetails.getHostelBlock().trim().isEmpty()
                    ? studentDetails.getHostelBlock().trim() : null);
        }
        if (studentDetails.getRoomNumber() != null) {
            existing.setRoomNumber(!studentDetails.getRoomNumber().trim().isEmpty()
                    ? studentDetails.getRoomNumber().trim() : null);
        }

        if (allowAcademicUpdate) {
            if (studentDetails.getRegisterNumber() != null && !studentDetails.getRegisterNumber().trim().isEmpty()) {
                String newRegNo = studentDetails.getRegisterNumber().trim();
                String currentRegNo = existing.getRegisterNumber() != null ? existing.getRegisterNumber().trim() : "";
                if (!newRegNo.equalsIgnoreCase(currentRegNo)) {
                    boolean dup = studentRepository.findByRegisterNumberIgnoreCase(newRegNo).stream()
                            .anyMatch(s -> !s.getId().equals(existing.getId()));
                    if (dup) {
                        throw new IllegalArgumentException("A student with Register Number " + newRegNo + " already exists!");
                    }
                }
                existing.setRegisterNumber(newRegNo);
                if (existing.getUser() != null) {
                    String newUsername = newRegNo.toLowerCase(java.util.Locale.ROOT);
                    Optional<User> dupUser = userRepository.findByUsername(newUsername);
                    if (dupUser.isPresent() && !dupUser.get().getId().equals(existing.getUser().getId())) {
                        throw new IllegalArgumentException("Username '" + newUsername + "' is already in use.");
                    }
                    existing.getUser().setUsername(newUsername);
                }
            }
            if (studentDetails.getEnrollmentDate() != null) {
                existing.setEnrollmentDate(studentDetails.getEnrollmentDate());
            }
            if (studentDetails.getEntryType() != null && !studentDetails.getEntryType().trim().isEmpty()) {
                existing.setEntryType(com.smarttimetable.common.util.AcademicYearUtils.isLateralEntry(studentDetails.getEntryType())
                        ? "LATERAL_ENTRY" : "REGULAR");
            }
            if (studentDetails.getBatchStartYear() != null) {
                existing.setBatchStartYear(studentDetails.getBatchStartYear());
            }
            if (studentDetails.getSemester() != null) {
                existing.setSemester(studentDetails.getSemester());
            }
            if (studentDetails.getAcademicYear() != null) {
                String normAy = com.smarttimetable.common.util.AcademicYearUtils.normalizeAcademicYear(studentDetails.getAcademicYear());
                existing.setAcademicYear(normAy.isEmpty() ? null : normAy);
            } else if (studentDetails.getSemester() != null || studentDetails.getBatchStartYear() != null) {
                Integer effectiveBatch = resolveEffectiveStudentBatchStartYear(existing);
                if (effectiveBatch != null) {
                    existing.setBatchStartYear(effectiveBatch);
                    Integer semEff = existing.getSemester() != null ? existing.getSemester() : 1;
                    String nextAy = com.smarttimetable.common.util.AcademicYearUtils.academicYearForBatchAndSemester(effectiveBatch, semEff);
                    if (!nextAy.isEmpty()) {
                        existing.setAcademicYear(nextAy);
                    }
                }
            }
            com.smarttimetable.admin.entity.Department resolvedDept = resolveOrCreateDepartment(studentDetails.getDepartment());
            if (resolvedDept != null) existing.setDepartment(resolvedDept);

            com.smarttimetable.admin.entity.Course resolvedCourse = resolveOrCreateCourse(studentDetails.getCourse(), existing.getDepartment());
            if (resolvedCourse != null) existing.setCourse(resolvedCourse);

            com.smarttimetable.advisor.entity.Section resolvedSec = resolveOrCreateSection(
                    studentDetails.getSection(), existing.getDepartment(), existing.getCourse(), existing.getSemester());
            if (resolvedSec != null) {
                boolean sectionChanged = existing.getSection() == null || !existing.getSection().getId().equals(resolvedSec.getId());
                if (sectionChanged && resolvedSec.getId() != null && studentRepository.countBySectionId(resolvedSec.getId()) >= 80) {
                    throw new IllegalStateException("Section has reached its maximum capacity of 80 students.");
                }
                existing.setSection(resolvedSec);
            }
        }

        if (existing.getUser() != null) {
            String syncedEmail = (existing.getEmail() != null && !existing.getEmail().isBlank())
                    ? existing.getEmail()
                    : existing.getCollegeEmail();
            if (syncedEmail != null && !syncedEmail.isBlank()) {
                existing.getUser().setEmail(syncedEmail);
            }
            userRepository.save(existing.getUser());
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
                .or(() -> departmentRepository.findByCode(cleanKey.toUpperCase(Locale.ROOT)))
                .or(() -> departmentRepository.findByName(cleanKey))
                .orElseGet(() -> {
                    com.smarttimetable.admin.entity.Department d = new com.smarttimetable.admin.entity.Department();
                    d.setName(dept.getName() != null && !dept.getName().isBlank() ? dept.getName().trim() : cleanKey);
                    d.setCode(cleanKey.toUpperCase(Locale.ROOT));
                    return departmentRepository.save(d);
                });
    }

    private com.smarttimetable.admin.entity.Course resolveOrCreateCourse(com.smarttimetable.admin.entity.Course course, com.smarttimetable.admin.entity.Department dept) {
        if (course == null && dept == null) return null;
        if (course != null && course.getId() != null) return course;
        String key = course != null
                ? ((course.getCode() != null && !course.getCode().isBlank()) ? course.getCode().trim() : course.getName())
                : null;
        if ((key == null || key.isBlank()) && dept == null) return null;
        if (dept != null) {
            return com.smarttimetable.common.util.IndianDegreeUtils.resolveOrCreateCourse(courseRepository, dept, key);
        }
        String cleanKey = com.smarttimetable.common.util.IndianDegreeUtils.normalizeCourseCode(key, null);
        return courseRepository.findByCode(cleanKey)
                .or(() -> courseRepository.findByName(cleanKey))
                .orElseGet(() -> {
                    com.smarttimetable.admin.entity.Course c = new com.smarttimetable.admin.entity.Course();
                    c.setName(course != null && course.getName() != null && !course.getName().isBlank() ? course.getName().trim() : cleanKey);
                    c.setCode(cleanKey);
                    c.setDepartment(dept);
                    return courseRepository.save(c);
                });
    }

    private com.smarttimetable.advisor.entity.Section resolveOrCreateSection(
            com.smarttimetable.advisor.entity.Section sec,
            com.smarttimetable.admin.entity.Department dept,
            com.smarttimetable.admin.entity.Course course,
            Integer semester) {
        if (sec == null) return null;
        if (sec.getId() != null) {
            return sectionRepository.findById(sec.getId()).orElse(sec);
        }
        if (sec.getSectionName() == null || sec.getSectionName().isBlank()) return null;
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

    private static String normalizeSectionName(String raw, String deptCode, Integer semester) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        // If duplicated like "2 CSE II CSE A" or "BTECH-CSE CSE II CSE A", keep the canonical trailing section
        java.util.regex.Matcher trail = java.util.regex.Pattern
                .compile("\\b(I|II|III|IV|[1-4])\\s+([A-Za-z&.-]+)\\s+([A-Za-z0-9]+)$", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(s);
        if (trail.find()) {
            return toRomanYear(trail.group(1)) + " " + trail.group(2).toUpperCase(Locale.ROOT) + " " + trail.group(3).toUpperCase(Locale.ROOT);
        }
        String dept = (deptCode != null && !deptCode.trim().isEmpty()) ? deptCode.trim().toUpperCase(Locale.ROOT) : "CSE";
        int sem = semester != null ? semester : 3;
        String yr = toRomanYear(String.valueOf((sem + 1) / 2));
        if (s.matches("^[A-Za-z]$")) {
            return yr + " " + dept + " " + s.toUpperCase(Locale.ROOT);
        }
        return s;
    }

    private static String toRomanYear(String y) {
        String u = y == null ? "" : y.trim().toUpperCase(Locale.ROOT);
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
        return updateStudentsSemester(studentIds, newSemester, null, note);
    }

    @org.springframework.transaction.annotation.Transactional
    public List<Student> updateStudentsSemester(List<Long> studentIds, Integer newSemester, String academicYear, String note) {
        if (studentIds == null || studentIds.isEmpty()) {
            throw new IllegalArgumentException("Please select at least one student.");
        }
        if (newSemester == null || newSemester < 1 || newSemester > 8) {
            throw new IllegalArgumentException("Semester must be between 1 and 8.");
        }
        String normAy = com.smarttimetable.common.util.AcademicYearUtils.normalizeAcademicYear(academicYear);
        List<Student> targets = studentRepository.findAllById(studentIds);
        String cleanNote = (note != null && !note.trim().isEmpty()) ? (" - " + note.trim()) : "";
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        for (Student st : targets) {
            Integer prevSem = st.getSemester();
            st.setSemester(newSemester);
            String effectiveTargetAy = normAy;
            if (effectiveTargetAy.isEmpty()) {
                Integer batch = resolveEffectiveStudentBatchStartYear(st, prevSem != null ? prevSem : newSemester);
                if (batch != null) {
                    st.setBatchStartYear(batch);
                    effectiveTargetAy = com.smarttimetable.common.util.AcademicYearUtils.academicYearForBatchAndSemester(batch, newSemester);
                }
            }
            if (!effectiveTargetAy.isEmpty()) {
                st.setAcademicYear(effectiveTargetAy);
            }
            st.setSemesterMarked(true);
            String changeLabel = (prevSem != null ? ("Sem " + prevSem + " -> " + newSemester) : ("Sem " + newSemester))
                    + (!effectiveTargetAy.isEmpty() ? (" (" + effectiveTargetAy + ")") : "")
                    + " (" + today + ")" + cleanNote;
            st.setSemesterChangeNote(changeLabel.length() > 200 ? changeLabel.substring(0, 200) : changeLabel);
        }
        return studentRepository.saveAll(targets);
    }

    private void applyEnrollmentBatchAndSemesterAlignment(Student student, com.smarttimetable.advisor.entity.Section resolvedSec) {
        if (student == null) return;
        java.time.LocalDate enrollDate = student.getEnrollmentDate() != null
                ? student.getEnrollmentDate()
                : java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        student.setEnrollmentDate(enrollDate);

        boolean isLateral = com.smarttimetable.common.util.AcademicYearUtils.isLateralEntry(student.getEntryType());
        student.setEntryType(isLateral ? "LATERAL_ENTRY" : "REGULAR");

        Integer explicitSem = student.getSemester();
        String explicitAy = com.smarttimetable.common.util.AcademicYearUtils.normalizeAcademicYear(student.getAcademicYear());
        Integer explicitBatch = student.getBatchStartYear();

        // Inspect existing classmates & section cohort metadata when enrolling into a class
        List<Student> classmates = (resolvedSec != null && resolvedSec.getId() != null)
                ? studentRepository.findBySectionId(resolvedSec.getId())
                : java.util.Collections.emptyList();

        Integer classSem = null;
        String classAy = "";
        Integer classBatch = null;

        if (!classmates.isEmpty()) {
            // Find the dominant/active semester & batch among existing classmates
            java.util.Map<Integer, Long> semCounts = new java.util.LinkedHashMap<>();
            for (Student c : classmates) {
                if (c.getSemester() != null) {
                    semCounts.merge(c.getSemester(), 1L, Long::sum);
                }
            }
            classSem = semCounts.entrySet().stream()
                    .max(java.util.Map.Entry.comparingByValue())
                    .map(java.util.Map.Entry::getKey)
                    .orElse(null);

            for (Student c : classmates) {
                if (classSem != null && !java.util.Objects.equals(c.getSemester(), classSem)) continue;
                if (classBatch == null && c.getBatchStartYear() != null) classBatch = c.getBatchStartYear();
                if (classAy.isEmpty() && c.getAcademicYear() != null && !c.getAcademicYear().isBlank()) {
                    classAy = com.smarttimetable.common.util.AcademicYearUtils.normalizeAcademicYear(c.getAcademicYear());
                }
            }
            if (classBatch == null) {
                classBatch = classmates.stream().map(Student::getBatchStartYear).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            }
            if (classAy.isEmpty()) {
                classAy = classmates.stream()
                        .map(Student::getAcademicYear)
                        .map(com.smarttimetable.common.util.AcademicYearUtils::normalizeAcademicYear)
                        .filter(s -> !s.isEmpty())
                        .findFirst().orElse("");
            }
        }

        if (resolvedSec != null) {
            if (classSem == null && resolvedSec.getSemester() != null) classSem = resolvedSec.getSemester();
            if (classBatch == null && resolvedSec.getBatchStartYear() != null) classBatch = resolvedSec.getBatchStartYear();
            if (classAy.isEmpty() && resolvedSec.getActiveAcademicYear() != null) {
                classAy = com.smarttimetable.common.util.AcademicYearUtils.normalizeAcademicYear(resolvedSec.getActiveAcademicYear());
            }
            if (sectionSemesterTimetableRepository != null && resolvedSec.getId() != null) {
                var latest = com.smarttimetable.common.util.AcademicYearUtils.resolveLatestForSection(resolvedSec, sectionSemesterTimetableRepository);
                if (classSem == null && latest.semester() != null) classSem = latest.semester();
                if (classAy.isEmpty() && latest.academicYear() != null) classAy = latest.academicYear();
            }
        }

        int finalSem;
        var activeCalOpt = academicCalendarService != null ? academicCalendarService.getActiveCalendar() : Optional.<com.smarttimetable.admin.entity.AcademicCalendar>empty();
        Integer sectionStudyYr = resolvedSec != null
                ? com.smarttimetable.admin.service.AcademicCalendarService.extractStudyYearFromSection(resolvedSec.getSectionName())
                : null;
        boolean calIsOdd = activeCalOpt.isPresent() && "ODD".equalsIgnoreCase(activeCalOpt.get().getSemesterType());
        int calAlignedSem = (sectionStudyYr != null && sectionStudyYr >= 1 && sectionStudyYr <= 4)
                ? (calIsOdd ? (sectionStudyYr * 2 - 1) : (sectionStudyYr * 2))
                : (calIsOdd ? 1 : 2);
        if (isLateral) {
            // Lateral entry students join directly in 2nd year (Sem 3 or 4) — align to existing classmates or active calendar semester
            if (classSem != null && classSem >= 3) {
                finalSem = (explicitSem != null && explicitSem >= 3 && explicitSem.equals(classSem)) ? explicitSem : classSem;
            } else if (explicitSem != null && explicitSem >= 3) {
                finalSem = explicitSem;
            } else {
                finalSem = calIsOdd ? 3 : (activeCalOpt.isPresent() ? 4 : 3);
            }
        } else {
            finalSem = explicitSem != null ? explicitSem : (classSem != null ? classSem : (activeCalOpt.isPresent() ? calAlignedSem : 1));
        }
        student.setSemester(finalSem);

        int yrOfStudy = com.smarttimetable.common.util.AcademicYearUtils.yearOfStudyForSemester(finalSem, resolvedSec);
        Integer finalBatch = explicitBatch;
        if (finalBatch == null && !explicitAy.isEmpty()) {
            finalBatch = com.smarttimetable.common.util.AcademicYearUtils.batchStartYearFromAcademicYearAndSemester(explicitAy, finalSem);
        }
        if (finalBatch == null) {
            boolean classMatchesStudyYear = classSem != null
                    && com.smarttimetable.common.util.AcademicYearUtils.yearOfStudyForSemester(classSem, resolvedSec) == yrOfStudy;
            if (isLateral || (!classmates.isEmpty() && classMatchesStudyYear)) {
                if (classBatch != null) {
                    finalBatch = classBatch;
                } else if (!classAy.isEmpty()) {
                    finalBatch = com.smarttimetable.common.util.AcademicYearUtils.batchStartYearFromAcademicYearAndSemester(classAy, finalSem);
                }
            }
        }
        if (finalBatch == null) {
            finalBatch = com.smarttimetable.common.util.AcademicYearUtils.deriveBatchStartYear(enrollDate, yrOfStudy);
        }
        student.setBatchStartYear(finalBatch);

        String finalAy = explicitAy;
        if (finalAy.isEmpty()) {
            if (isLateral && !classAy.isEmpty() && classSem != null && classSem == finalSem) {
                finalAy = classAy;
            } else {
                finalAy = com.smarttimetable.common.util.AcademicYearUtils.academicYearForBatchAndSemester(finalBatch, finalSem);
            }
        }
        student.setAcademicYear(finalAy);

        if (resolvedSec != null && resolvedSec.getId() != null) {
            boolean secChanged = false;
            if (resolvedSec.getBatchStartYear() == null) {
                resolvedSec.setBatchStartYear(finalBatch);
                resolvedSec.setBatchEndYear(finalBatch + 4);
                secChanged = true;
            }
            if ((resolvedSec.getActiveAcademicYear() == null || resolvedSec.getActiveAcademicYear().isBlank()) && !finalAy.isEmpty()) {
                resolvedSec.setActiveAcademicYear(finalAy);
                secChanged = true;
            }
            if (secChanged) {
                sectionRepository.save(resolvedSec);
            }
        }
    }

    private static Integer resolveEffectiveStudentBatchStartYear(Student st) {
        return resolveEffectiveStudentBatchStartYear(st, st != null ? st.getSemester() : null);
    }

    private static Integer resolveEffectiveStudentBatchStartYear(Student st, Integer referenceSemester) {
        if (st == null) return null;
        if (st.getBatchStartYear() != null) return st.getBatchStartYear();
        Integer refSem = referenceSemester != null ? referenceSemester : st.getSemester();
        if (st.getAcademicYear() != null && !st.getAcademicYear().isBlank()) {
            Integer derivedFromAy = com.smarttimetable.common.util.AcademicYearUtils
                    .batchStartYearFromAcademicYearAndSemester(st.getAcademicYear(), refSem);
            if (derivedFromAy != null) return derivedFromAy;
        }
        if (st.getSection() != null && st.getSection().getBatchStartYear() != null) {
            return st.getSection().getBatchStartYear();
        }
        if (st.getEnrollmentDate() != null) {
            int yr = com.smarttimetable.common.util.AcademicYearUtils.yearOfStudyForSemester(refSem, st.getSection());
            return com.smarttimetable.common.util.AcademicYearUtils.deriveBatchStartYear(st.getEnrollmentDate(), yr);
        }
        return null;
    }

    @org.springframework.transaction.annotation.Transactional
    public void deleteStudent(Long id) {
        if (id == null) return;
        Student student = studentRepository.findById(id).orElse(null);
        if (student == null) return;

        // Remove dependent quiz and notification records so deletion succeeds cleanly
        if (quizRetestRequestRepository != null) {
            var retests = quizRetestRequestRepository.findByStudentIdOrderByRequestedAtDesc(id);
            if (retests != null && !retests.isEmpty()) {
                quizRetestRequestRepository.deleteAll(retests);
            }
        }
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
            userRepository.findAllByUsernameIgnoreCase(student.getRegisterNumber().trim()).stream()
                    .filter(u -> u.getRole() == com.smarttimetable.common.entity.Role.ROLE_STUDENT)
                    .forEach(u -> usersToDelete.put(u.getId(), u));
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
