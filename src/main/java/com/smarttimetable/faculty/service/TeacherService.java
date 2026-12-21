package com.smarttimetable.faculty.service;

import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.entity.FacultyTimetable;
import com.smarttimetable.faculty.repository.FacultyTimetableRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.entity.CustomVenue;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.repository.CustomVenueRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.faculty.repository.FacultyLeaveRepository;
import com.smarttimetable.faculty.repository.TemporaryTimetableChangeRepository;
import com.smarttimetable.student.repository.EmailNotificationLogRepository;
import com.smarttimetable.student.repository.EmailSubscriptionRepository;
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
    private SubjectRepository subjectRepository;

    @Autowired(required = false)
    private FacultyLeaveRepository facultyLeaveRepository;

    @Autowired(required = false)
    private TemporaryTimetableChangeRepository temporaryTimetableChangeRepository;

    @Autowired(required = false)
    private EmailSubscriptionRepository emailSubscriptionRepository;

    @Autowired(required = false)
    private EmailNotificationLogRepository emailNotificationLogRepository;

    @Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public Teacher updateTeacherDetails(Teacher existing, Teacher teacherDetails) {
        if (existing == null || teacherDetails == null) {
            throw new IllegalArgumentException("Teacher record and update details are required.");
        }
        assertNotStudentAccount(existing);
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
        if (existing.getUser() == null) {
            ensureFacultyUserAccount(existing);
        } else if (teacherDetails.getCollegeEmail() != null && !teacherDetails.getCollegeEmail().isBlank()) {
            existing.getUser().setEmail(teacherDetails.getCollegeEmail().trim());
        }
        return teacherRepository.save(existing);
    }

    /**
     * Builds a unique, collision-free faculty login username and default password ("password123")
     * whenever a new faculty member is created or discovered from a timetable.
     */
    public User ensureFacultyUserAccount(Teacher teacher) {
        if (teacher == null) return null;
        if (teacher.getUser() != null) return teacher.getUser();

        String rawFull = teacher.getDisplayName() != null && !teacher.getDisplayName().isBlank()
                ? teacher.getDisplayName()
                : (teacher.getFirstName() != null ? teacher.getFirstName() : "");
        String cleanForSplit = rawFull.replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "").trim();
        String[] rawWords = cleanForSplit.split("[\\s.]+");
        List<String> alphaWords = new ArrayList<>();
        for (String w : rawWords) {
            String letters = w.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
            if (!letters.isEmpty()) {
                alphaWords.add(letters);
            }
        }
        String lastFromField = teacher.getLastName() != null
                ? teacher.getLastName().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "")
                : "";

        String firstWord = "";
        String lastWord = "";
        for (String aw : alphaWords) {
            if (aw.length() >= 2) {
                firstWord = aw;
                break;
            }
        }
        if (firstWord.isEmpty() && !alphaWords.isEmpty()) {
            firstWord = alphaWords.get(0);
        }
        if (!lastFromField.isEmpty()) {
            lastWord = lastFromField;
        } else {
            for (String aw : alphaWords) {
                if (!aw.equals(firstWord)) {
                    lastWord = aw;
                    if (alphaWords.indexOf(aw) > alphaWords.indexOf(firstWord)) break;
                }
            }
        }
        if (firstWord.isEmpty() && teacher.getEmployeeId() != null) {
            firstWord = teacher.getEmployeeId().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        }
        if (firstWord.isEmpty()) {
            firstWord = "fac";
        }

        String firstPart = firstWord.length() >= 4 ? firstWord.substring(0, 4) : firstWord;
        String lastPart = lastWord.length() >= 1 ? lastWord.substring(0, 1) : "";
        String prefix = "f" + firstPart + lastPart;
        String initialPassword = "password123";

        String chosenUsername = null;
        for (int attempt = 0; attempt < 200; attempt++) {
            String candidate = attempt == 0 ? (prefix + "012345") : (prefix + (attempt + 1) + "012345");
            if (userRepository.findByUsernameIgnoreCase(candidate).isEmpty()) {
                chosenUsername = candidate;
                break;
            }
        }
        if (chosenUsername == null) {
            chosenUsername = prefix + System.currentTimeMillis();
        }

        String userEmail = (teacher.getCollegeEmail() != null && !teacher.getCollegeEmail().isBlank())
                ? teacher.getCollegeEmail().trim()
                : (chosenUsername + "@sece.ac.in");

        User chosenUser = new User(
                chosenUsername,
                passwordEncoder.encode(initialPassword),
                initialPassword,
                Role.ROLE_FACULTY,
                userEmail,
                true
        );

        chosenUser = userRepository.save(chosenUser);
        teacher.setUser(chosenUser);
        if (teacher.getCollegeEmail() == null || teacher.getCollegeEmail().isBlank()) {
            teacher.setCollegeEmail(userEmail);
        }
        return chosenUser;
    }

    private Department resolveOrCreateDepartment(Department dept) {
        if (dept == null) return null;
        if (dept.getId() != null) return dept;
        Department existingDept = null;
        if (dept.getCode() != null && !dept.getCode().isBlank()) {
            String codeClean = dept.getCode().trim();
            existingDept = departmentRepository.findByCode(codeClean)
                    .or(() -> departmentRepository.findAll().stream()
                            .filter(d -> d.getCode() != null && d.getCode().trim().equalsIgnoreCase(codeClean))
                            .findFirst())
                    .orElse(null);
        }
        if (existingDept == null && dept.getName() != null && !dept.getName().isBlank()) {
            String nameClean = dept.getName().trim();
            existingDept = departmentRepository.findByName(nameClean)
                    .or(() -> departmentRepository.findAll().stream()
                            .filter(d -> d.getName() != null && d.getName().trim().equalsIgnoreCase(nameClean))
                            .findFirst())
                    .orElse(null);
        }
        if (existingDept != null) return existingDept;

        if ((dept.getName() == null || dept.getName().isBlank()) && dept.getCode() != null && !dept.getCode().isBlank()) {
            dept.setName(dept.getCode().trim());
        } else if ((dept.getCode() == null || dept.getCode().isBlank()) && dept.getName() != null && !dept.getName().isBlank()) {
            String n = dept.getName().trim();
            dept.setCode(n.substring(0, Math.min(4, n.length())).toUpperCase(Locale.ROOT));
        }
        return departmentRepository.save(dept);
    }

    private static String normPersonName(String first, String last) {
        return ((first != null ? first : "") + " " + (last != null ? last : ""))
                .trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static String canonicalPersonKey(Teacher t) {
        if (t == null) return "";
        String candidate = (t.getDisplayName() != null && !t.getDisplayName().isBlank())
                ? t.getDisplayName()
                : ((t.getFirstName() != null ? t.getFirstName() : "") + " " + (t.getLastName() != null ? t.getLastName() : ""));
        return canonicalPersonKeyFromText(candidate);
    }

    public static String canonicalPersonKeyFromText(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String cleaned = raw.replaceAll("(?i),?\\s*\\b(?:AP|ASP|Prof|Asst|Assoc|Assistant\\s*Professor|Associate\\s*Professor|Professor|Soft\\s*skill(?:\\s*Trainer)?)\\b.*$", "")
                .replaceAll("(?i)^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\\.?\\s*", "")
                .toLowerCase(Locale.ROOT)
                .trim();
        if (cleaned.isEmpty()) return "";
        String[] parts = cleaned.split("[^a-z0-9]+");
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) continue;
            if (p.length() >= 6) {
                p = p.replace("rn", "m").replace("iy", "i").replace("y", "i");
            }
            tokens.add(p);
        }
        Collections.sort(tokens);
        return String.join("|", tokens);
    }

    public static Set<String> canonicalPersonKeys(Teacher t) {
        Set<String> keys = new LinkedHashSet<>();
        if (t == null) return keys;
        if (t.getDisplayName() != null && !t.getDisplayName().isBlank()) {
            String k = canonicalPersonKeyFromText(t.getDisplayName());
            if (!k.isEmpty()) keys.add(k);
        }
        String fl = ((t.getFirstName() != null ? t.getFirstName() : "") + " " + (t.getLastName() != null ? t.getLastName() : "")).trim();
        if (!fl.isEmpty()) {
            String k = canonicalPersonKeyFromText(fl);
            if (!k.isEmpty()) keys.add(k);
        }
        return keys;
    }

    public Optional<Teacher> findDuplicateTeacher(Teacher candidate) {
        if (candidate == null) return Optional.empty();
        String candEmp = candidate.getEmployeeId() != null ? candidate.getEmployeeId().trim() : "";
        Set<String> candKeys = canonicalPersonKeys(candidate);
        String candName = normPersonName(candidate.getFirstName(), candidate.getLastName());
        for (Teacher existing : teacherRepository.findAll()) {
            if (candidate.getId() != null && Objects.equals(candidate.getId(), existing.getId())) continue;
            if (!candEmp.isEmpty() && existing.getEmployeeId() != null
                    && candEmp.equalsIgnoreCase(existing.getEmployeeId().trim())) {
                return Optional.of(existing);
            }
            Set<String> existingKeys = canonicalPersonKeys(existing);
            if (!candKeys.isEmpty() && existingKeys.stream().anyMatch(candKeys::contains)) {
                return Optional.of(existing);
            }
            if (!candName.isEmpty() && candName.equals(normPersonName(existing.getFirstName(), existing.getLastName()))) {
                return Optional.of(existing);
            }
        }
        return Optional.empty();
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
        try { jdbcTemplate.execute("ALTER TABLE teachers ALTER COLUMN personal_email SET NULL"); } catch (Exception ignored) { /* ignored */ }
        try { jdbcTemplate.execute("ALTER TABLE teachers ALTER COLUMN last_name SET NULL"); } catch (Exception ignored) { /* ignored */ }
    }

    @Transactional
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
        if (teacher.getId() == null) {
            Optional<Teacher> dupOpt = findDuplicateTeacher(teacher);
            if (dupOpt.isPresent()) {
                Teacher dup = dupOpt.get();
                String candName = teacher.getDisplayName() != null && !teacher.getDisplayName().isBlank()
                        ? teacher.getDisplayName() : teacher.getName();
                String dupName = dup.getDisplayName() != null && !dup.getDisplayName().isBlank()
                        ? dup.getDisplayName() : dup.getName();
                throw new IllegalArgumentException(
                        "Faculty '" + candName + "' is already stored in DB as '" + dupName + "' (duplicate entry prevented).");
            }
        }
        Department resolvedDept = resolveOrCreateDepartment(teacher.getDepartment());
        if (resolvedDept != null) {
            teacher.setDepartment(resolvedDept);
        }
        if (teacher.getUser() == null) {
            ensureFacultyUserAccount(teacher);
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

            boolean ocrOrPlaceholderJunk = emp.matches("^FAC_(?:NEE|IEEE|INN|NNN|ACTIVITYHOUR)$")
                    || full.startsWith("[")
                    || (t.getDisplayName() != null && t.getDisplayName().trim().startsWith("["))
                    || full.matches("^(?:activity\\s*hour|placement\\s*team|domain\\s*experts|class\\s*advisor|respective\\s*coe.*|tba|free|nil|none)$")
                    || (full.replaceAll("[^a-z]", "").length() < 3
                            && (t.getDisplayName() == null || t.getDisplayName().replaceAll("[^a-zA-Z]", "").length() < 3)
                            && timetableRepository.findByTeacherId(t.getId()).isEmpty());

            if (userMatch || regMatch || emailMatch || syntheticStudentImportMatch || ocrOrPlaceholderJunk) {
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
                String name = cv.getName() != null ? cv.getName().trim() : "";
                String block = cv.getBlock() != null ? cv.getBlock().trim() : "";
                String cap = cv.getCapacity() != null ? cv.getCapacity().trim() : "";
                String vType = cv.getVenueType() != null ? cv.getVenueType().trim() : "";
                boolean dashOrBlank = name.isEmpty() || name.matches("^[-—–_]+$");
                if (dashOrBlank || name.contains("@") || block.contains("@") || cap.contains("@") || vType.contains("@")) {
                    customVenueRepository.delete(cv);
                    removedInvalidVenues++;
                }
            }
        }
        if (jdbcTemplate != null) {
            try {
                int removedDashRooms = jdbcTemplate.update(
                        "DELETE FROM classrooms c WHERE (TRIM(COALESCE(c.room_number, '')) = '' OR TRIM(c.room_number) IN ('-', '--', '---', '—', '–')) "
                        + "AND NOT EXISTS (SELECT 1 FROM timetable_entries te WHERE te.classroom_id = c.id)");
                removedInvalidVenues += Math.max(0, removedDashRooms);
            } catch (Exception ignored) { /* ignored */ }
        }

        // Merge/remove any duplicate faculty records sharing any canonical person name key
        int removedDuplicateTeachers = 0;
        List<Teacher> currentTeachers = new ArrayList<>(teacherRepository.findAll());
        Set<Long> consumedDupIds = new HashSet<>();
        for (Teacher anchor : currentTeachers) {
            if (anchor.getId() == null || consumedDupIds.contains(anchor.getId())) continue;
            Set<String> anchorKeys = canonicalPersonKeys(anchor);
            if (anchorKeys.isEmpty()) continue;
            List<Teacher> group = new ArrayList<>();
            group.add(anchor);
            for (Teacher other : currentTeachers) {
                if (other.getId() == null || Objects.equals(other.getId(), anchor.getId()) || consumedDupIds.contains(other.getId())) {
                    continue;
                }
                Set<String> otherKeys = canonicalPersonKeys(other);
                if (otherKeys.stream().anyMatch(anchorKeys::contains)) {
                    group.add(other);
                }
            }
            if (group.size() <= 1) continue;
            group.sort((a, b) -> {
                int sa = scorePrimaryTeacher(a);
                int sb = scorePrimaryTeacher(b);
                if (sa != sb) return Integer.compare(sb, sa);
                return Long.compare(a.getId() != null ? a.getId() : Long.MAX_VALUE, b.getId() != null ? b.getId() : Long.MAX_VALUE);
            });
            Teacher primary = group.get(0);
            for (int gi = 1; gi < group.size(); gi++) {
                Teacher dup = group.get(gi);
                if (dup.getId() == null || Objects.equals(dup.getId(), primary.getId())) continue;
                consumedDupIds.add(dup.getId());
                mergeAndDeleteDuplicateTeacher(primary, dup);
                removedDuplicateTeachers++;
            }
            consumedDupIds.add(primary.getId());
        }

        // Provision login credentials automatically for any existing valid faculty without a User account
        int provisionedFacultyUsers = 0;
        Set<Long> linkedFacultyUserIds = new HashSet<>();
        for (Teacher t : new ArrayList<>(teacherRepository.findAll())) {
            if (t.getUser() == null) {
                try {
                    ensureFacultyUserAccount(t);
                    teacherRepository.save(t);
                    provisionedFacultyUsers++;
                } catch (Exception ignored) { /* ignored */ }
            }
            if (t.getUser() != null && t.getUser().getId() != null) {
                linkedFacultyUserIds.add(t.getUser().getId());
            }
        }

        // Remove orphaned ROLE_FACULTY users (e.g. from prior deleted teachers) so User Credentials stays 1:1 with Faculty Details
        int removedOrphanFacultyUsers = 0;
        for (User u : new ArrayList<>(userRepository.findAll())) {
            if (u.getRole() == Role.ROLE_FACULTY && u.getId() != null && !linkedFacultyUserIds.contains(u.getId())) {
                Long uid = u.getId();
                if (emailNotificationLogRepository != null) {
                    var logs = emailNotificationLogRepository.findByUserId(uid);
                    if (logs != null && !logs.isEmpty()) emailNotificationLogRepository.deleteAll(logs);
                }
                if (emailSubscriptionRepository != null) {
                    emailSubscriptionRepository.findByUserId(uid).ifPresent(emailSubscriptionRepository::delete);
                }
                userRepository.deleteById(uid);
                removedOrphanFacultyUsers++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("removedTeachers", removedTeachers);
        summary.put("removedDuplicateTeachers", removedDuplicateTeachers);
        summary.put("removedFacultyTimetables", removedFacultyTimetables);
        summary.put("removedInvalidVenues", removedInvalidVenues);
        summary.put("provisionedFacultyUsers", provisionedFacultyUsers);
        summary.put("removedOrphanFacultyUsers", removedOrphanFacultyUsers);
        return summary;
    }

    private int scorePrimaryTeacher(Teacher t) {
        int score = 0;
        String emp = t.getEmployeeId() != null ? t.getEmployeeId().trim() : "";
        if (emp.startsWith("EMP_")) score += 100;
        else if (emp.matches("^[a-z]+\\d+$")) score += 40;
        if (t.getClassAdvisorFor() != null && !t.getClassAdvisorFor().isBlank()) score += 25;
        if (t.getTutorFor() != null && !t.getTutorFor().isBlank()) score += 20;
        if (t.getId() != null && !timetableRepository.findByTeacherId(t.getId()).isEmpty()) score += 15;
        if (t.getCollegeEmail() != null && !t.getCollegeEmail().isBlank()) score += 5;
        return score;
    }

    private void mergeAndDeleteDuplicateTeacher(Teacher primary, Teacher dup) {
        boolean primaryDirty = false;
        if ((primary.getClassAdvisorFor() == null || primary.getClassAdvisorFor().isBlank())
                && dup.getClassAdvisorFor() != null && !dup.getClassAdvisorFor().isBlank()) {
            primary.setClassAdvisorFor(dup.getClassAdvisorFor());
            primaryDirty = true;
        }
        if ((primary.getTutorFor() == null || primary.getTutorFor().isBlank())
                && dup.getTutorFor() != null && !dup.getTutorFor().isBlank()) {
            primary.setTutorFor(dup.getTutorFor());
            primaryDirty = true;
        }
        if ((primary.getDesignation() == null || primary.getDesignation().isBlank())
                && dup.getDesignation() != null && !dup.getDesignation().isBlank()) {
            primary.setDesignation(dup.getDesignation());
            primaryDirty = true;
        }
        if (dup.getSubjectHandling() != null && !dup.getSubjectHandling().isBlank()) {
            String cur = primary.getSubjectHandling() != null ? primary.getSubjectHandling().trim() : "";
            Set<String> merged = new LinkedHashSet<>();
            for (String s : (cur + "," + dup.getSubjectHandling()).split("[,/|]+")) {
                String clean = s.trim();
                if (!clean.isEmpty()) merged.add(clean);
            }
            String mergedStr = String.join(", ", merged);
            if (!mergedStr.equals(cur)) {
                primary.setSubjectHandling(mergedStr);
                primaryDirty = true;
            }
        }
        if (primaryDirty) {
            teacherRepository.save(primary);
        }
        for (var te : timetableRepository.findByTeacherId(dup.getId())) {
            te.setTeacher(primary);
            timetableRepository.save(te);
        }
        if (subjectRepository != null) {
            for (Subject s : subjectRepository.findAll()) {
                if (s.getAssignedTeacher() != null && Objects.equals(s.getAssignedTeacher().getId(), dup.getId())) {
                    s.setAssignedTeacher(primary);
                    subjectRepository.save(s);
                }
            }
        }
        if (facultyLeaveRepository != null) {
            var existingPrimaryDates = facultyLeaveRepository.findByTeacherIdOrderByDateAsc(primary.getId()).stream()
                    .map(com.smarttimetable.faculty.entity.FacultyLeave::getDate)
                    .filter(Objects::nonNull)
                    .collect(java.util.stream.Collectors.toSet());
            for (var lv : facultyLeaveRepository.findByTeacherIdOrderByDateAsc(dup.getId())) {
                if (lv.getDate() != null && existingPrimaryDates.add(lv.getDate())) {
                    lv.setTeacher(primary);
                    facultyLeaveRepository.save(lv);
                }
            }
        }
        if (temporaryTimetableChangeRepository != null) {
            for (var ch : temporaryTimetableChangeRepository.findAll()) {
                boolean dirty = false;
                if (ch.getOriginalFaculty() != null && Objects.equals(ch.getOriginalFaculty().getId(), dup.getId())) {
                    ch.setOriginalFaculty(primary);
                    dirty = true;
                }
                if (ch.getReplacementFaculty() != null && Objects.equals(ch.getReplacementFaculty().getId(), dup.getId())) {
                    ch.setReplacementFaculty(primary);
                    dirty = true;
                }
                if (dirty) temporaryTimetableChangeRepository.save(ch);
            }
        }
        if (quizRepository != null) {
            for (var q : quizRepository.findByTeacherId(dup.getId())) {
                q.setTeacher(primary);
                quizRepository.save(q);
            }
        }
        deleteTeacher(dup.getId());
    }

    @Transactional
    public void deleteTeacher(Long id) {
        Teacher teacher = teacherRepository.findById(id).orElse(null);
        if (teacher == null) {
            return;
        }

        // Clear Subject.assignedTeacher FK references
        if (subjectRepository != null) {
            for (Subject s : subjectRepository.findAll()) {
                if (s.getAssignedTeacher() != null && Objects.equals(s.getAssignedTeacher().getId(), id)) {
                    s.setAssignedTeacher(null);
                    subjectRepository.save(s);
                }
            }
        }

        // Delete leave records linked to this teacher
        if (facultyLeaveRepository != null) {
            var leaves = facultyLeaveRepository.findByTeacherIdOrderByDateAsc(id);
            if (leaves != null && !leaves.isEmpty()) {
                facultyLeaveRepository.deleteAll(leaves);
            }
        }

        // Unlink temporary timetable substitution FK references while preserving snapshot names
        if (temporaryTimetableChangeRepository != null) {
            for (var ch : temporaryTimetableChangeRepository.findAll()) {
                boolean dirty = false;
                if (ch.getOriginalFaculty() != null && Objects.equals(ch.getOriginalFaculty().getId(), id)) {
                    ch.setOriginalFaculty(null);
                    dirty = true;
                }
                if (ch.getReplacementFaculty() != null && Objects.equals(ch.getReplacementFaculty().getId(), id)) {
                    ch.setReplacementFaculty(null);
                    dirty = true;
                }
                if (dirty) {
                    temporaryTimetableChangeRepository.save(ch);
                }
            }
        }

        // Cascade delete quizzes
        quizRepository.findByTeacherId(id).forEach(q -> {
            quizService.deleteQuiz(q.getId());
        });

        // Cascade delete timetables & availability
        timetableRepository.deleteAll(timetableRepository.findByTeacherId(id));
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

        User linkedUser = teacher.getUser();
        teacher.setUser(null);
        teacherRepository.save(teacher);
        teacherRepository.deleteById(id);
        teacherRepository.flush();

        // Remove faculty login credentials & notification subscriptions when deleted
        if (linkedUser != null && linkedUser.getRole() == Role.ROLE_FACULTY && linkedUser.getId() != null) {
            Long uid = linkedUser.getId();
            if (emailNotificationLogRepository != null) {
                var logs = emailNotificationLogRepository.findByUserId(uid);
                if (logs != null && !logs.isEmpty()) {
                    emailNotificationLogRepository.deleteAll(logs);
                }
            }
            if (emailSubscriptionRepository != null) {
                emailSubscriptionRepository.findByUserId(uid).ifPresent(emailSubscriptionRepository::delete);
            }
            userRepository.deleteById(uid);
        }
    }
}
