package com.smarttimetable;

import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.admin.entity.Course;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.student.entity.EmailNotificationLog;
import com.smarttimetable.student.entity.EmailSubscription;
import com.smarttimetable.faculty.entity.FacultyTimetable;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.entity.SubjectType;
import com.smarttimetable.faculty.entity.Substitution;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.entity.TemporaryChangeAuditLog;
import com.smarttimetable.faculty.entity.TemporaryChangeStatus;
import com.smarttimetable.faculty.entity.TemporaryChangeType;
import com.smarttimetable.faculty.entity.TemporaryTimetableChange;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.admin.repository.CustomSubjectRepository;
import com.smarttimetable.admin.repository.CustomVenueRepository;
import com.smarttimetable.faculty.repository.CoverageRequestRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.student.repository.EmailNotificationLogRepository;
import com.smarttimetable.student.repository.EmailSubscriptionRepository;
import com.smarttimetable.faculty.repository.FacultyLeaveRepository;
import com.smarttimetable.faculty.repository.FacultyTimetableRepository;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.faculty.repository.SubstitutionRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.faculty.repository.TemporaryChangeAuditLogRepository;
import com.smarttimetable.faculty.repository.TemporaryTimetableChangeRepository;
import com.smarttimetable.admin.repository.TimeSlotRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.common.security.CustomUserDetailsService;
import com.smarttimetable.common.security.JwtUtil;
import com.smarttimetable.student.service.EmailNotificationService;
import com.smarttimetable.student.service.EmailSubscriptionService;
import com.smarttimetable.faculty.service.TemporaryTimetableService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:temp_tt_suite;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1",
        "app.timezone=Asia/Kolkata",
        "app.email.provider=AUTO",
        "app.email.brevo.api-key=",
        "spring.mail.host="
})
@Transactional
class TemporaryTimetableAndEmailTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TemporaryTimetableService tempService;
    @Autowired private EmailSubscriptionService subscriptionService;
    @Autowired private EmailNotificationService emailService;
    @Autowired private TemporaryTimetableChangeRepository changeRepo;
    @Autowired private TemporaryChangeAuditLogRepository auditRepo;
    @Autowired private EmailSubscriptionRepository subscriptionRepo;
    @Autowired private EmailNotificationLogRepository emailLogRepo;
    @Autowired private DepartmentRepository deptRepo;
    @Autowired private CourseRepository courseRepo;
    @Autowired private SectionRepository sectionRepo;
    @Autowired private SubjectRepository subjectRepo;
    @Autowired private TeacherRepository teacherRepo;
    @Autowired private FacultyLeaveRepository facultyLeaveRepo;
    @Autowired private CoverageRequestRepository coverageRequestRepo;
    @Autowired private SubstitutionRepository substitutionRepo;
    @Autowired private PeriodNotificationRepository periodNotificationRepo;
    @Autowired private ClassroomRepository classroomRepo;
    @Autowired private CustomSubjectRepository customSubjectRepo;
    @Autowired private CustomVenueRepository customVenueRepo;
    @Autowired private TimeSlotRepository slotRepo;
    @Autowired private TimetableRepository timetableRepo;
    @Autowired private UserRepository userRepo;
    @Autowired private StudentRepository studentRepo;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private CustomUserDetailsService userDetailsService;
    @Autowired private FacultyTimetableRepository facultyTimetableRepo;
    @Autowired private com.smarttimetable.faculty.service.TeacherService teacherService;
    @Autowired private com.smarttimetable.admin.service.AcademicCalendarService academicCalendarService;
    @Autowired private com.smarttimetable.advisor.service.TimetableOperationsService timetableOperationsService;

    private User adminUser, fac1User, fac2User, stu1User, stu2User;
    private Section secA, secB;
    private Teacher fac1, fac2;
    private Subject subjJava, subjDbms;
    private LocalDate nextMonday, followingMonday;

    @BeforeEach
    void setupFixtures() {
        Department dept = deptRepo.save(new Department("ZZC", "Test Computer Dept"));
        Course course = courseRepo.save(new Course("BTECH-ZZC", "B.Tech Test CSE", dept));
        secA = sectionRepo.save(new Section("II ZZC A", course, 3, 60, 2024, 2028, 2, "A"));
        secB = sectionRepo.save(new Section("II ZZC B", course, 3, 60, 2024, 2028, 2, "B"));

        adminUser = userRepo.save(new User("test_admin_zz", passwordEncoder.encode("pass123"), Role.ROLE_ADMIN, "admin_zz@test.edu", true));
        fac1User = userRepo.save(new User("test_fac1_zz", passwordEncoder.encode("pass123"), Role.ROLE_FACULTY, "fac1_zz@test.edu", true));
        fac2User = userRepo.save(new User("test_fac2_zz", passwordEncoder.encode("pass123"), Role.ROLE_FACULTY, "fac2_zz@test.edu", true));
        stu1User = userRepo.save(new User("test_stu1_zz", passwordEncoder.encode("pass123"), Role.ROLE_STUDENT, "stu1_zz@test.edu", true));
        stu2User = userRepo.save(new User("test_stu2_zz", passwordEncoder.encode("pass123"), Role.ROLE_STUDENT, "stu2_zz@test.edu", true));

        fac1 = new Teacher();
        fac1.setEmployeeId("EMPZZ1");
        fac1.setFirstName("Kumar");
        fac1.setLastName("R");
        fac1.setDisplayName("Mr. Kumar");
        fac1.setPersonalEmail("fac1_zz@personal.test");
        fac1.setCollegeEmail("fac1_zz@college.test");
        fac1.setPhone1("+91 98765 43210");
        fac1.setDepartment(dept);
        fac1.setUser(fac1User);
        fac1 = teacherRepo.save(fac1);

        fac2 = new Teacher();
        fac2.setEmployeeId("EMPZZ2");
        fac2.setFirstName("Priya");
        fac2.setLastName("S");
        fac2.setDisplayName("Ms. Priya");
        fac2.setPersonalEmail("fac2_zz@personal.test");
        fac2.setCollegeEmail("fac2_zz@college.test");
        fac2.setDepartment(dept);
        fac2.setUser(fac2User);
        fac2 = teacherRepo.save(fac2);

        Student st1 = new Student("ZZ001", "Arun", "K", "stu1_zz@test.edu", "stu1_zz@college.edu", dept, course, secA, 3, stu1User);
        st1.setPhone("9876543210");
        studentRepo.save(st1);
        Student st2 = new Student("ZZ002", "Bala", "M", "stu2_zz@test.edu", "stu2_zz@college.edu", dept, course, secB, 3, stu2User);
        studentRepo.save(st2);

        subjJava = new Subject();
        subjJava.setSubjectCode("ZZJAVA");
        subjJava.setSubjectName("Java Programming");
        subjJava.setDepartment(dept);
        subjJava.setSemester(3);
        subjJava.setType(SubjectType.THEORY);
        subjJava = subjectRepo.save(subjJava);

        subjDbms = new Subject();
        subjDbms.setSubjectCode("ZZDBMS");
        subjDbms.setSubjectName("Database Management Systems");
        subjDbms.setDepartment(dept);
        subjDbms.setSemester(3);
        subjDbms.setType(SubjectType.THEORY);
        subjDbms = subjectRepo.save(subjDbms);

        Classroom room101 = new Classroom();
        room101.setRoomNumber("ZZ-101");
        room101.setBuilding("Main");
        room101.setCapacity(60);
        room101 = classroomRepo.save(room101);

        Classroom room204 = new Classroom();
        room204.setRoomNumber("ZZ-204");
        room204.setBuilding("Block B");
        room204.setCapacity(60);
        room204 = classroomRepo.save(room204);

        TimeSlot p3 = slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 3)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(3, "11:00", "12:00")));

        TimetableEntry entryA = new TimetableEntry();
        entryA.setSection(secA);
        entryA.setDay("Monday");
        entryA.setTimeSlot(p3);
        entryA.setSubject(subjJava);
        entryA.setTeacher(fac1);
        entryA.setAssignedFaculty("Mr. Kumar");
        entryA.setClassroom(room101);
        entryA.setAssignedVenue("ZZ-101");
        entryA.setSemester(3);
        timetableRepo.save(entryA);

        TimetableEntry entryB = new TimetableEntry();
        entryB.setSection(secB);
        entryB.setDay("Monday");
        entryB.setTimeSlot(p3);
        entryB.setSubject(subjDbms);
        entryB.setTeacher(fac2);
        entryB.setAssignedFaculty("Ms. Priya");
        entryB.setClassroom(room204);
        entryB.setAssignedVenue("ZZ-204");
        entryB.setSemester(3);
        timetableRepo.save(entryB);

        LocalDate candMon = LocalDate.now(tempService.getCollegeZone()).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        while (academicCalendarService.isHolidayDate(candMon) || academicCalendarService.isHolidayDate(candMon.plusDays(1))) {
            candMon = candMon.plusWeeks(1);
        }
        nextMonday = candMon;
        LocalDate folMon = nextMonday.plusWeeks(1);
        while (academicCalendarService.isHolidayDate(folMon)) {
            folMon = folMon.plusWeeks(1);
        }
        followingMonday = folMon;
    }

    @Test
    void testDateSpecificOverridesPreservePermanentAndApplyToAllChangeTypes() {
        // 1. Subject Change on nextMonday P3 -> DBMS (only on nextMonday, followingMonday shows Java)
        Map<String, Object> req1 = Map.of(
                "changeType", "SUBJECT_CHANGE",
                "sectionId", secA.getId(),
                "startDate", nextMonday.toString(),
                "endDate", nextMonday.toString(),
                "periodNumber", 3,
                "updatedSubjectName", "Database Management Systems",
                "reason", "Guest lecture module",
                "publishNow", true
        );
        List<Map<String, Object>> created = tempService.createChanges(req1, adminUser, false);
        assertThat(created).hasSize(1);
        Long changeId = Long.valueOf(created.get(0).get("id").toString());

        // Verify permanent timetable DB row stays Java Programming
        List<TimetableEntry> permEntries = timetableRepo.findBySectionId(secA.getId());
        assertThat(permEntries).hasSize(1);
        assertThat(permEntries.get(0).getSubject().getSubjectName()).isEqualTo("Java Programming");

        // On nextMonday, P3 shows Database Management Systems with TEMPORARY CHANGE badge
        Map<String, Object> effTarget = tempService.getEffectiveSectionTimetable(secA.getId(), nextMonday, 3);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> targetSlots = (List<Map<String, Object>>) effTarget.get("slots");
        Map<String, Object> p3Target = targetSlots.stream().filter(s -> Objects.equals(s.get("periodNumber"), 3)).findFirst().orElseThrow();
        assertThat(p3Target.get("effectiveSubject")).isEqualTo("Database Management Systems");
        assertThat(p3Target.get("badgeType")).isEqualTo("TEMPORARY CHANGE");
        assertThat(p3Target.get("isTemporaryOverride")).isEqualTo(true);

        // On followingMonday, P3 shows original Java Programming (PERMANENT)
        Map<String, Object> effOther = tempService.getEffectiveSectionTimetable(secA.getId(), followingMonday, 3);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> otherSlots = (List<Map<String, Object>>) effOther.get("slots");
        Map<String, Object> p3Other = otherSlots.stream().filter(s -> Objects.equals(s.get("periodNumber"), 3)).findFirst().orElseThrow();
        assertThat(p3Other.get("effectiveSubject")).isEqualTo("Java Programming");
        assertThat(p3Other.get("badgeType")).isEqualTo("PERMANENT");
        assertThat(p3Other.get("isTemporaryOverride")).isEqualTo(false);

        // 2. Cancel that change and verify permanent slot immediately restored
        tempService.cancelChange(changeId, adminUser, "Reverted");
        Map<String, Object> effAfterCancel = tempService.getEffectiveSectionTimetable(secA.getId(), nextMonday, 3);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cancelSlots = (List<Map<String, Object>>) effAfterCancel.get("slots");
        Map<String, Object> p3AfterCancel = cancelSlots.stream().filter(s -> Objects.equals(s.get("periodNumber"), 3)).findFirst().orElseThrow();
        assertThat(p3AfterCancel.get("effectiveSubject")).isEqualTo("Java Programming");
        assertThat(p3AfterCancel.get("badgeType")).isEqualTo("PERMANENT");

        // 3. Period cancellation, Room change, Extra class & Multi-date creation
        LocalDate tuesday = nextMonday.plusDays(1);
        tempService.createChanges(Map.of(
                "changeType", "PERIOD_CANCELLATION",
                "sectionId", secA.getId(),
                "startDate", tuesday.toString(),
                "endDate", tuesday.toString(),
                "periodNumber", 3,
                "reason", "Holiday event",
                "publishNow", true
        ), adminUser, false);

        tempService.createChanges(Map.of(
                "changeType", "EXTRA_CLASS",
                "sectionId", secA.getId(),
                "dates", List.of(tuesday.toString(), tuesday.plusDays(1).toString()),
                "periodNumber", 8,
                "updatedSubjectName", "Extra Placement Coding",
                "updatedVenueName", "LH-EXTRA",
                "reason", "Extra placement prep",
                "publishNow", true
        ), adminUser, false);

        Map<String, Object> effTue = tempService.getEffectiveSectionTimetable(secA.getId(), tuesday, 3);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tueSlots = (List<Map<String, Object>>) effTue.get("slots");
        assertThat(tueSlots.stream().filter(s -> Objects.equals(s.get("periodNumber"), 3)).findFirst().orElseThrow().get("badgeType")).isEqualTo("CANCELLED");
        assertThat(tueSlots.stream().filter(s -> Objects.equals(s.get("periodNumber"), 8)).findFirst().orElseThrow().get("badgeType")).isEqualTo("EXTRA CLASS");
    }

    @Test
    void testConflictPreventionForSectionFacultyAndClassroom() {
        // Publish a room change on secA P4
        LocalDate thu = nextMonday.plusDays(3);
        tempService.createChanges(Map.of(
                "changeType", "CLASSROOM_CHANGE",
                "sectionId", secA.getId(),
                "startDate", thu.toString(),
                "endDate", thu.toString(),
                "periodNumber", 4,
                "updatedVenueName", "SEMINAR-99",
                "reason", "Project demo",
                "publishNow", true
        ), adminUser, false);

        // 1. Overlapping temporary change on same section/date/period must fail with ConflictException
        assertThatThrownBy(() -> tempService.createChanges(Map.of(
                "changeType", "FREE_PERIOD",
                "sectionId", secA.getId(),
                "startDate", thu.toString(),
                "endDate", thu.toString(),
                "periodNumber", 4,
                "reason", "Duplicate",
                "publishNow", true
        ), adminUser, false)).isInstanceOf(TemporaryTimetableService.ConflictException.class);

        // 2. Room double-booking on different section same date & period must fail
        assertThatThrownBy(() -> tempService.createChanges(Map.of(
                "changeType", "CLASSROOM_CHANGE",
                "sectionId", secB.getId(),
                "startDate", thu.toString(),
                "endDate", thu.toString(),
                "periodNumber", 4,
                "updatedVenueName", "SEMINAR-99",
                "reason", "Clash room",
                "publishNow", true
        ), adminUser, false)).isInstanceOf(TemporaryTimetableService.ConflictException.class);

        // 3. Faculty double-booking against Ms. Priya's permanent Monday P3 class in secB must fail when assigning her to secA Monday P3
        assertThatThrownBy(() -> tempService.createChanges(Map.of(
                "changeType", "FACULTY_SUBSTITUTION",
                "sectionId", secA.getId(),
                "startDate", nextMonday.toString(),
                "endDate", nextMonday.toString(),
                "periodNumber", 3,
                "replacementFacultyName", "Ms. Priya",
                "reason", "Substitution clash",
                "publishNow", true
        ), adminUser, false)).isInstanceOf(TemporaryTimetableService.ConflictException.class);
    }

    @Test
    void testOtpVerificationAndDuplicateNotificationPrevention() {
        // 1. Invalid email rejected
        assertThatThrownBy(() -> subscriptionService.registerOrSendOtp(stu1User, "not-an-email"))
                .isInstanceOf(IllegalArgumentException.class);

        // 2. Register email & verify OTP guards (wrong OTP, resend cooldown, expiration, valid OTP)
        subscriptionService.registerOrSendOtp(stu1User, "stu1_verified@test.edu");
        // Cooldown immediately active
        assertThatThrownBy(() -> subscriptionService.registerOrSendOtp(stu1User, "stu1_verified@test.edu"))
                .isInstanceOf(IllegalStateException.class);

        // Force known OTP directly on subscription for deterministic attempt & expiry verification
        EmailSubscription sub1 = subscriptionRepo.findByUserId(stu1User.getId()).orElseThrow();
        sub1.setOtpCodeHash(EmailSubscriptionService.hashOtp("stu1_verified@test.edu", "123456"));
        sub1.setOtpExpiresAt(LocalDateTime.now().plusMinutes(5));
        subscriptionRepo.save(sub1);

        // Wrong OTP decrements remaining attempts
        assertThatThrownBy(() -> subscriptionService.verifyOtp(stu1User, "000000"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("4 attempt(s) remaining");

        // Expired OTP fails cleanly
        sub1.setOtpExpiresAt(LocalDateTime.now().minusMinutes(1));
        subscriptionRepo.save(sub1);
        assertThatThrownBy(() -> subscriptionService.verifyOtp(stu1User, "123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expired");

        // Restore valid expiry & verify
        sub1.setOtpExpiresAt(LocalDateTime.now().plusMinutes(5));
        subscriptionRepo.save(sub1);
        Map<String, Object> verifiedRes = subscriptionService.verifyOtp(stu1User, "123456");
        assertThat(verifiedRes.get("verified")).isEqualTo(true);

        // Also mark fac1 & fac2 verified so we confirm both faculty + section student receive notifications (stu2 is in secB -> excluded!)
        for (Map.Entry<User, String> entry : List.of(
                Map.entry(fac1User, "kumar_fac1@test.edu"),
                Map.entry(fac2User, "priya_fac2@test.edu"),
                Map.entry(stu2User, "stu2_othersec@test.edu"))) {
            EmailSubscription s = new EmailSubscription();
            s.setUser(entry.getKey());
            s.setEmail(entry.getValue());
            s.setVerified(true);
            s.setNotificationsEnabled(true);
            subscriptionRepo.save(s);
        }

        // Create draft (no emails logged!)
        List<Map<String, Object>> draft = tempService.createChanges(Map.of(
                "changeType", "FACULTY_SUBSTITUTION",
                "sectionId", secA.getId(),
                "startDate", nextMonday.plusDays(4).toString(),
                "endDate", nextMonday.plusDays(4).toString(),
                "periodNumber", 5,
                "originalFacultyName", "Mr. Kumar",
                "replacementFacultyName", "Ms. Priya",
                "reason", "Faculty Substitution Test",
                "publishNow", false
        ), adminUser, false);
        Long subChangeId = Long.valueOf(draft.get(0).get("id").toString());
        assertThat(emailLogRepo.findByTemporaryChangeIdOrderBySentAtDesc(subChangeId)).isEmpty();

        // Dispatch sync for PUBLISHED event -> stu1 + fac1 + fac2 notified (3 emails, stu2 excluded!)
        TemporaryTimetableChange entity = changeRepo.findById(subChangeId).orElseThrow();
        entity.setStatus(TemporaryChangeStatus.PUBLISHED);
        entity = changeRepo.save(entity);
        int sentFirst = emailService.dispatchTemporaryChangeEmailsSync(entity, "TEMP_CHANGE_PUBLISHED", entity.getRevision());
        assertThat(sentFirst).isEqualTo(3);

        List<EmailNotificationLog> logs = emailLogRepo.findByTemporaryChangeIdOrderBySentAtDesc(subChangeId);
        assertThat(logs).extracting(EmailNotificationLog::getEmail)
                .containsExactlyInAnyOrder("stu1_verified@test.edu", "kumar_fac1@test.edu", "priya_fac2@test.edu")
                .doesNotContain("stu2_othersec@test.edu");

        // Calling dispatch again with SAME event & revision sends 0 duplicates!
        int sentDuplicate = emailService.dispatchTemporaryChangeEmailsSync(entity, "TEMP_CHANGE_PUBLISHED", entity.getRevision());
        assertThat(sentDuplicate).isEqualTo(0);
    }

    @Test
    void testAutomaticExpirationPreservesHistoricalRecord() {
        LocalDate pastDate = tempService.collegeToday().minusDays(2);
        TemporaryTimetableChange past = new TemporaryTimetableChange();
        past.setSection(secA);
        past.setSectionName(secA.getSectionName());
        past.setChangeType(TemporaryChangeType.SUBJECT_CHANGE);
        past.setChangeDate(pastDate);
        past.setStartDate(pastDate);
        past.setEndDate(pastDate);
        past.setDayOfWeek(pastDate.getDayOfWeek().name());
        past.setPeriodNumber(3);
        past.setOriginalSubjectName("Java Programming");
        past.setUpdatedSubjectName("Old Expired Subject");
        past.setReason("Expired change");
        past.setStatus(TemporaryChangeStatus.PUBLISHED);
        past.setRevision(1);
        past = changeRepo.save(past);

        int swept = tempService.expirePastPublishedChanges(tempService.collegeToday());
        assertThat(swept).isGreaterThanOrEqualTo(1);

        TemporaryTimetableChange reloaded = changeRepo.findById(past.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(TemporaryChangeStatus.EXPIRED);
        assertThat(reloaded.getExpiredAt()).isNotNull();
        assertThat(auditRepo.findByTemporaryChangeIdOrderByCreatedAtDesc(past.getId()))
                .extracting(TemporaryChangeAuditLog::getActionType)
                .contains("EXPIRED");
    }

    @Test
    void testRbacBlocksUnauthorizedAdminPublishAndIsolatesStudentView() throws Exception {
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_stu1_zz"), "ROLE_STUDENT");
        String body = String.format("{\"changeType\":\"FREE_PERIOD\",\"sectionId\":%d,\"startDate\":\"%s\",\"periodNumber\":3,\"reason\":\"Hack\"}",
                secA.getId(), nextMonday.toString());

        // Student cannot create/publish temp changes
        mockMvc.perform(post("/api/temp-timetable")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        // Student effective view ignores foreign sectionId=secB and returns strictly stu1's secA
        mockMvc.perform(get("/api/temp-timetable/effective")
                        .header("Authorization", "Bearer " + stuJwt)
                        .param("sectionId", String.valueOf(secB.getId()))
                        .param("date", nextMonday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sectionName").value("II ZZC A"));
    }

    @Test
    void testFacultyRequestCreatesPendingApprovalNotDirectPublish() throws Exception {
        String facJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");
        String body = String.format("{\"changeType\":\"FACULTY_SUBSTITUTION\",\"sectionId\":%d,\"startDate\":\"%s\",\"periodNumber\":2,\"replacementFacultyName\":\"Ms. Priya\",\"reason\":\"Workshop\"}",
                secA.getId(), nextMonday.toString());

        // Direct publish endpoint rejected for faculty
        mockMvc.perform(post("/api/temp-timetable")
                        .header("Authorization", "Bearer " + facJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        // Faculty request endpoint creates PENDING_APPROVAL record awaiting admin
        mockMvc.perform(post("/api/temp-timetable/faculty-request")
                        .header("Authorization", "Bearer " + facJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.changes[0].status").value("PENDING_APPROVAL"));
    }

    @Test
    void testAdminApiLifecycleAndEmailSubscriptionEndpoints() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_stu1_zz"), "ROLE_STUDENT");

        // Admin creates draft, then publishes, then receives 409 conflict on overlap, then cancels cleanly
        String createBody = String.format(
                "{\"changeType\":\"PERIOD_TIME_CHANGE\",\"sectionId\":%d,\"startDate\":\"%s\",\"periodNumber\":6,\"updatedStartTime\":\"14:35\",\"updatedEndTime\":\"15:25\",\"reason\":\"Exam briefing\",\"publishNow\":true}",
                secA.getId(), nextMonday.plusDays(2).toString());

        mockMvc.perform(post("/api/temp-timetable")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.changes[0].status").value("PUBLISHED"));

        // Duplicate same slot returns HTTP 409 Conflict
        mockMvc.perform(post("/api/temp-timetable")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isConflict());

        // Admin overview returns stats & changes
        mockMvc.perform(get("/api/temp-timetable/admin/overview")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.published").isNumber());

        // Email subscription endpoints for student
        mockMvc.perform(post("/api/email-subscriptions/send-otp")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student_mvc_zz@test.edu\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(false));

        mockMvc.perform(get("/api/email-subscriptions/me")
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("student_mvc_zz@test.edu"));
    }

    @Test
    void testFacultySelfOnlyLeaveSubstitutionAndClassStudentOnlyEmails() throws Exception {
        // Verify student in secA and student in secB + fac1 & fac2
        for (Map.Entry<User, String> entry : List.of(
                Map.entry(stu1User, "stu1_secA_zz@test.edu"),
                Map.entry(stu2User, "stu2_secB_zz@test.edu"),
                Map.entry(fac1User, "fac1_zz_email@test.edu"),
                Map.entry(fac2User, "fac2_zz_email@test.edu"))) {
            EmailSubscription s = new EmailSubscription();
            s.setUser(entry.getKey());
            s.setEmail(entry.getValue());
            s.setVerified(true);
            s.setNotificationsEnabled(true);
            subscriptionRepo.save(s);
        }

        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");

        // 1. Faculty 1 CANNOT submit leave/substitution for Faculty 2 ("Ms. Priya")
        String spoofSubPayload = String.format(
                "{\"eventType\":\"SUBSTITUTION\",\"sectionName\":\"%s\",\"date\":\"2026-11-30\",\"day\":\"Monday\",\"periodNumber\":1,\"subject\":\"DBMS\",\"venue\":\"FF 04\",\"originalFaculty\":\"Ms. Priya\",\"substituteFaculty\":\"Mr. Kumar\",\"reason\":\"Spoof\"}",
                secA.getSectionName());
        mockMvc.perform(post("/api/operations/notify-class-leave-or-sub")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spoofSubPayload))
                .andExpect(status().isForbidden());

        // 2. Faculty 1 CANNOT toggle Faculty 2's availability
        mockMvc.perform(post("/api/faculty-availability")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .param("teacherId", String.valueOf(fac2.getId()))
                        .param("day", "Monday")
                        .param("timeSlotId", "1")
                        .param("available", "false"))
                .andExpect(status().isForbidden());

        // 3. Faculty 1 CAN notify absence/substitution for their OWN period in secA,
        //    and ONLY secA verified students receive email (NOT secB students, NOT other faculty)
        String ownSubPayload = String.format(
                "{\"eventType\":\"SUBSTITUTION\",\"sectionName\":\"%s\",\"date\":\"2026-11-30\",\"day\":\"Monday\",\"periodNumber\":1,\"subject\":\"Java Programming\",\"venue\":\"Room 101\",\"originalFaculty\":\"Mr. Kumar\",\"substituteFaculty\":\"Ms. Priya\",\"reason\":\"Personal leave\"}",
                secA.getSectionName());
        mockMvc.perform(post("/api/operations/notify-class-leave-or-sub")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ownSubPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sectionName").value("II ZZC A"))
                .andExpect(jsonPath("$.totalRecipients").value(1));

        List<EmailNotificationLog> classLogs = emailLogRepo.findAll().stream()
                .filter(l -> "CLASS_FACULTY_SUBSTITUTION".equals(l.getEventType()))
                .toList();
        assertThat(classLogs).hasSize(1);
        assertThat(classLogs.get(0).getEmail()).isEqualTo("stu1_seca_zz@test.edu");
    }

    @Test
    void testFacultyLeaveCoverageAndSubstitutionAreSharedWithStudentsAndOwnerProtected() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");
        String fac2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac2_zz"), "ROLE_FACULTY");
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");
        String studentJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_stu1_zz"), "ROLE_STUDENT");

        String leavePayload = String.format(
                "{\"teacherId\":%d,\"date\":\"%s\",\"reason\":\"Medical leave\"}",
                fac1.getId(), nextMonday);
        mockMvc.perform(post("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(leavePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffName").value("Mr. Kumar"))
                .andExpect(jsonPath("$.date").value(nextMonday.toString()));

        mockMvc.perform(post("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"teacherId\":%d,\"date\":\"%s\",\"reason\":\"Spoof\"}",
                                fac2.getId(), nextMonday)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + studentJwt)
                        .param("date", nextMonday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].staffName").value("Mr. Kumar"));

        mockMvc.perform(get("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("date", nextMonday.toString()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/timetable/teacher/" + fac1.getId())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sectionName").value(secA.getSectionName()))
                .andExpect(jsonPath("$[0].slotNumber").value(3));

        mockMvc.perform(get("/api/teachers/me")
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(fac1.getId()))
                .andExpect(jsonPath("$.firstName").value("Kumar"))
                .andExpect(jsonPath("$.user").doesNotExist());
        mockMvc.perform(get("/api/teachers/me")
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isForbidden());

        String coveragePayload = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"%s\",\"day\":\"Monday\",\"periodIndex\":2,\"subjectName\":\"Java Programming\",\"absentStaff\":\"Mr. Kumar\",\"status\":\"OPEN\"}",
                nextMonday, secA.getSectionName());
        mockMvc.perform(post("/api/operations/coverage")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(coveragePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        mockMvc.perform(get("/api/operations/coverage")
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isForbidden());

        String substitutionPayload = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"%s\",\"day\":\"Monday\",\"periodIndex\":2,\"subjectName\":\"Java Programming\",\"venueName\":\"Lab 1\",\"originalFaculty\":\"Mr. Kumar\",\"substituteFaculty\":\"Ms. Priya\",\"reason\":\"Medical leave\"}",
                nextMonday, secA.getSectionName());
        mockMvc.perform(post("/api/operations/substitutions")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(substitutionPayload))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/operations/substitutions")
                        .header("Authorization", "Bearer " + fac2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(substitutionPayload))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/operations/substitutions")
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sectionName").value(secA.getSectionName()))
                .andExpect(jsonPath("$[0].subjectName").value("Java Programming"))
                .andExpect(jsonPath("$[0].venueName").value("Lab 1"))
                .andExpect(jsonPath("$[0].substituteFaculty").value("Ms. Priya"));

        assertThat(facultyLeaveRepo.findByDate(nextMonday)).hasSize(1);
        assertThat(coverageRequestRepo.findAll()).anySatisfy(request ->
                assertThat(request.getAbsentStaff()).isEqualTo("Mr. Kumar"));
        assertThat(substitutionRepo.findAll()).anySatisfy(substitution ->
                assertThat(substitution.getOriginalFaculty()).isEqualTo("Mr. Kumar"));
        assertThat(substitutionRepo.findByDateAndSectionName(nextMonday, secA.getSectionName()))
                .anySatisfy(substitution -> {
                    assertThat(substitution.getSubjectName()).isEqualTo("Java Programming");
                    assertThat(substitution.getVenueName()).isEqualTo("Lab 1");
                });

        Long substitutionId = substitutionRepo.findByDateAndSectionName(nextMonday, secA.getSectionName()).get(0).getId();
        mockMvc.perform(delete("/api/operations/substitutions/" + substitutionId)
                        .header("Authorization", "Bearer " + fac2Jwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/operations/substitutions/" + substitutionId)
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isNoContent());
        assertThat(substitutionRepo.findByDateAndSectionName(nextMonday, secA.getSectionName())).isEmpty();

        PeriodNotification periodNotification = new PeriodNotification();
        periodNotification.setDate(nextMonday);
        periodNotification.setDay("Monday");
        periodNotification.setPeriodIndex(2);
        periodNotification.setSectionName(secA.getSectionName());
        periodNotification.setOriginalFaculty("Mr. Kumar");
        periodNotification.setStaff("Ms. Priya");
        periodNotification.setSource("substitution");
        periodNotification = periodNotificationRepo.save(periodNotification);
        mockMvc.perform(delete("/api/operations/period-notifications/" + periodNotification.getId())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isNoContent());
        assertThat(periodNotificationRepo.findById(periodNotification.getId())).isEmpty();

        Long leaveId = facultyLeaveRepo.findByDate(nextMonday).get(0).getId();
        mockMvc.perform(delete("/api/faculty-leaves/" + leaveId)
                        .header("Authorization", "Bearer " + fac2Jwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/faculty-leaves/" + leaveId)
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isNoContent());
        assertThat(facultyLeaveRepo.findByDate(nextMonday)).isEmpty();
    }

    @Test
    void passwordRecoveryRequiresRegisteredMobileAndUpdatesLoginCredentials() throws Exception {
        mockMvc.perform(post("/api/auth/verify-recovery")
                        .param("username", stu1User.getUsername())
                        .param("accountType", "STUDENT")
                        .param("mobile", "1111111111"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/reset-password/mobile")
                        .param("username", stu1User.getUsername())
                        .param("accountType", "STUDENT")
                        .param("mobile", "1111111111")
                        .param("newPassword", "freshpass1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/verify-recovery")
                        .param("username", stu1User.getUsername())
                        .param("accountType", "STUDENT")
                        .param("mobile", "9876543210"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        mockMvc.perform(post("/api/auth/reset-password/mobile")
                        .param("username", stu1User.getUsername())
                        .param("accountType", "STUDENT")
                        .param("mobile", "9876543210")
                        .param("newPassword", "freshpass1"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test_stu1_zz\",\"password\":\"pass123\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test_stu1_zz\",\"password\":\"freshpass1\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void facultyRecoveryAcceptsRegisteredPhoneWithCountryCode() throws Exception {
        mockMvc.perform(post("/api/auth/verify-recovery")
                        .param("username", fac1User.getUsername())
                        .param("accountType", "FACULTY")
                        .param("mobile", "9876543210"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        mockMvc.perform(post("/api/auth/verify-recovery")
                        .param("username", fac1User.getUsername())
                        .param("accountType", "STUDENT")
                        .param("mobile", "9876543210"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/reset-password")
                        .param("username", fac1User.getUsername())
                        .param("email", "fac1_zz@test.edu")
                        .param("newPassword", "freshpass1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void authenticatedPasswordChangeUpdatesTheCredentialUsedForLogin() throws Exception {
        String studentJwt = jwtUtil.generateToken(
                userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + studentJwt)
                        .param("currentPassword", "pass123")
                        .param("newPassword", "changedpw1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test_stu1_zz\",\"password\":\"changedpw1\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanAssignReassignAndRemoveClassAdvisorPersistently() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String facultyJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String assignment = "{\"sectionName\":\"II ZZC A\"}";

        mockMvc.perform(put("/api/teachers/" + fac1.getId() + "/class-advisor")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classAdvisorFor").value("II ZZC A"));
        assertThat(teacherRepo.findById(fac1.getId()).orElseThrow().getClassAdvisorFor()).isEqualTo("II ZZC A");

        mockMvc.perform(put("/api/teachers/" + fac2.getId() + "/class-advisor")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignment))
                .andExpect(status().isOk());
        assertThat(teacherRepo.findById(fac1.getId()).orElseThrow().getClassAdvisorFor()).isEmpty();
        assertThat(teacherRepo.findById(fac2.getId()).orElseThrow().getClassAdvisorFor()).isEqualTo("II ZZC A");

        mockMvc.perform(delete("/api/teachers/" + fac2.getId() + "/class-advisor")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
        assertThat(teacherRepo.findById(fac2.getId()).orElseThrow().getClassAdvisorFor()).isEmpty();

        mockMvc.perform(put("/api/teachers/" + fac1.getId() + "/class-advisor")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignment))
                .andExpect(status().isForbidden());
    }

    @Test
    void facultyAndAdminCanControlQuizVisibilityPerClassAndGlobally() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String facultyJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String studentJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        // Student cannot toggle section or global quiz visibility
        mockMvc.perform(put("/api/quizzes/visibility/section/" + secA.getId())
                        .header("Authorization", "Bearer " + studentJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());

        // Faculty cannot toggle admin global/all-class quiz visibility
        mockMvc.perform(put("/api/quizzes/visibility/all")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());

        // Faculty hides quiz for secA -> student in secA sees visible=false and gets 403 on quizzes endpoint
        mockMvc.perform(put("/api/quizzes/visibility/section/" + secA.getId())
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectiveQuizVisible").value(false));

        mockMvc.perform(get("/api/quizzes/visibility/student")
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(false));

        mockMvc.perform(get("/api/quizzes/section/" + secA.getId())
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isForbidden());

        // secB remains enabled for its students
        String stu2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu2User.getUsername()), "ROLE_STUDENT");
        mockMvc.perform(get("/api/quizzes/visibility/student")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(true));

        // Faculty re-enables secA -> student in secA sees visible=true and 200
        mockMvc.perform(put("/api/quizzes/visibility/section/" + secA.getId())
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectiveQuizVisible").value(true));

        mockMvc.perform(get("/api/quizzes/section/" + secA.getId())
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isOk());

        // Admin disables overall quiz access for all classes -> even secA/secB students become hidden (403)
        mockMvc.perform(put("/api/quizzes/visibility/global")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.globalQuizEnabled").value(false));

        mockMvc.perform(get("/api/quizzes/visibility/student")
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(false));
        mockMvc.perform(get("/api/quizzes/visibility/student")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(false));

        // Admin re-enables all classes
        mockMvc.perform(put("/api/quizzes/visibility/all")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.globalQuizEnabled").value(true));

        mockMvc.perform(get("/api/quizzes/visibility/student")
                        .header("Authorization", "Bearer " + studentJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(true));
    }

    @Test
    void testTimetableExcelAndCsvImportPersistsCorrectly() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        // Build real .xlsx workbook including Tea Break, Lunch Break, Activity, numeric cell, and abbreviated day
        byte[] xlsxBytes;
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
            org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("Timetable");
            org.apache.poi.ss.usermodel.Row hdr = sheet.createRow(0);
            hdr.createCell(0).setCellValue("Day");
            hdr.createCell(1).setCellValue("Period 1");
            hdr.createCell(2).setCellValue("Tea Break");
            hdr.createCell(3).setCellValue("Period 2");
            hdr.createCell(4).setCellValue("Lunch Break");
            hdr.createCell(5).setCellValue("Activity");
            hdr.createCell(6).setCellValue("Period 3");

            org.apache.poi.ss.usermodel.Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("MON");
            r1.createCell(1).setCellValue("CS301 (Mr. Kumar - CR101)");
            r1.createCell(2).setCellValue("TEA BREAK");
            r1.createCell(3).setCellValue(102); // Numeric cell should not throw IllegalStateException
            r1.createCell(4).setCellValue("LUNCH BREAK");
            r1.createCell(5).setCellValue("Club");
            r1.createCell(6).setCellValue("FREE");

            wb.write(baos);
            xlsxBytes = baos.toByteArray();
        }

        org.springframework.mock.web.MockMultipartFile xlsxFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "timetable.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                xlsxBytes);

        // Student role must be rejected
        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(xlsxFile)
                        .param("section", secA.getSectionName())
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isForbidden());

        // Admin import .xlsx succeeds and writes exact periods to DB
        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(xlsxFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesSaved").value(2))
                .andExpect(jsonPath("$.sectionName").value(secA.getSectionName()))
                .andExpect(jsonPath("$.grid.Monday.P1").value("CS301, Mr. Kumar, CR101"))
                .andExpect(jsonPath("$.grid.Monday.P2").value("102"));

        List<TimetableEntry> dbAfterXlsx = timetableRepo.findBySectionId(secA.getId());
        // 1 pre-existing Monday P3 entry from setupFixtures preserved + 2 newly imported (Monday P1, P2) = 3 total
        assertThat(dbAfterXlsx).hasSize(3);
        assertThat(dbAfterXlsx).anyMatch(e -> e.getTimeSlot() != null && e.getTimeSlot().getSlotNumber() == 1);
        assertThat(dbAfterXlsx).anyMatch(e -> e.getTimeSlot() != null && e.getTimeSlot().getSlotNumber() == 2);
        assertThat(dbAfterXlsx).anyMatch(e -> e.getTimeSlot() != null && e.getTimeSlot().getSlotNumber() == 3);

        // Admin import .csv (with UTF-8 BOM & quoted cell) for semester 4 succeeds cleanly
        String csvContent = "\uFEFFDay,Period 1,Tea Break,Period 2\nTuesday,\"CS401, Ms. Priya, CR101\",TEA BREAK,FREE\n";
        org.springframework.mock.web.MockMultipartFile csvFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "timetable.csv",
                "text/csv",
                csvContent.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(csvFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "4")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesSaved").value(1))
                .andExpect(jsonPath("$.semester").value(4))
                .andExpect(jsonPath("$.grid.Tuesday.P1").value("CS401, Ms. Priya, CR101"));

        // Verify custom subject & custom venue persistence endpoints work cleanly
        mockMvc.perform(post("/api/operations/custom-subjects")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shortName\":\"AI301\",\"subjectCode\":\"23CS399\",\"title\":\"AI Systems\",\"faculty\":\"Dr. Rao\",\"category\":\"cat-theory\",\"venue\":\"SF 04\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjectCode").value("23CS399"));

        mockMvc.perform(post("/api/operations/custom-venues")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Seminar Hall 2\",\"venueType\":\"Auditorium\",\"block\":\"Main\",\"capacity\":\"120\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Seminar Hall 2"));
    }

    @Test
    void testBulkSem8CompletionAndPermanentStudentDelete() throws Exception {
        String facultyJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        // Attach dependent EmailSubscription to confirm FK-safe deletion of Student + User
        EmailSubscription sub = new EmailSubscription();
        sub.setUser(stu1User);
        sub.setEmail("stu1_sem8_cleanup@test.edu");
        sub.setVerified(true);
        sub.setNotificationsEnabled(true);
        subscriptionRepo.save(sub);

        Student targetStudent = studentRepo.findByUserId(stu1User.getId()).orElseThrow();
        Long targetStudentId = targetStudent.getId();
        String targetUsername = stu1User.getUsername();

        // Mark student as Semester 8 Completed
        mockMvc.perform(post("/api/students/bulk-semester")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentIds\":[" + targetStudentId + "],\"newSemester\":8,\"completedSem8\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(1))
                .andExpect(jsonPath("$.newSemester").value(8))
                .andExpect(jsonPath("$.completedSem8").value(true));

        Student promoted = studentRepo.findById(targetStudentId).orElseThrow();
        assertThat(promoted.getSemester()).isEqualTo(8);
        assertThat(promoted.getSemesterChangeNote()).contains("Sem 8 Completed");

        // Student role must NOT be allowed to bulk-delete
        mockMvc.perform(post("/api/students/bulk-delete")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentIds\":[" + targetStudentId + "]}"))
                .andExpect(status().isForbidden());

        // Faculty deletes selected Sem 8 completed student -> removed from DB & User website access revoked
        mockMvc.perform(post("/api/students/bulk-delete")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentIds\":[" + targetStudentId + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedCount").value(1));

        assertThat(studentRepo.findById(targetStudentId)).isEmpty();
        assertThat(userRepo.findByUsername(targetUsername)).isEmpty();
        assertThat(subscriptionRepo.findByUserId(stu1User.getId())).isEmpty();

        // Old student JWT must no longer authenticate website APIs
        mockMvc.perform(get("/api/quizzes/visibility/student")
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isForbidden());

        // Deleted student login must fail
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + targetUsername + "\",\"password\":\"Pass@123\",\"loginType\":\"STUDENT\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testAiQuizGenerationNonRepeatingAndDifficultyStratified() throws Exception {
        String facultyJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        // Student cannot call Faculty AI generator
        mockMvc.perform(post("/api/quizzes/generate")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"Data Structures\",\"difficulty\":\"Easy\",\"count\":3}"))
                .andExpect(status().isForbidden());

        // 1. Easy level -> 5 marks each, 4 unique questions
        String easyRes = mockMvc.perform(post("/api/quizzes/generate")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"Data Structures\",\"difficulty\":\"Easy\",\"type\":\"MCQ\",\"count\":4,\"provider\":\"BUILT_IN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.difficultyApplied").value("Easy"))
                .andExpect(jsonPath("$.questions.length()").value(4))
                .andExpect(jsonPath("$.questions[0].marks").value(5))
                .andReturn().getResponse().getContentAsString();

        // 2. Hard level -> 15 marks each, completely distinct stems from Easy!
        String hardRes = mockMvc.perform(post("/api/quizzes/generate")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"Data Structures\",\"difficulty\":\"Hard\",\"type\":\"MCQ\",\"count\":4,\"provider\":\"BUILT_IN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.difficultyApplied").value("Hard"))
                .andExpect(jsonPath("$.questions.length()").value(4))
                .andExpect(jsonPath("$.questions[0].marks").value(15))
                .andReturn().getResponse().getContentAsString();

        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var easyTree = mapper.readTree(easyRes).path("questions");
        var hardTree = mapper.readTree(hardRes).path("questions");
        Set<String> easyTexts = new HashSet<>();
        for (var q : easyTree) easyTexts.add(q.path("questionText").asText());
        assertThat(easyTexts).hasSize(4);

        Set<String> hardTexts = new HashSet<>();
        for (var q : hardTree) hardTexts.add(q.path("questionText").asText());
        assertThat(hardTexts).hasSize(4);
        assertThat(hardTexts).doesNotContainAnyElementsOf(easyTexts);

        // 3. Re-generating same topic & difficulty does NOT repeat previous batch stems
        String easyRes2 = mockMvc.perform(post("/api/quizzes/generate")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"Data Structures\",\"difficulty\":\"Easy\",\"type\":\"MCQ\",\"count\":4,\"provider\":\"BUILT_IN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()").value(4))
                .andReturn().getResponse().getContentAsString();
        Set<String> easyTexts2 = new HashSet<>();
        for (var q : mapper.readTree(easyRes2).path("questions")) easyTexts2.add(q.path("questionText").asText());
        assertThat(easyTexts2).hasSize(4);
        assertThat(easyTexts2).doesNotContainAnyElementsOf(easyTexts);
    }

    @Test
    void testAdminCanEnableAndDisableDownloadTtSetting() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String facultyJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        // Faculty and Student cannot toggle Download TT setting
        mockMvc.perform(put("/api/operations/download-tt-setting")
                        .header("Authorization", "Bearer " + facultyJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/operations/download-tt-setting")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());

        // Admin disables Download TT -> GET reflects false for all authenticated roles
        mockMvc.perform(put("/api/operations/download-tt-setting")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.downloadTtEnabled").value(false));

        mockMvc.perform(get("/api/operations/download-tt-setting")
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.downloadTtEnabled").value(false));

        // Admin re-enables Download TT -> GET reflects true
        mockMvc.perform(put("/api/operations/download-tt-setting")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.downloadTtEnabled").value(true));

        mockMvc.perform(get("/api/operations/download-tt-setting")
                        .header("Authorization", "Bearer " + facultyJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.downloadTtEnabled").value(true));
    }

    @Test
    void testBackfillExistingFacultyTimetableFromPreExistingStudentEntries() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // Pre-existing manual Faculty TT for fac1 (missing Monday.P3 from entryA)
        FacultyTimetable existingFt = new FacultyTimetable();
        existingFt.setUsername(fac1User.getUsername());
        existingFt.setDataJson("{\"Monday\":{\"ACT\":\"Mentoring\"}}");
        facultyTimetableRepo.save(existingFt);

        // Pre-existing Student TT entry on secB assigned via title/no-space variant while fallback teacher is fac1
        TimeSlot p4 = slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 4)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(4, "12:15", "01:15")));
        TimetableEntry fallbackEntry = new TimetableEntry();
        fallbackEntry.setSection(secB);
        fallbackEntry.setDay("Tuesday");
        fallbackEntry.setTimeSlot(p4);
        fallbackEntry.setSubject(subjJava);
        fallbackEntry.setTeacher(fac1); // simulates old fallback teacher #0
        fallbackEntry.setAssignedFaculty("Ms.PriyaS"); // compact variant without space
        fallbackEntry.setAssignedVenue("SF-09");
        fallbackEntry.setSemester(3);
        timetableRepo.save(fallbackEntry);

        mockMvc.perform(post("/api/operations/sync-faculty-timetables")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.syncedSlots").isNumber());

        // Existing fac1 Faculty TT gets Monday.P3 backfilled while preserving manual ACT slot
        String fac1Json = facultyTimetableRepo.findByUsernameIgnoreCase(fac1User.getUsername()).orElseThrow().getDataJson();
        assertThat(fac1Json).contains("\"ACT\":\"Mentoring\"");
        assertThat(fac1Json).contains("\"P3\":\"Java Programming, II ZZC A, ZZ-101\"");

        // fac2 gets both Monday.P3 (from setup) and Tuesday.P4 (from compact "Ms.PriyaS", not leaked to fac1)
        String fac2Json = facultyTimetableRepo.findByUsernameIgnoreCase(fac2User.getUsername()).orElseThrow().getDataJson();
        assertThat(fac2Json).contains("\"P3\":\"Database Management Systems, II ZZC B, ZZ-204\"");
        assertThat(fac2Json).contains("\"P4\":\"Java Programming, II ZZC B, SF-09\"");
        assertThat(fac1Json).doesNotContain("SF-09");
    }

    @Test
    void testAssignAndReassignStudentTimetableUpdatesFacultyTimetableAutomatically() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String fac2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac2User.getUsername()), "ROLE_FACULTY");

        // 1. Faculty 1 has a manual slot in their timetable
        mockMvc.perform(post("/api/operations/faculty-timetables/" + fac1User.getUsername())
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataJson\":\"{\\\"Monday\\\":{\\\"ACT\\\":\\\"Club Activity\\\"}}\"}"))
                .andExpect(status().isOk());

        // 2. Admin assigns Student TT for II ZZC A placing Mr. Kumar on Monday P1
        mockMvc.perform(post("/api/timetable/assign-class")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"department\":\"ZZC\",\"year\":\"II\",\"semester\":3,\"sectionCode\":\"A\",\"sectionName\":\"II ZZC A\",\"grid\":{\"Monday\":{\"P1\":\"JAVA, Mr. Kumar, SF 04\"}}}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/operations/faculty-timetables/" + fac1User.getUsername())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("\"P1\":\"JAVA, II ZZC A, SF 04\"")))
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("\"ACT\":\"Club Activity\"")));

        // 3. Reassign Monday P1 on II ZZC A from Mr. Kumar to Priya S via save-manual
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC A\",\"semester\":3,\"grid\":{\"Monday\":{\"P1\":\"DBMS, Priya S, SF 05\"}}}"))
                .andExpect(status().isOk());

        // Old faculty Monday P1 auto-synced slot is cleared while manual ACT slot stays; new faculty gets DBMS
        String fac1After = facultyTimetableRepo.findByUsernameIgnoreCase(fac1User.getUsername()).orElseThrow().getDataJson();
        assertThat(fac1After).contains("\"ACT\":\"Club Activity\"");
        assertThat(fac1After).doesNotContain("JAVA, II ZZC A, SF 04");

        mockMvc.perform(get("/api/operations/faculty-timetables/" + fac2User.getUsername())
                        .header("Authorization", "Bearer " + fac2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("\"P1\":\"DBMS, II ZZC A, SF 05\"")));
    }

    @Test
    void testAssigningAlreadyAssignedFacultyToAnotherClassReturnsConflictMessage() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // In setupFixtures(), Mr. Kumar (fac1) is already assigned to II ZZC A on Monday Period 3.
        // Attempting to assign Mr. Kumar to II ZZC B on Monday Period 3 must return 409 with conflict message.
        mockMvc.perform(post("/api/timetable/assign-class")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"department\":\"ZZC\",\"year\":\"II\",\"semester\":3,\"sectionCode\":\"B\",\"sectionName\":\"II ZZC B\",\"grid\":{\"Monday\":{\"P3\":\"JAVA, Mr. Kumar, ZZ-204\"}}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("is already assigned to II ZZC A")))
                .andExpect(jsonPath("$.conflicts[0].existingSection").value("II ZZC A"))
                .andExpect(jsonPath("$.conflicts[0].day").value("Monday"))
                .andExpect(jsonPath("$.conflicts[0].slotNumber").value(3));

        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC B\",\"semester\":3,\"grid\":{\"Monday\":{\"P3\":\"DBMS, Kumar R, ZZ-204\"}}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("is already assigned to II ZZC A")));

        // Pre-check endpoint reflects conflict for II ZZC B, but allows re-saving II ZZC A itself
        mockMvc.perform(post("/api/timetable/check-faculty-conflicts")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC B\",\"semester\":3,\"grid\":{\"Monday\":{\"P3\":\"DBMS, Mr. Kumar, ZZ-204\"}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasConflicts").value(true))
                .andExpect(jsonPath("$.conflicts[0].message").value(org.hamcrest.Matchers.containsString("II ZZC A")));

        mockMvc.perform(post("/api/timetable/check-faculty-conflicts")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC A\",\"semester\":3,\"grid\":{\"Monday\":{\"P3\":\"JAVA, Mr. Kumar, ZZ-101\"}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasConflicts").value(false));

        // Live suggestions endpoint includes active faculty assignments map for frontend conflict detection
        mockMvc.perform(get("/api/operations/tt-suggestions")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments").isArray())
                .andExpect(jsonPath("$.assignments[0].sectionName").isNotEmpty());
    }

    @Test
    void testSavingActivityAndExtraAddedPeriodInStudentTtSyncsToFacultyTt() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");

        // Save Student TT with Activity ("ACT") and extra added column ("P11_1234")
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC A\",\"semester\":3,\"grid\":{\"Tuesday\":{\"ACT\":\"IoT, Mr. Kumar, FF 02\",\"P11_1234\":\"Mentoring, Mr. Kumar, SF 04\"}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesSaved").value(2));

        // Verify Faculty TT automatically received Tuesday.ACT and Tuesday.P11
        mockMvc.perform(get("/api/operations/faculty-timetables/" + fac1User.getUsername())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("\"ACT\":\"IoT, II ZZC A, FF 02\"")))
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("\"P11\":\"Mentoring, II ZZC A, SF 04\"")));

        // Assigning another class at the same Tuesday ACT slot for the same faculty triggers 409 conflict
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC B\",\"semester\":3,\"grid\":{\"Tuesday\":{\"ACT\":\"Cloud, Kumar R, SF 05\"}}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Activity (ACT)")));
    }

    @Test
    void testStudentCurrentPeriodDashboardExcludesUnscheduledOrOverlappingSlot8() throws Exception {
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");

        // Ensure standard P1..P7 plus a rogue/unscheduled slot 8 overlapping P6/P7 exist in time_slots
        slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 1)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(1, "08:40", "09:40")));
        slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 6)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(6, "14:30", "15:20")));
        slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 7)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(7, "15:20", "16:10")));
        slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 8)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(8, "14:40", "15:30")));

        // secA (stu1User) has no scheduled Period 8/ACT entry -> todayTimetable must never include Period 8
        mockMvc.perform(get("/api/student/dashboard/current")
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.todayTimetable[*].name", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Period 8"))))
                .andExpect(jsonPath("$.todayTimetable[*].name", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Activity (ACT)"))));
    }

    @Test
    void testExcelUpsertsUpdateExistingStudentTeacherSubjectAndVenueInDb() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        Student st1 = studentRepo.findByRegisterNumber("ZZ001").orElseThrow();
        // 1. Update existing student (st1) including department, section, semester & synced email
        mockMvc.perform(put("/api/students/" + st1.getId())
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Updated\",\"lastName\":\"Student\",\"email\":\"updated.stu1@example.com\",\"collegeEmail\":\"updated.stu1@sece.ac.in\",\"phone\":\"9876543210\",\"parentPhone1\":\"9123456780\",\"residentType\":\"Hosteller\",\"hostelBlock\":\"B\",\"roomNumber\":\"204\",\"semester\":5,\"department\":{\"name\":\"IT\",\"code\":\"IT\"},\"course\":{\"name\":\"BTECH-IT\"},\"section\":{\"sectionName\":\"III IT A\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Updated"))
                .andExpect(jsonPath("$.semester").value(5))
                .andExpect(jsonPath("$.department.code").value("IT"))
                .andExpect(jsonPath("$.section.sectionName").value("III IT A"));

        Student refreshedStu = studentRepo.findById(st1.getId()).orElseThrow();
        assertThat(refreshedStu.getUser().getEmail()).isEqualTo("updated.stu1@example.com");

        // 2. Update existing teacher (fac1) including displayName & subjectHandling
        mockMvc.perform(put("/api/teachers/" + fac1.getId())
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":\"EMP101\",\"firstName\":\"Dr. Kumar\",\"lastName\":\"Updated\",\"personalEmail\":\"kumar.upd@example.com\",\"collegeEmail\":\"kumar.upd@sece.ac.in\",\"phone1\":\"9000011111\",\"phone2\":\"9000022222\",\"subjectHandling\":\"Cloud Computing\",\"department\":{\"code\":\"IT\",\"name\":\"IT\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Dr. Kumar Updated"))
                .andExpect(jsonPath("$.subjectHandling").value("Cloud Computing"));

        // 3. Upsert custom subject twice with same code (case-insensitive) updates existing row without duplicating
        long subjBefore = customSubjectRepo.count();
        mockMvc.perform(post("/api/operations/custom-subjects")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shortName\":\"CC101\",\"subjectCode\":\"CC101\",\"title\":\"Cloud Basics\",\"faculty\":\"Kumar\",\"category\":\"cat-theory\",\"venue\":\"SF 04\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cloud Basics"));

        mockMvc.perform(post("/api/operations/custom-subjects")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shortName\":\"CC101\",\"subjectCode\":\"cc101\",\"title\":\"Cloud Architecture\",\"faculty\":\"Dr. Kumar Updated\",\"category\":\"cat-theory\",\"venue\":\"Cloud Lab\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cloud Architecture"))
                .andExpect(jsonPath("$.faculty").value("Dr. Kumar Updated"));

        assertThat(customSubjectRepo.count()).isEqualTo(subjBefore + 1);

        // /api/subjects without explicit department also resolves default department & upserts cleanly
        mockMvc.perform(post("/api/subjects")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectCode\":\"CC101\",\"subjectName\":\"Cloud Architecture\",\"type\":\"THEORY\",\"credits\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjectCode").value("CC101"));

        // 4. Upsert custom venue twice with same name updates row without duplicating
        long venueBefore = customVenueRepo.count();
        mockMvc.perform(post("/api/operations/custom-venues")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"AI Seminar Hall\",\"venueType\":\"Classroom\",\"block\":\"A\",\"capacity\":\"60\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/operations/custom-venues")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ai seminar hall\",\"venueType\":\"Lab\",\"block\":\"B\",\"capacity\":\"120\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueType").value("Lab"))
                .andExpect(jsonPath("$.capacity").value("120"));

        assertThat(customVenueRepo.count()).isEqualTo(venueBefore + 1);
    }

    @Test
    void testSavingFacultyTimetableReverseSyncsToStudentTimetableAndPreservesOtherFacultySlots() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String fac2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac2User.getUsername()), "ROLE_FACULTY");

        // Pre-seed II ZZC A Tuesday P2 assigned to fac1 (Mr. Kumar)
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"section\":\"II ZZC A\",\"semester\":3,\"grid\":{\"Tuesday\":{\"P2\":\"JAVA, Mr. Kumar, SF 04\"}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesSaved").value(1));

        // 1. fac2 saves Faculty Personal Timetable assigning herself Monday P1 and Monday ACT on II ZZC A
        mockMvc.perform(post("/api/operations/faculty-timetables/" + fac2User.getUsername())
                        .header("Authorization", "Bearer " + fac2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataJson\":\"{\\\"Monday\\\":{\\\"P1\\\":\\\"DBMS, II ZZC A, FF 04\\\",\\\"ACT\\\":\\\"Mentoring, II ZZC A, FF 04\\\"}}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentSync.entriesUpdated").value(2))
                .andExpect(jsonPath("$.studentSync.affectedSections", org.hamcrest.Matchers.hasItem("II ZZC A")));

        // Verify Student TT for secA now has fac2's Monday P1 & ACT AND still keeps fac1's Tuesday P2
        mockMvc.perform(get("/api/timetable/section/" + secA.getId())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.day=='Monday' && @.slotNumber==1)].subjectName").value("DBMS"))
                .andExpect(jsonPath("$[?(@.day=='Monday' && @.slotNumber==8)].subjectName").value("Mentoring"))
                .andExpect(jsonPath("$[?(@.day=='Tuesday' && @.slotNumber==2)].subjectName").value("JAVA"));

        // 2. fac2 removes Monday ACT and updates Monday P1 -> removes her stale ACT row cleanly while leaving fac1's Tuesday P2 intact
        mockMvc.perform(post("/api/operations/faculty-timetables/" + fac2User.getUsername())
                        .header("Authorization", "Bearer " + fac2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataJson\":\"{\\\"Monday\\\":{\\\"P1\\\":\\\"DBMS LAB, II ZZC A, FS Lab\\\",\\\"ACT\\\":\\\"\\\"}}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentSync.entriesUpdated").value(1))
                .andExpect(jsonPath("$.studentSync.entriesRemoved").value(1));

        mockMvc.perform(get("/api/timetable/section/" + secA.getId())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.day=='Monday' && @.slotNumber==1)].subjectName").value("DBMS LAB"))
                .andExpect(jsonPath("$[?(@.day=='Tuesday' && @.slotNumber==2)].subjectName").value("JAVA"));

        // 3. Conflict: fac2 tries to claim Tuesday P2 for II ZZC A which already belongs to fac1 -> 409 Conflict
        mockMvc.perform(post("/api/operations/faculty-timetables/" + fac2User.getUsername())
                        .header("Authorization", "Bearer " + fac2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataJson\":\"{\\\"Monday\\\":{\\\"P1\\\":\\\"DBMS LAB, II ZZC A, FS Lab\\\"},\\\"Tuesday\\\":{\\\"P2\\\":\\\"Cloud, II ZZC A, FF 02\\\"}}\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("II ZZC A already has Mr. Kumar")));
    }

    @Test
    void testAnySubjectFacultyCanPublishClassDocumentAndOnlyTargetSectionStudentsReceiveIt() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String stu1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");
        String stu2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu2User.getUsername()), "ROLE_STUDENT");

        org.springframework.mock.web.MockMultipartFile pdfFile = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "unit3-notes.pdf",
                "application/pdf",
                "%PDF-1.4 sample content".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        // Subject-handling faculty (fac1) publishes to II ZZC B without specifying publishedBy -> resolves Mr. Kumar
        String publishJson = mockMvc.perform(multipart("/api/class-documents/publish")
                        .file(pdfFile)
                        .param("sectionName", "II ZZC B")
                        .param("title", "Unit 3 Java Notes")
                        .param("note", "Prepare before lab")
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sectionName").value("II ZZC B"))
                .andExpect(jsonPath("$.publishedBy").value(org.hamcrest.Matchers.containsString("Mr. Kumar")))
                .andReturn().getResponse().getContentAsString();

        Number docIdNum = com.jayway.jsonpath.JsonPath.read(publishJson, "$.id");
        long docId = docIdNum.longValue();

        // Target student in II ZZC B receives the file in Class Documents list and can download it
        mockMvc.perform(get("/api/class-documents")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.hasItem("Unit 3 Java Notes")));

        mockMvc.perform(get("/api/class-documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk());

        // Student in another class (II ZZC A) does NOT see II ZZC B's file and is forbidden from downloading it
        mockMvc.perform(get("/api/class-documents")
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Unit 3 Java Notes"))));

        mockMvc.perform(get("/api/class-documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isForbidden());

        // Faculty/Admin can list all published files across classes (?all=true), whereas Student still only gets own section
        mockMvc.perform(get("/api/class-documents?all=true")
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.hasItem("Unit 3 Java Notes")));

        mockMvc.perform(get("/api/class-documents?all=true")
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Unit 3 Java Notes"))));

        // Delete previously published class files for II ZZC B -> students in II ZZC B no longer see it
        mockMvc.perform(delete("/api/class-documents/section")
                        .param("sectionName", "II ZZC B")
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedCount").value(1));

        mockMvc.perform(get("/api/class-documents")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Unit 3 Java Notes"))));
    }

    @Test
    void testReverseSyncNeverPutsVenueFirstAsSubjectAndSkipsMissingSubject() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");

        // Ensure venue FF 02 exists as a Classroom so backend recognizes it as a venue
        Classroom room = new Classroom();
        room.setRoomNumber("FF 02");
        room.setBuilding("Main");
        room.setCapacity(60);
        classroomRepo.save(room);

        String facPayload = """
                {
                  "dataJson": "{\\"Wednesday\\":{\\"P3\\":\\"II ZZC A, FF 02, Distributed Systems\\",\\"P4\\":\\"FF 02, II ZZC A\\"}}"
                }
                """;

        mockMvc.perform(post("/api/operations/faculty-timetables/" + fac1User.getUsername())
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(facPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentSync.skippedMissingSubject[0]").value(org.hamcrest.Matchers.containsString("FF 02")));

        // P3 ("II ZZC A, FF 02, Distributed Systems") must store Subject="Distributed Systems" & Venue="FF 02" (never Venue as Subject)
        // P4 ("FF 02, II ZZC A") has no Subject and must NOT create a Student TT period with Subject="FF 02"
        List<TimetableEntry> entries = timetableRepo.findBySectionId(secA.getId());
        TimetableEntry wedP3 = entries.stream()
                .filter(e -> "Wednesday".equalsIgnoreCase(e.getDay()) && e.getTimeSlot() != null && e.getTimeSlot().getSlotNumber() == 3)
                .findFirst().orElse(null);
        org.junit.jupiter.api.Assertions.assertNotNull(wedP3, "Wednesday Period 3 should sync to II ZZC A");
        org.junit.jupiter.api.Assertions.assertEquals("Distributed Systems", wedP3.getSubject().getSubjectName());
        org.junit.jupiter.api.Assertions.assertEquals("FF 02", wedP3.getAssignedVenue());

        boolean hasVenueAsSubject = entries.stream()
                .anyMatch(e -> e.getSubject() != null && "FF 02".equalsIgnoreCase(e.getSubject().getSubjectName()));
        org.junit.jupiter.api.Assertions.assertFalse(hasVenueAsSubject, "Venue FF 02 must never be stored as a Subject in Student TT");
    }

    @Test
    void testOnlyAdminCanPublishToAllClassesAndAllSectionStudentsReceiveIt() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(fac1User.getUsername()), "ROLE_FACULTY");
        String stu1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu1User.getUsername()), "ROLE_STUDENT");
        String stu2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stu2User.getUsername()), "ROLE_STUDENT");

        org.springframework.mock.web.MockMultipartFile circular = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "college-circular.pdf",
                "application/pdf",
                "%PDF-1.4 college circular".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        // Faculty MUST be blocked (403) from publishing to All Classes
        mockMvc.perform(multipart("/api/class-documents/publish")
                        .file(circular)
                        .param("publishAllClasses", "true")
                        .param("sectionName", "ALL CLASSES")
                        .param("title", "Semester Circular")
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isForbidden());

        // Admin can publish to All Classes
        String adminPub = mockMvc.perform(multipart("/api/class-documents/publish")
                        .file(circular)
                        .param("publishAllClasses", "true")
                        .param("title", "Semester Circular")
                        .param("note", "All classes circular")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sectionName").value("ALL CLASSES"))
                .andExpect(jsonPath("$.title").value("Semester Circular"))
                .andReturn().getResponse().getContentAsString();

        long docId = ((Number) com.jayway.jsonpath.JsonPath.read(adminPub, "$.id")).longValue();

        // Students in DIFFERENT sections (II ZZC A and II ZZC B) BOTH see & download the All Classes document
        mockMvc.perform(get("/api/class-documents")
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.hasItem("Semester Circular")));

        mockMvc.perform(get("/api/class-documents")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", org.hamcrest.Matchers.hasItem("Semester Circular")));

        mockMvc.perform(get("/api/class-documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/class-documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + stu2Jwt))
                .andExpect(status().isOk());

        // Faculty cannot delete Admin's All Classes file; Admin can
        mockMvc.perform(delete("/api/class-documents/" + docId)
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/class-documents/" + docId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
    }

    @Test
    void testTimetableExcelImportRemovesDuplicatesAndExistingSlotsUploadsRemainingOnly() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // 1. Seed initial Period 1 on Monday for secA (Sem 3) via first CSV import
        String firstCsv = "Day,Period 1\nMonday,\"CS301, Mr. Kumar, CR101\"\n";
        org.springframework.mock.web.MockMultipartFile firstFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "initial.csv", "text/csv", firstCsv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(firstFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesSaved").value(1));

        // 2. Import file with:
        //    - existing Monday P1 ("CS999, Mr. Kumar, CR999") -> already exists in DB for Monday P1 -> skipped/preserved
        //    - duplicate Monday row -> removed
        //    - new Wednesday P3 ("CS305, Ms. Priya, CR102") -> uploaded
        String secondCsv = String.join("\n",
                "Day,Period 1,Period 3",
                "Monday,\"CS999, Mr. Kumar, CR999\",",
                "Monday,\"CS888, Ms. Priya, CR888\",\"CS777, Ms. Priya, CR777\"",
                "Wednesday,,\"CS305, Ms. Priya, CR102\""
        );
        org.springframework.mock.web.MockMultipartFile secondFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "with-dups.csv", "text/csv", secondCsv.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(secondFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesSaved").value(1))
                .andExpect(jsonPath("$.skippedExisting").value(1))
                .andExpect(jsonPath("$.skippedDuplicates").value(2))
                .andExpect(jsonPath("$.grid.Monday.P1").value("CS301, Mr. Kumar, CR101"))
                .andExpect(jsonPath("$.grid.Wednesday.P3").value("CS305, Ms. Priya, CR102"));
    }

    @Test
    void testTimetableUploadImageRejectsNonTimetablePdfAndUnsupportedFiles() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // 1. Create a real text PDF that represents a non-timetable flowchart/diagram report
        byte[] nonTimetablePdfBytes;
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument();
             java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
            doc.addPage(page);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(org.apache.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Student Role - Flow with Techniques and Security Diagram");
                cs.newLineAtOffset(0, -20);
                cs.showText("Step 1: Student Login -> JwtFilter validates signature -> 403 Forbidden if unauthenticated.");
                cs.endText();
            }
            doc.save(baos);
            nonTimetablePdfBytes = baos.toByteArray();
        }

        org.springframework.mock.web.MockMultipartFile flowchartPdf = new org.springframework.mock.web.MockMultipartFile(
                "file", "01_student_flow.pdf", "application/pdf", nonTimetablePdfBytes);

        mockMvc.perform(multipart("/api/timetable/upload-image")
                        .file(flowchartPdf)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Not a valid timetable file")));

        // 2. Corrupt/non-image bytes disguised with .png extension should also be rejected
        org.springframework.mock.web.MockMultipartFile corruptPng = new org.springframework.mock.web.MockMultipartFile(
                "file", "not_an_image.png", "image/png", "this is plain text not png".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/timetable/upload-image")
                        .file(corruptPng)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Not a valid timetable file")));

        // 3. Unsupported document type (.txt) should be rejected
        org.springframework.mock.web.MockMultipartFile textFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "notes.txt", "text/plain", "Random classroom notes".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/timetable/upload-image")
                        .file(textFile)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Not a valid timetable file")));
    }

    @Test
    void testTimetableExcelImportRejectsWrongSheetTypesAndUnsupportedExtensions() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // 1. Faculty CSV uploaded into Timetable Import should be rejected
        String facultyCsv = "Employee ID,First Name,Last Name,Personal Email,College Email,Department\nEMP01,Arun,P,arun@example.com,arun@sece.ac.in,CSE\n";
        org.springframework.mock.web.MockMultipartFile facFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "faculty_list.csv", "text/csv", facultyCsv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(facFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Invalid file uploaded for Timetable")));

        // 2. Venue CSV uploaded into Timetable Import should be rejected
        String venueCsv = "Venue Name,Type,Block,Capacity\nSF 04,Classroom,Main,60\n";
        org.springframework.mock.web.MockMultipartFile venueFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "venues_list.csv", "text/csv", venueCsv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(venueFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Invalid file uploaded for Timetable")));

        // 3. Unsupported extension (.png) uploaded into Timetable Import Excel should be rejected
        org.springframework.mock.web.MockMultipartFile pngFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "image.png", "image/png", new byte[]{1, 2, 3, 4});
        mockMvc.perform(multipart("/api/timetable/import-excel")
                        .file(pngFile)
                        .param("section", secA.getSectionName())
                        .param("semester", "3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Invalid file uploaded for Timetable")));
    }

    @Test
    void testStudentsBlockedFromFacultyAndPurgedFromFacultyTimetables() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // 1. Enrolled student
        User uStu = userRepo.save(new User("25cs999", passwordEncoder.encode("STU1234"), "STU1234", Role.ROLE_STUDENT, "stu999@gmail.com", true));
        Student stu = new Student();
        stu.setRegisterNumber("25CS999");
        stu.setFirstName("DemoStudent");
        stu.setLastName("K");
        stu.setEmail("stu999@gmail.com");
        stu.setCollegeEmail("stu999@sece.ac.in");
        stu.setPhone("9876541234");
        stu.setParentPhone1("9876541235");
        stu.setResidentType("Day Scholar");
        stu.setSemester(3);
        stu.setSection(secA);
        stu.setDepartment(secA.getCourse().getDepartment());
        stu.setCourse(secA.getCourse());
        stu.setUser(uStu);
        studentRepo.save(stu);

        // 2. Trying to create a Teacher with that student's email must fail with 400 Bad Request
        String dupTeacherJson = "{\"employeeId\":\"EMP999\",\"firstName\":\"DemoStudent\",\"lastName\":\"K\",\"personalEmail\":\"stu999@gmail.com\",\"collegeEmail\":\"stu999@sece.ac.in\",\"phone1\":\"9876541234\",\"subjectHandling\":\"General\"}";
        mockMvc.perform(post("/api/teachers")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dupTeacherJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Student")));

        // 3. Trying to save a Faculty Timetable directly for a student username must fail with 400 Bad Request
        mockMvc.perform(post("/api/operations/faculty-timetables/25cs999")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataJson\":\"{}\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Student")));

        // 4. Legacy/pre-existing misplaced student record in teachers + faculty_timetables + invalid @ venue is purged cleanly
        User fakeFacUser = userRepo.save(new User("fdemo012345", passwordEncoder.encode("password123"), "password123", Role.ROLE_FACULTY, "stu999@sece.ac.in", true));
        Teacher fakeTeacher = new Teacher();
        fakeTeacher.setEmployeeId("EMP199999");
        fakeTeacher.setFirstName("DemoStudent");
        fakeTeacher.setLastName("K");
        fakeTeacher.setPersonalEmail("stu999@gmail.com");
        fakeTeacher.setCollegeEmail("stu999@sece.ac.in");
        fakeTeacher.setSubjectHandling("General");
        fakeTeacher.setPhone1("9876541234");
        fakeTeacher.setDepartment(secA.getCourse().getDepartment());
        fakeTeacher.setUser(fakeFacUser);
        teacherRepo.save(fakeTeacher);

        FacultyTimetable fakeFt = new FacultyTimetable();
        fakeFt.setUsername("fdemo012345");
        fakeFt.setDataJson("{\"Monday\":{\"P1\":\"JAVA, II CSE A, SF 04\"}}");
        facultyTimetableRepo.save(fakeFt);

        FacultyTimetable orphanStudentFt = new FacultyTimetable();
        orphanStudentFt.setUsername("25cs999");
        orphanStudentFt.setDataJson("{\"Monday\":{\"P2\":\"DBMS, II CSE A, SF 05\"}}");
        facultyTimetableRepo.save(orphanStudentFt);

        com.smarttimetable.admin.entity.CustomVenue badVenue = new com.smarttimetable.admin.entity.CustomVenue();
        badVenue.setName("fnm999999");
        badVenue.setVenueType("Murugavelli");
        badVenue.setBlock("N");
        badVenue.setCapacity("muru@example.com");
        customVenueRepo.save(badVenue);

        Map<String, Object> cleanup = teacherService.purgeMisplacedStudentTeachers();
        assertThat(((Number) cleanup.get("removedTeachers")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) cleanup.get("removedFacultyTimetables")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) cleanup.get("removedInvalidVenues")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(teacherRepo.findByEmployeeId("EMP199999")).isEmpty();
        assertThat(facultyTimetableRepo.findByUsernameIgnoreCase("fdemo012345")).isEmpty();
        assertThat(facultyTimetableRepo.findByUsernameIgnoreCase("25cs999")).isEmpty();
        assertThat(studentRepo.findByRegisterNumber("25CS999")).isPresent();
    }

    @Test
    void testCreateAndUpdateStudentPersistsNameAndRollNumber() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        String createJson = """
                {
                  "firstName": "Renius K",
                  "lastName": "",
                  "rollNumber": "24CS045",
                  "registerNumber": "71812423045",
                  "email": "renius45@example.com",
                  "collegeEmail": "renius45@sece.ac.in",
                  "phone": "9876501234",
                  "parentPhone1": "9876501235",
                  "residentType": "Day Scholar",
                  "semester": 3,
                  "department": { "name": "CSE" },
                  "course": { "name": "BTECH-CSE" },
                  "section": { "sectionName": "%s" }
                }
                """.formatted(secA.getSectionName());

        mockMvc.perform(post("/api/students")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Renius K"))
                .andExpect(jsonPath("$.rollNumber").value("24CS045"))
                .andExpect(jsonPath("$.name").value("Renius K"))
                .andExpect(jsonPath("$.registerNumber").value("71812423045"));

        Student saved = studentRepo.findByRegisterNumber("71812423045").orElseThrow();
        String updateJson = """
                {
                  "firstName": "Renius Kumar",
                  "lastName": "",
                  "rollNumber": "24CS145",
                  "registerNumber": "718124230145",
                  "email": "renius45@example.com",
                  "collegeEmail": "renius45@sece.ac.in",
                  "phone": "9876501234",
                  "parentPhone1": "9876501235",
                  "residentType": "Day Scholar",
                  "semester": 3,
                  "department": { "name": "CSE" },
                  "course": { "name": "BTECH-CSE" },
                  "section": { "sectionName": "%s" }
                }
                """.formatted(secA.getSectionName());

        mockMvc.perform(put("/api/students/" + saved.getId())
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Renius Kumar"))
                .andExpect(jsonPath("$.rollNumber").value("24CS145"))
                .andExpect(jsonPath("$.registerNumber").value("718124230145"))
                .andExpect(jsonPath("$.name").value("Renius Kumar"));

        Student updated = studentRepo.findById(saved.getId()).orElseThrow();
        assertThat(updated.getRegisterNumber()).isEqualTo("718124230145");
        assertThat(updated.getUser().getUsername()).isEqualTo("718124230145");

        String stuJwt = jwtUtil.generateToken(
                userDetailsService.loadUserByUsername("718124230145"),
                "ROLE_STUDENT"
        );
        mockMvc.perform(get("/api/students/me")
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registerNumber").value("718124230145"))
                .andExpect(jsonPath("$.rollNumber").value("24CS145"))
                .andExpect(jsonPath("$.firstName").value("Renius Kumar"));
    }

    @Test
    void testCreateAndUpdateFacultyWithDesignationFacultyIdWithoutPersonalEmail() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        String createJson = """
                {
                  "employeeId": "FAC2026",
                  "firstName": "Dr. Karthick Raj",
                  "lastName": "",
                  "designation": "Assistant Professor",
                  "collegeEmail": "karthick.fac@sece.ac.in",
                  "phone1": "9876543210",
                  "phone2": "",
                  "subjectHandling": "Computer Networks",
                  "department": { "name": "CSE" }
                }
                """;

        mockMvc.perform(post("/api/teachers")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value("FAC2026"))
                .andExpect(jsonPath("$.firstName").value("Dr. Karthick Raj"))
                .andExpect(jsonPath("$.designation").value("Assistant Professor"))
                .andExpect(jsonPath("$.name").value("Dr. Karthick Raj"));

        Teacher saved = teacherRepo.findByEmployeeId("FAC2026").orElseThrow();
        assertThat(saved.getPersonalEmail()).isNullOrEmpty();
        assertThat(saved.getUser()).isNotNull();

        String updateJson = """
                {
                  "employeeId": "FAC2026A",
                  "firstName": "Dr. Karthick R",
                  "lastName": "",
                  "designation": "Associate Professor",
                  "collegeEmail": "karthick.fac@sece.ac.in",
                  "phone1": "9876543210",
                  "phone2": "9876500000",
                  "subjectHandling": "Computer Networks",
                  "department": { "name": "CSE" }
                }
                """;

        mockMvc.perform(put("/api/teachers/" + saved.getId())
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value("FAC2026A"))
                .andExpect(jsonPath("$.firstName").value("Dr. Karthick R"))
                .andExpect(jsonPath("$.designation").value("Associate Professor"))
                .andExpect(jsonPath("$.name").value("Dr. Karthick R"));

        String facultyJwt = jwtUtil.generateToken(
                userDetailsService.loadUserByUsername(saved.getUser().getUsername()),
                "ROLE_FACULTY"
        );
        mockMvc.perform(get("/api/teachers/me")
                        .header("Authorization", "Bearer " + facultyJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.designation").value("Associate Professor"))
                .andExpect(jsonPath("$.personalEmail").doesNotExist());
    }

    @Test
    void testAssignOneClassAdvisorAndTwoDistinctTutorsPerClass() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        Teacher adv = new Teacher("ADV1", "Advisor One", "", null, "adv1@sece.ac.in", "9800000001", "", "DBMS", secA.getCourse().getDepartment(), null);
        Teacher tut1 = new Teacher("TUT1", "Tutor One", "", null, "tut1@sece.ac.in", "9800000002", "", "OS", secA.getCourse().getDepartment(), null);
        Teacher tut2 = new Teacher("TUT2", "Tutor Two", "", null, "tut2@sece.ac.in", "9800000003", "", "CN", secA.getCourse().getDepartment(), null);
        adv = teacherRepo.save(adv);
        tut1 = teacherRepo.save(tut1);
        tut2 = teacherRepo.save(tut2);

        // Same faculty as Class Advisor and Tutor must be rejected
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionName\":\"" + secA.getSectionName() + "\",\"advisorId\":" + adv.getId() + ",\"tutor1Id\":" + adv.getId() + ",\"tutor2Id\":" + tut2.getId() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Class Advisor and Tutor")));

        // Same faculty as Tutor 1 and Tutor 2 must be rejected
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionName\":\"" + secA.getSectionName() + "\",\"advisorId\":" + adv.getId() + ",\"tutor1Id\":" + tut1.getId() + ",\"tutor2Id\":" + tut1.getId() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("different")));

        // Valid 1 Class Advisor + 2 Tutors succeeds
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionName\":\"" + secA.getSectionName() + "\",\"advisorId\":" + adv.getId() + ",\"tutor1Id\":" + tut1.getId() + ",\"tutor2Id\":" + tut2.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.advisorId").value(adv.getId()))
                .andExpect(jsonPath("$.tutorIds.length()").value(2));

        assertThat(teacherRepo.findById(adv.getId()).orElseThrow().getClassAdvisorFor()).isEqualTo(secA.getSectionName());
        assertThat(teacherRepo.findById(tut1.getId()).orElseThrow().getTutorFor()).isEqualTo(secA.getSectionName());
        assertThat(teacherRepo.findById(tut2.getId()).orElseThrow().getTutorFor()).isEqualTo(secA.getSectionName());

        // Existing Class Advisor cannot be assigned as Tutor for another class
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionName\":\"II CSE B\",\"advisorId\":" + tut2.getId() + ",\"tutor1Id\":" + adv.getId() + "}"))
                .andExpect(status().isBadRequest());

        // Delete Tutor role cleanly
        mockMvc.perform(delete("/api/teachers/" + tut1.getId() + "/tutor")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
        assertThat(teacherRepo.findById(tut1.getId()).orElseThrow().getTutorFor()).isEmpty();
    }

    @Test
    void testAdminApprovalWorkflowUnlocksFacultyLeaveAndKeepsPastHistoryInDb() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");

        LocalDate pastDate = LocalDate.now().minusDays(2);
        String leaveJson = String.format(
                "{\"teacherId\":%d,\"date\":\"%s\",\"reason\":\"Workshop Duty\"}",
                fac1.getId(), nextMonday);

        // Faculty submission enters PENDING status awaiting Admin approval
        mockMvc.perform(post("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(leaveJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("PENDING"));

        String subJson = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"%s\",\"day\":\"Monday\",\"periodIndex\":2,\"originalFaculty\":\"Mr. Kumar\",\"substituteFaculty\":\"Ms. Priya\",\"reason\":\"Workshop Duty\"}",
                nextMonday, secA.getSectionName());
        mockMvc.perform(post("/api/operations/substitutions")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(subJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("PENDING"));

        Long leaveId = facultyLeaveRepo.findByDate(nextMonday).get(0).getId();
        Long subId = substitutionRepo.findByDateAndSectionName(nextMonday, secA.getSectionName()).get(0).getId();

        String approveBody = String.format(
                "{\"staffName\":\"Mr. Kumar\",\"dates\":[\"%s\"],\"leaveIds\":[%d],\"substitutionIds\":[%d],\"remarks\":\"Approved by HOD/Admin\"}",
                nextMonday, leaveId, subId);

        // Non-admin faculty cannot approve leave
        mockMvc.perform(post("/api/faculty-leaves/approve")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody))
                .andExpect(status().isForbidden());

        // Admin approves -> records transition to APPROVED and leave_approved notification is saved for Mr. Kumar
        mockMvc.perform(post("/api/faculty-leaves/approve")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"));

        assertThat(facultyLeaveRepo.findById(leaveId).orElseThrow().getApprovalStatus()).isEqualTo("APPROVED");
        assertThat(substitutionRepo.findById(subId).orElseThrow().getApprovalStatus()).isEqualTo("APPROVED");
        assertThat(periodNotificationRepo.findAll()).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("leave_approved");
            assertThat(n.getOriginalFaculty()).isEqualTo("Mr. Kumar");
            assertThat(n.getDate()).isEqualTo(nextMonday);
        });
        assertThat(periodNotificationRepo.findAll()).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("sub_approved");
            assertThat(n.getStaff()).isEqualTo("Ms. Priya");
            assertThat(n.getDate()).isEqualTo(nextMonday);
        });

        // Past-date substitution record remains stored permanently in DB and returned by /api/operations/substitutions
        Substitution pastSub = new Substitution();
        pastSub.setDate(pastDate);
        pastSub.setSectionName(secA.getSectionName());
        pastSub.setDay("Monday");
        pastSub.setPeriodIndex(1);
        pastSub.setOriginalFaculty("Mr. Kumar");
        pastSub.setSubstituteFaculty("Ms. Priya");
        pastSub.setReason("Earlier Leave");
        pastSub.setApprovalStatus("APPROVED");
        pastSub = substitutionRepo.save(pastSub);

        Long savedPastId = pastSub.getId();
        mockMvc.perform(get("/api/operations/substitutions")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + savedPastId + ")].date").value(pastDate.toString()));

        // Cancelling a leave MUST cascade-delete its substitutions, coverage requests, and leave/sub/approval notifications
        PeriodNotification subNotif = new PeriodNotification();
        subNotif.setDate(nextMonday);
        subNotif.setDay("Monday");
        subNotif.setPeriodIndex(3);
        subNotif.setSectionName(secA.getSectionName());
        subNotif.setOriginalFaculty("Mr. Kumar");
        subNotif.setStaff("Ms. Priya");
        subNotif.setReason("Workshop Duty");
        subNotif.setSource("substitution");
        periodNotificationRepo.save(subNotif);

        com.smarttimetable.faculty.entity.CoverageRequest covReq = new com.smarttimetable.faculty.entity.CoverageRequest();
        covReq.setDate(nextMonday);
        covReq.setSectionName(secA.getSectionName());
        covReq.setDay("Monday");
        covReq.setPeriodIndex(2);
        covReq.setAbsentStaff("Mr. Kumar");
        covReq.setStatus("ACCEPTED");
        covReq.setRequestedBy("Ms. Priya");
        coverageRequestRepo.save(covReq);

        mockMvc.perform(delete("/api/faculty-leaves/" + leaveId)
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isNoContent());

        assertThat(facultyLeaveRepo.findByDate(nextMonday)).isEmpty();
        assertThat(substitutionRepo.findByDateAndSectionName(nextMonday, secA.getSectionName())).isEmpty();
        assertThat(coverageRequestRepo.findAll()).noneMatch(r ->
                nextMonday.equals(r.getDate()) && "Mr. Kumar".equals(r.getAbsentStaff()));
        assertThat(periodNotificationRepo.findAll()).noneMatch(n ->
                nextMonday.equals(n.getDate()) && "Mr. Kumar".equals(n.getOriginalFaculty()));
    }

    @Test
    void testAdminClearCoverageHistoryByFacultyDateRangeAndSelectAll() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");

        LocalDate d1 = nextMonday.minusDays(5);
        LocalDate d2 = nextMonday.minusDays(2);
        LocalDate d3 = nextMonday;

        Substitution s1 = new Substitution();
        s1.setDate(d1);
        s1.setSectionName(secA.getSectionName());
        s1.setDay("Wednesday");
        s1.setPeriodIndex(1);
        s1.setOriginalFaculty("Mr. Kumar");
        s1.setSubstituteFaculty("Ms. Priya");
        s1.setApprovalStatus("APPROVED");
        substitutionRepo.save(s1);

        Substitution s2 = new Substitution();
        s2.setDate(d2);
        s2.setSectionName(secA.getSectionName());
        s2.setDay("Saturday");
        s2.setPeriodIndex(2);
        s2.setOriginalFaculty("Ms. Priya");
        s2.setSubstituteFaculty("Mr. Kumar");
        s2.setApprovalStatus("APPROVED");
        substitutionRepo.save(s2);

        Substitution s3 = new Substitution();
        s3.setDate(d3);
        s3.setSectionName(secA.getSectionName());
        s3.setDay("Monday");
        s3.setPeriodIndex(4);
        s3.setOriginalFaculty("Mr. Rajesh");
        s3.setSubstituteFaculty("Dr. Kavitha");
        s3.setApprovalStatus("APPROVED");
        substitutionRepo.save(s3);

        // Faculty cannot clear history
        mockMvc.perform(post("/api/operations/substitutions/clear-history")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"ALL\"}"))
                .andExpect(status().isForbidden());

        // Admin clears ONLY Mr. Kumar (fac1) within [d1 .. d1] -> deletes s1 only, keeps s2 & s3
        String facDatePayload = String.format(
                "{\"scope\":\"FACULTY\",\"teacherId\":%d,\"facultyName\":\"Mr. Kumar\",\"roleScope\":\"ALL\",\"fromDate\":\"%s\",\"toDate\":\"%s\"}",
                fac1.getId(), d1, d1);
        mockMvc.perform(post("/api/operations/substitutions/clear-history")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(facDatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedSubstitutions").value(1));

        assertThat(substitutionRepo.findAll()).hasSize(2);

        // Admin selects All Faculty History with blank dates for fresh DB deployment -> clears remaining rows
        mockMvc.perform(post("/api/operations/substitutions/clear-history")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"ALL\",\"clearFacultyLeaves\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedSubstitutions").value(2));

        assertThat(substitutionRepo.findAll()).isEmpty();
    }

    @Test
    void testAdminCanApproveOrDeclineSingleRequestedCoveragePeriod() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");

        com.smarttimetable.faculty.entity.CoverageRequest covReq = new com.smarttimetable.faculty.entity.CoverageRequest();
        covReq.setDate(nextMonday);
        covReq.setSectionName(secA.getSectionName());
        covReq.setDay("Monday");
        covReq.setPeriodIndex(0);
        covReq.setSubjectName("Java Programming");
        covReq.setVenueName("IT 101");
        covReq.setAbsentStaff("Mr. Kumar");
        covReq.setReason("Personal work");
        covReq.setStatus("REQUESTED");
        covReq.setRequestedBy("Ms. Priya");
        covReq = coverageRequestRepo.save(covReq);

        // Non-admin cannot approve or reject coverage period directly
        mockMvc.perform(post("/api/operations/coverage/" + covReq.getId() + "/approve")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // Admin declines -> reopens to OPEN and saves sub_rejected for Ms. Priya
        mockMvc.perform(post("/api/operations/coverage/" + covReq.getId() + "/reject")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"Busy slot\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("REJECTED"))
                .andExpect(jsonPath("$.coverage.status").value("OPEN"));

        assertThat(periodNotificationRepo.findAll()).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("sub_rejected");
            assertThat(n.getStaff()).isEqualTo("Ms. Priya");
        });

        // Requested again -> Admin approves that single period -> APPROVED Substitution + leave_approved + sub_approved
        covReq.setStatus("REQUESTED");
        covReq.setRequestedBy("Ms. Priya");
        coverageRequestRepo.save(covReq);

        mockMvc.perform(post("/api/operations/coverage/" + covReq.getId() + "/approve")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"Approved for Period 1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.substitution.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.substitution.substituteFaculty").value("Ms. Priya"))
                .andExpect(jsonPath("$.substitution.subjectName").value("Java Programming"))
                .andExpect(jsonPath("$.substitution.venueName").value("IT 101"));

        assertThat(coverageRequestRepo.findById(covReq.getId()).orElseThrow().getStatus()).isEqualTo("ACCEPTED");
        assertThat(substitutionRepo.findAll()).anySatisfy(substitution -> {
            assertThat(substitution.getSubjectName()).isEqualTo("Java Programming");
            assertThat(substitution.getVenueName()).isEqualTo("IT 101");
        });
        assertThat(periodNotificationRepo.findAll()).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("leave_approved");
            assertThat(n.getOriginalFaculty()).isEqualTo("Mr. Kumar");
        });
        assertThat(periodNotificationRepo.findAll()).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("sub_approved");
            assertThat(n.getStaff()).isEqualTo("Ms. Priya");
        });
    }

    @Test
    void testAdminApprovingOneFacultyDismissesCompetingCoverageRequestsAutomatically() throws Exception {
        String fac2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac2_zz"), "ROLE_FACULTY");
        User fac3User = userRepo.save(new User("test_fac3_zz", passwordEncoder.encode("pass123"), Role.ROLE_FACULTY, "fac3_zz@test.edu", true));
        Teacher fac3 = new Teacher();
        fac3.setEmployeeId("EMPZZ3");
        fac3.setFirstName("Kavitha");
        fac3.setLastName("R");
        fac3.setDisplayName("Dr. Kavitha");
        fac3.setPersonalEmail("fac3_zz@personal.test");
        fac3.setCollegeEmail("fac3_zz@college.test");
        fac3.setPhone1("+91 98765 43211");
        fac3.setDepartment(fac2.getDepartment());
        fac3.setUser(fac3User);
        teacherRepo.save(fac3);
        String fac3Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac3_zz"), "ROLE_FACULTY");
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");

        String req1Body = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"%s\",\"day\":\"Monday\",\"periodIndex\":0,"
                        + "\"subjectName\":\"Java Programming\",\"venueName\":\"IT 101\","
                        + "\"absentStaff\":\"Mr. Kumar\",\"reason\":\"Personal work\","
                        + "\"status\":\"REQUESTED\",\"requestedBy\":\"Ms. Priya\"}",
                nextMonday, secA.getSectionName());
        String req2Body = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"%s\",\"day\":\"Monday\",\"periodIndex\":0,"
                        + "\"subjectName\":\"Java Programming\",\"venueName\":\"IT 101\","
                        + "\"absentStaff\":\"Mr. Kumar\",\"reason\":\"Personal work\","
                        + "\"status\":\"REQUESTED\",\"requestedBy\":\"Dr. Kavitha\"}",
                nextMonday, secA.getSectionName());

        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String resp1 = mockMvc.perform(post("/api/operations/coverage")
                        .header("Authorization", "Bearer " + fac2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(req1Body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long cov1Id = mapper.readTree(resp1).get("id").asLong();

        String resp2 = mockMvc.perform(post("/api/operations/coverage")
                        .header("Authorization", "Bearer " + fac3Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(req2Body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long cov2Id = mapper.readTree(resp2).get("id").asLong();

        assertThat(cov2Id).isNotEqualTo(cov1Id);
        assertThat(coverageRequestRepo.findAll()).hasSize(2);

        // Pre-seed an earlier leave_approved alert for Mr. Kumar on nextMonday to verify old form notice gets deleted on update
        PeriodNotification staleFormNotif = new PeriodNotification();
        staleFormNotif.setDate(nextMonday);
        staleFormNotif.setDay("Monday");
        staleFormNotif.setPeriodIndex(0);
        staleFormNotif.setSectionName("");
        staleFormNotif.setOriginalFaculty("Mr. Kumar");
        staleFormNotif.setStaff("Mr. Kumar");
        staleFormNotif.setReason("Your leave (" + nextMonday + ") is approved by Admin.");
        staleFormNotif.setSource("leave_approved");
        periodNotificationRepo.save(staleFormNotif);

        // Admin approves Ms. Priya -> Dr. Kavitha's competing request is automatically dismissed & old form notice is replaced
        mockMvc.perform(post("/api/operations/coverage/" + cov1Id + "/approve")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"Approved Priya\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.dismissedCompetingCount").value(1))
                .andExpect(jsonPath("$.substitution.substituteFaculty").value("Ms. Priya"));

        assertThat(coverageRequestRepo.findById(cov1Id).orElseThrow().getStatus()).isEqualTo("ACCEPTED");
        assertThat(coverageRequestRepo.findById(cov2Id)).isEmpty();
        assertThat(substitutionRepo.findAll()).hasSize(1);
        List<PeriodNotification> kumarFormNotifs = periodNotificationRepo.findAll().stream()
                .filter(n -> "leave_approved".equals(n.getSource())
                        && "Mr. Kumar".equals(n.getOriginalFaculty())
                        && nextMonday.equals(n.getDate()))
                .toList();
        assertThat(kumarFormNotifs).hasSize(1);
        assertThat(kumarFormNotifs.get(0).getReason()).contains("has been updated").contains("Ms. Priya");
        assertThat(periodNotificationRepo.findAll()).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("sub_rejected");
            assertThat(n.getStaff()).isEqualTo("Dr. Kavitha");
            assertThat(n.getReason()).contains("Ms. Priya");
        });

        // Further REQUESTED attempts for this already-approved period return 409 Conflict
        String lateBody = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"%s\",\"day\":\"Monday\",\"periodIndex\":0,"
                        + "\"subjectName\":\"Java Programming\",\"venueName\":\"IT 101\","
                        + "\"absentStaff\":\"Mr. Kumar\",\"reason\":\"Personal work\","
                        + "\"status\":\"REQUESTED\",\"requestedBy\":\"Dr. Kavitha\"}",
                nextMonday, secA.getSectionName());
        mockMvc.perform(post("/api/operations/coverage")
                        .header("Authorization", "Bearer " + fac3Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lateBody))
                .andExpect(status().isConflict());
    }

    @Test
    void testTeacherProfileExposesTutorForAlongWithClassAdvisorFor() throws Exception {
        fac2.setTutorFor(secA.getSectionName());
        teacherRepo.save(fac2);
        String fac2Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac2_zz"), "ROLE_FACULTY");

        mockMvc.perform(get("/api/teachers/me")
                        .header("Authorization", "Bearer " + fac2Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tutorFor").value(secA.getSectionName()));
    }

    @Test
    void testFacultyCannotCancelLeaveOnceScheduledPeriodHasEnded() throws Exception {
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");

        com.smarttimetable.faculty.entity.FacultyLeave pastLeave = new com.smarttimetable.faculty.entity.FacultyLeave();
        pastLeave.setTeacher(fac1);
        pastLeave.setDate(java.time.LocalDate.now().minusDays(1));
        pastLeave.setReason("Earlier absence");
        pastLeave.setCreatedBy("test_fac1_zz");
        pastLeave.setCreatedAt(java.time.LocalDateTime.now().minusDays(1));
        pastLeave.setApprovalStatus("APPROVED");
        pastLeave = facultyLeaveRepo.save(pastLeave);

        mockMvc.perform(delete("/api/faculty-leaves/" + pastLeave.getId())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isConflict());

        // Future leave (nextMonday) can still be cancelled normally before its period ends
        com.smarttimetable.faculty.entity.FacultyLeave futureLeave = new com.smarttimetable.faculty.entity.FacultyLeave();
        futureLeave.setTeacher(fac1);
        futureLeave.setDate(nextMonday);
        futureLeave.setReason("Future leave");
        futureLeave.setCreatedBy("test_fac1_zz");
        futureLeave.setCreatedAt(java.time.LocalDateTime.now());
        futureLeave.setApprovalStatus("PENDING");
        futureLeave = facultyLeaveRepo.save(futureLeave);

        mockMvc.perform(delete("/api/faculty-leaves/" + futureLeave.getId())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isNoContent());
    }

    @Test
    void testAdminAcademicCalendarUploadRoleEnforcementAndHolidayRules() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_admin_zz"), "ROLE_ADMIN");
        String fac1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_fac1_zz"), "ROLE_FACULTY");
        String stu1Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("test_stu1_zz"), "ROLE_STUDENT");

        org.springframework.mock.web.MockMultipartFile samplePdf = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "SECE_Even_Sem_Calendar.pdf",
                "application/pdf",
                "%PDF-1.4\nSECE Academic Calendar 2026-2027 EVEN Semester\n%%EOF".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        String holidaysJson = "["
                + "{\"date\":\"2026-12-25\",\"endDate\":\"2027-01-03\",\"label\":\"Winter Vacation\",\"type\":\"HOLIDAY\"},"
                + "{\"date\":\"2026-10-20\",\"endDate\":\"2026-10-21\",\"label\":\"Pooja Holiday\",\"type\":\"HOLIDAY\"},"
                + "{\"date\":\"2026-12-19\",\"endDate\":\"2026-12-19\",\"label\":\"Compensated Saturday\",\"type\":\"WORKING\"}"
                + "]";

        // Faculty & Student cannot upload Academic Calendar
        mockMvc.perform(multipart("/api/academic-calendar")
                        .file(samplePdf)
                        .param("title", "2026-2027 EVEN Sem")
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/academic-calendar")
                        .file(samplePdf)
                        .param("title", "2026-2027 EVEN Sem")
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isForbidden());

        // Admin uploads EVEN semester calendar
        String uploadResp = mockMvc.perform(multipart("/api/academic-calendar")
                        .file(samplePdf)
                        .param("title", "Academic Calendar 2026-2027 (EVEN Semester)")
                        .param("academicYear", "2026-2027")
                        .param("semesterType", "EVEN")
                        .param("startDate", "2026-12-01")
                        .param("endDate", "2027-04-30")
                        .param("firstThirdSatHoliday", "true")
                        .param("allSaturdaysHoliday", "false")
                        .param("sundayHoliday", "true")
                        .param("holidaysJson", holidaysJson)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Academic Calendar 2026-2027 (EVEN Semester)"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.hasFile").value(true))
                .andReturn().getResponse().getContentAsString();

        long calId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(uploadResp).get("id").asLong();

        // Both Faculty & Student can view active calendar and preview/download file
        mockMvc.perform(get("/api/academic-calendar/active").header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(calId));
        mockMvc.perform(get("/api/academic-calendar/active").header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(calId));
        mockMvc.perform(get("/api/academic-calendar/" + calId + "/file").header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"));

        // Verify backend working-day evaluation excludes Sunday, 1st Sat, Vacation range, & outside semester dates
        com.smarttimetable.admin.entity.AcademicCalendar activeCal = academicCalendarService.getActiveCalendar().orElseThrow();
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2026, 12, 4))).isTrue();
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2026, 12, 5))).isFalse(); // 1st Sat
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2026, 12, 6))).isFalse(); // Sunday
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2026, 12, 12))).isTrue(); // 2nd Sat
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2026, 12, 19))).isTrue(); // Compensated 3rd Sat
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2026, 12, 28))).isFalse(); // Winter Vacation
        assertThat(academicCalendarService.isWorkingDay(activeCal, java.time.LocalDate.of(2027, 5, 10))).isFalse(); // Outside EVEN Sem

        // Marking unavailable / leave on holiday (Winter Vacation 2026-12-28 or Sunday 2026-12-06) must be blocked
        mockMvc.perform(post("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"teacherId\":%d,\"date\":\"2026-12-28\",\"reason\":\"Holiday Test\"}", fac1.getId())))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/faculty-leaves/batch")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"teacherId\":%d,\"fromDate\":\"2026-12-27\",\"toDate\":\"2026-12-28\",\"reason\":\"Vacation\"}", fac1.getId())))
                .andExpect(status().isBadRequest());

        // Faculty cannot apply for leave on past finished dates (single-day or batch)
        String pastDateStr = java.time.LocalDate.now().minusDays(1).toString();
        mockMvc.perform(post("/api/faculty-leaves")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"teacherId\":%d,\"date\":\"%s\",\"reason\":\"Past Test\"}", fac1.getId(), pastDateStr)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/faculty-leaves/batch")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"teacherId\":%d,\"fromDate\":\"%s\",\"toDate\":\"%s\",\"reason\":\"Past Batch\"}",
                                fac1.getId(), pastDateStr, java.time.LocalDate.now().plusDays(1))))
                .andExpect(status().isBadRequest());

        // Multi-day batch spanning working + holiday skips holiday cleanly and saves only working day (2027-01-15 Fri; 2027-01-16 3rd Sat; 2027-01-17 Sun)
        mockMvc.perform(post("/api/faculty-leaves/batch")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"teacherId\":%d,\"fromDate\":\"2027-01-15\",\"toDate\":\"2027-01-17\",\"reason\":\"Personal Work\"}", fac1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        // Faculty cannot delete or mutate calendar
        mockMvc.perform(delete("/api/academic-calendar/" + calId).header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isForbidden());
    }

    @Test
    void testFacultyAutoCredentialsLifecycleAndCurrentSemPeriodAssignment() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

        // 1. Admin adds a new faculty member in Faculty Details (even without optional collegeEmail)
        String createPayload = """
                {
                  "employeeId": "FAC_NIV_901",
                  "firstName": "Dr. Niveditha R",
                  "lastName": "",
                  "designation": "Assistant Professor",
                  "subjectHandling": "CN, OS",
                  "department": { "code": "CSE" }
                }
                """;
        String createdJson = mockMvc.perform(post("/api/teachers")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").isNotEmpty())
                .andExpect(jsonPath("$.user.rawPassword").value("password123"))
                .andReturn().getResponse().getContentAsString();

        var createdNode = mapper.readTree(createdJson);
        long teacherId = createdNode.get("id").asLong();
        String username = createdNode.get("user").get("username").asText();

        // 2. Verify credentials appear in /api/admin/credentials and work for /api/auth/login
        mockMvc.perform(get("/api/admin/credentials?role=ROLE_FACULTY")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.username == '" + username + "')].rawPassword").value(org.hamcrest.Matchers.hasItem("password123")));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        // 3. Assign Student TT (Sem 3 then update to current Sem 4) -> periods auto-assigned to faculty for Sem 4
        String sem3Assign = """
                {
                  "department": "CSE",
                  "year": "II",
                  "semester": 3,
                  "sectionCode": "Z",
                  "sectionName": "II CSE Z",
                  "grid": {
                    "Monday": { "P1": "OS, Dr. Niveditha R, SF 04" }
                  }
                }
                """;
        mockMvc.perform(post("/api/timetable/assign-class")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sem3Assign))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(3));

        String sem4Assign = """
                {
                  "department": "CSE",
                  "year": "II",
                  "semester": 4,
                  "sectionCode": "Z",
                  "sectionName": "II CSE Z",
                  "grid": {
                    "Tuesday": { "P2": "CN, Dr. Niveditha R, SF 05" },
                    "Wednesday": { "P1": "EVS, Mr. Pranav K, SF 05" }
                  }
                }
                """;
        mockMvc.perform(post("/api/timetable/assign-class")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sem4Assign))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(4));

        // Verify current-semester period (Tuesday P2) is assigned and old-semester Monday P1 is cleared
        mockMvc.perform(get("/api/operations/faculty-timetables/" + username)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("CN, II CSE Z, SF 05")))
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("OS, II CSE Z, SF 04"))));

        // Verify TT-extracted new faculty "Mr. Pranav K" also got auto-generated User credentials and Sem 4 periods
        Teacher pranav = teacherRepo.findAll().stream()
                .filter(t -> t.getDisplayName() != null && t.getDisplayName().contains("Pranav"))
                .findFirst().orElseThrow();
        assertThat(pranav.getUser()).isNotNull();
        String pranavUname = pranav.getUser().getUsername();
        assertThat(pranav.getUser().getRawPassword()).isEqualTo("password123");
        mockMvc.perform(get("/api/operations/faculty-timetables/" + pranavUname)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataJson").value(org.hamcrest.Matchers.containsString("EVS, II CSE Z, SF 05")));

        // 4. Delete both newly created faculty -> User credentials & Teacher records are removed cleanly
        mockMvc.perform(delete("/api/teachers/" + teacherId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/teachers/" + pranav.getId())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        assertThat(teacherRepo.findById(teacherId)).isEmpty();
        assertThat(userRepo.findByUsernameIgnoreCase(username)).isEmpty();
        assertThat(userRepo.findByUsernameIgnoreCase(pranavUname)).isEmpty();
        mockMvc.perform(get("/api/admin/credentials?role=ROLE_FACULTY")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.username == '" + username + "')]").isEmpty());
    }

    @Test
    void testClassAdvisorTutorUniquenessAndSemesterCarryover() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // Assign fac1 as Class Advisor and fac2 as Class Tutor for secA ("II ZZC A") in Sem 3
        String assignMentorPayload = String.format(
                "{\"sectionName\":\"%s\",\"advisorId\":%d,\"tutor1Id\":%d}",
                secA.getSectionName(), fac1.getId(), fac2.getId());
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignMentorPayload))
                .andExpect(status().isOk());

        // Attempting to assign fac1 as Class Advisor OR Tutor for ANOTHER section (secB) must fail (400 Bad Request)
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"sectionName\":\"%s\",\"advisorId\":%d}", secB.getSectionName(), fac1.getId())))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/teachers/" + fac1.getId() + "/class-advisor")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"sectionName\":\"%s\"}", secB.getSectionName())))
                .andExpect(status().isBadRequest());

        // Attempting to assign fac1 as Tutor for another section must also fail (400 Bad Request)
        mockMvc.perform(put("/api/teachers/class-mentors")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"sectionName\":\"%s\",\"advisorId\":%d,\"tutor1Id\":%d}", secB.getSectionName(), fac2.getId(), fac1.getId())))
                .andExpect(status().isBadRequest());

        // Assign a new Semester 4 timetable for secA without passing advisor -> existing Class Advisor & Tutor stay unchanged
        String nextSemSavePayload = String.format(
                "{\"section\":\"%s\",\"semester\":4,\"grid\":{\"Monday\":{\"P1\":\"DAA, Dr. A. Tester, SF 04\"}}}",
                secA.getSectionName());
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nextSemSavePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(4));

        Teacher reloadedAdv = teacherRepo.findById(fac1.getId()).orElseThrow();
        Teacher reloadedTut = teacherRepo.findById(fac2.getId()).orElseThrow();
        assertThat(reloadedAdv.getClassAdvisorFor()).isEqualTo(secA.getSectionName());
        assertThat(reloadedTut.getTutorFor()).isEqualTo(secA.getSectionName());
    }

    @Test
    void testTimetableFacultyDeduplicationAndExistingDbNotice() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        long initialTeacherCount = teacherRepo.count();

        // 1. Direct creation of a duplicate faculty name via POST /api/teachers is rejected cleanly
        String dupCreateJson = """
                {
                  "employeeId": "FAC_DUP_999",
                  "firstName": "Kumar",
                  "lastName": "R",
                  "displayName": "Mr. Kumar",
                  "collegeEmail": "dup.kumar@sece.ac.in",
                  "department": { "code": "ZZC" }
                }
                """;
        mockMvc.perform(post("/api/teachers")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dupCreateJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("already stored in DB")));

        // 2. Saving a timetable containing an existing DB faculty ("Mr. Kumar") AND a new faculty ("Dr.K.Meenakshi")
        // creates only the new faculty, prevents duplicate creation of existing faculty, and reports both cleanly
        String payload = String.format("""
                {
                  "section": "%s",
                  "semester": 4,
                  "grid": {
                    "Monday": { "P1": "DAA, Mr. Kumar, SF 04", "P2": "AI, Dr.K.Meenakshi, SF 05" }
                  },
                  "courseCatalog": [
                    { "shortName": "DAA", "subjectCode": "CS401", "courseTitle": "Algorithms", "faculty": "Mr. Kumar", "venue": "SF 04" },
                    { "shortName": "AI", "subjectCode": "CS402", "courseTitle": "Artificial Intelligence", "faculty": "Dr.K.Meenakshi", "venue": "SF 05" }
                  ]
                }
                """, secA.getSectionName());

        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newlyCreatedFaculty[0]").value("Dr.K.Meenakshi"))
                .andExpect(jsonPath("$.alreadyInDbFaculty[0]").value("Mr. Kumar"))
                .andExpect(jsonPath("$.facultySyncNotice").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("Added new faculty"),
                        org.hamcrest.Matchers.containsString("Already stored in DB"))));

        assertThat(teacherRepo.count()).isEqualTo(initialTeacherCount + 1);

        // 3. Startup/hygiene deduplication removes any pre-existing duplicate teacher rows matching same canonical name
        Teacher strayDup = new Teacher();
        strayDup.setEmployeeId("FAC_STRAY_KUMAR");
        strayDup.setFirstName("Kumar");
        strayDup.setLastName("R");
        strayDup.setDisplayName("R Kumar");
        strayDup.setCollegeEmail("stray.kumar@sece.ac.in");
        strayDup.setDepartment(fac1.getDepartment());
        teacherRepo.save(strayDup);

        Map<String, Object> cleanupSummary = teacherService.purgeMisplacedStudentTeachers();
        assertThat(((Number) cleanupSummary.get("removedDuplicateTeachers")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(teacherRepo.count()).isEqualTo(initialTeacherCount + 1);
    }

    @Test
    void testPdfDynamicColumnsAndBreakClassificationForSem3AndFutureLayouts() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        // Build a synthetic PDF mimicking Sem 3 layout: Batch 2024 - 2028 / Academic Year 2025 - 2026 directly above grid,
        // P1, P2, Tea Break (time-only header 10.40 am to 11.00 am), P3, P4, Lunch Break (1.00 pm to 01.40 pm), P5, P6, P7
        byte[] sem3PdfBytes;
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4);
            doc.addPage(page);
            org.apache.pdfbox.pdmodel.font.PDType1Font fontBold = org.apache.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD;
            org.apache.pdfbox.pdmodel.font.PDType1Font fontReg = org.apache.pdfbox.pdmodel.font.PDType1Font.HELVETICA;

            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                // Batch / Academic Year text above top table border (~55pt above firstRowTopY)
                cs.beginText();
                cs.setFont(fontBold, 9);
                cs.newLineAtOffset(120, 742);
                cs.showText("Batch : 2024 - 2028 :: II Year / III Semester [Academic Year: 2025 - 2026]");
                cs.endText();

                float[] xs = {40, 100, 152, 204, 240, 292, 344, 380, 432, 484, 536};
                float hdrTop = 720f;
                float firstRowTop = 682f;
                float rowH = 22f;
                String[] days = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
                float lastRowBot = firstRowTop - days.length * rowH;

                // Horizontal lines
                for (float y : new float[]{hdrTop, firstRowTop}) {
                    cs.moveTo(xs[0], y);
                    cs.lineTo(xs[xs.length - 1], y);
                }
                for (int r = 1; r <= days.length; r++) {
                    float y = firstRowTop - r * rowH;
                    cs.moveTo(xs[0], y);
                    cs.lineTo(xs[xs.length - 1], y);
                }
                // Vertical lines spanning header + body
                for (float x : xs) {
                    cs.moveTo(x, hdrTop);
                    cs.lineTo(x, lastRowBot);
                }
                cs.stroke();

                String[] hTitles = {"Day Order", "1", "2", "10.40 am", "3", "4", "1.00 pm", "5", "6", "7"};
                String[] hTimes = {"", "08.40 - 09.40", "09.40 - 10.40", "to 11.00", "11.00 - 12.00", "12.00 - 01.00", "to 01.40", "01.40 - 02.30", "02.30 - 03.20", "03.20 - 04.10"};
                for (int c = 0; c < hTitles.length; c++) {
                    cs.beginText();
                    cs.setFont(fontBold, 7);
                    cs.newLineAtOffset(xs[c] + 3, hdrTop - 13);
                    cs.showText(hTitles[c]);
                    cs.endText();
                    if (!hTimes[c].isEmpty()) {
                        cs.beginText();
                        cs.setFont(fontReg, 6.5f);
                        cs.newLineAtOffset(xs[c] + 3, hdrTop - 27);
                        cs.showText(hTimes[c]);
                        cs.endText();
                    }
                }

                String[][] rows = {
                    {"DM", "DAA", "DBMS", "SE", "JAVA", "AIML", "TWM"},
                    {"JAVA", "DM", "ALT", "DAA", "SE", "SS", "DBMS"},
                    {"SE", "AIML", "DM", "DBMS", "JAVA", "DAA", "LIB"},
                    {"DAA", "JAVA", "SE", "AIML", "DM", "DBMS", "UHV"},
                    {"AIML", "SE", "JAVA", "DM", "DBMS", "DAA", "COE"},
                    {"DBMS", "UHV", "COE", "SE", "ALT", "JAVA", "DAA"}
                };
                int[] periodXs = {1, 2, 4, 5, 7, 8, 9};
                for (int r = 0; r < days.length; r++) {
                    float ty = firstRowTop - r * rowH - 13;
                    cs.beginText();
                    cs.setFont(fontBold, 8);
                    cs.newLineAtOffset(xs[0] + 6, ty);
                    cs.showText(days[r]);
                    cs.endText();
                    for (int p = 0; p < 7; p++) {
                        cs.beginText();
                        cs.setFont(fontReg, 8);
                        cs.newLineAtOffset(xs[periodXs[p]] + 6, ty);
                        cs.showText(rows[r][p]);
                        cs.endText();
                    }
                }
            }
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            doc.save(baos);
            sem3PdfBytes = baos.toByteArray();
        }

        org.springframework.mock.web.MockMultipartFile pdfFile = new org.springframework.mock.web.MockMultipartFile(
                "file", "II_CSE_C_SEM3.pdf", "application/pdf", sem3PdfBytes);

        String respJson = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/timetable/upload-image")
                        .file(pdfFile)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionMode").value("PDF_TEXT"))
                .andReturn().getResponse().getContentAsString();

        var root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(respJson);
        var cols = root.get("columns");
        assertThat(cols).hasSize(9);
        List<String> keys = new java.util.ArrayList<>();
        List<String> labels = new java.util.ArrayList<>();
        cols.forEach(c -> {
            keys.add(c.get("key").asText());
            labels.add(c.get("label").asText());
        });
        assertThat(keys).containsExactly("P1", "P2", "TEA", "P3", "P4", "LUNCH", "P5", "P6", "P7");
        assertThat(labels).containsExactly("Period 1", "Period 2", "Tea Break", "Period 3", "Period 4", "Lunch Break", "Period 5", "Period 6", "Period 7");
        assertThat(root.get("headers").get("TEA").asText()).isEqualTo("10.40 - 11.00");
        assertThat(root.get("headers").get("LUNCH").asText()).isEqualTo("01.00 - 01.40");
        assertThat(respJson).doesNotContain("20.24").doesNotContain("20.25");
    }

    private String jwtFor(User u) {
        return jwtUtil.generateToken(userDetailsService.loadUserByUsername(u.getUsername()), u.getRole().name());
    }

    @Test
    void periodInterchangeLifecycleEnforcesTargetAuthorizationAndSwapsBothPeriods() throws Exception {
        TimeSlot p2 = slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 2)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(2, "09:40", "10:40")));
        TimeSlot p5 = slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 5)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(5, "01:40", "02:30")));

        TimetableEntry tueP2 = new TimetableEntry();
        tueP2.setSection(secA);
        tueP2.setDay("Tuesday");
        tueP2.setTimeSlot(p2);
        tueP2.setSubject(subjJava);
        tueP2.setTeacher(fac1);
        tueP2.setAssignedFaculty("Mr. Kumar");
        tueP2.setAssignedVenue("ZZ-101");
        tueP2.setSemester(3);
        timetableRepo.save(tueP2);

        TimetableEntry tueP5 = new TimetableEntry();
        tueP5.setSection(secA);
        tueP5.setDay("Tuesday");
        tueP5.setTimeSlot(p5);
        tueP5.setSubject(subjDbms);
        tueP5.setTeacher(fac2);
        tueP5.setAssignedFaculty("Ms. Priya");
        tueP5.setAssignedVenue("ZZ-204");
        tueP5.setSemester(3);
        timetableRepo.save(tueP5);

        User fac3User = userRepo.save(new User("test_fac3_zz", passwordEncoder.encode("pass123"), Role.ROLE_FACULTY, "fac3_zz@test.edu", true));
        Teacher fac3 = new Teacher();
        fac3.setEmployeeId("EMPZZ3");
        fac3.setFirstName("Arvind");
        fac3.setLastName("V");
        fac3.setDisplayName("Mr. Arvind");
        fac3.setPersonalEmail("fac3_zz@personal.test");
        fac3.setCollegeEmail("fac3_zz@college.test");
        fac3.setDepartment(secA.getCourse().getDepartment());
        fac3.setUser(fac3User);
        teacherRepo.save(fac3);

        LocalDate nextTuesday = nextMonday.plusDays(1);
        String fac1Jwt = jwtFor(fac1User);
        String fac2Jwt = jwtFor(fac2User);
        String fac3Jwt = jwtFor(fac3User);
        String stu1Jwt = jwtFor(stu1User);

        // 1. Day slots lookup returns fac1's P2 and peer fac2's P5 in II ZZC A
        mockMvc.perform(get("/api/operations/interchange/day-slots")
                        .param("date", nextTuesday.toString())
                        .header("Authorization", "Bearer " + fac1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mySlots[0].sectionName").value("II ZZC A"))
                .andExpect(jsonPath("$.mySlots[0].periodIndex").value(1))
                .andExpect(jsonPath("$.peerSlotsBySection['II ZZC A'][0].periodIndex").value(4))
                .andExpect(jsonPath("$.peerSlotsBySection['II ZZC A'][0].facultyName").value("Ms. Priya"));

        // 2. Reject past date interchange requests
        String pastReqJson = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"II ZZC A\",\"requesterPeriodIndex\":1,\"targetPeriodIndex\":4,\"reason\":\"Work\"}",
                LocalDate.now(tempService.getCollegeZone()).minusDays(2));
        mockMvc.perform(post("/api/operations/interchange/requests")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pastReqJson))
                .andExpect(status().isBadRequest());

        // 3. fac1 raises interchange request P2 <-> P5 with fac2
        String createReqJson = String.format(
                "{\"date\":\"%s\",\"sectionName\":\"II ZZC A\",\"requesterPeriodIndex\":1,\"targetPeriodIndex\":4,\"reason\":\"Department Workshop\"}",
                nextTuesday);
        String createdBody = mockMvc.perform(post("/api/operations/interchange/requests")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createReqJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.targetFacultyName").value("Ms. Priya"))
                .andReturn().getResponse().getContentAsString();
        Long reqId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(createdBody).get("id").asLong();

        // 4. Only requested target faculty (fac2) sees it in incoming and may accept; fac1 & fac3 get 403
        mockMvc.perform(post("/api/operations/interchange/requests/" + reqId + "/respond")
                        .header("Authorization", "Bearer " + fac1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/operations/interchange/requests/" + reqId + "/respond")
                        .header("Authorization", "Bearer " + fac3Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isForbidden());

        // 5. fac2 accepts -> atomically creates swapped APPROVED substitutions + effective TT updates
        mockMvc.perform(post("/api/operations/interchange/requests/" + reqId + "/respond")
                        .header("Authorization", "Bearer " + fac2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.substitutions", org.hamcrest.Matchers.hasSize(2)));

        List<Substitution> dateSubs = substitutionRepo.findByDate(nextTuesday);
        Substitution p2Sub = dateSubs.stream().filter(s -> Objects.equals(s.getPeriodIndex(), 1)).findFirst().orElse(null);
        Substitution p5Sub = dateSubs.stream().filter(s -> Objects.equals(s.getPeriodIndex(), 4)).findFirst().orElse(null);
        assertThat(p2Sub).isNotNull();
        assertThat(p2Sub.getOriginalFaculty()).isEqualTo("Mr. Kumar");
        assertThat(p2Sub.getSubstituteFaculty()).isEqualTo("Ms. Priya");
        assertThat(p2Sub.getSubjectName()).isEqualTo("Database Management Systems");
        assertThat(p2Sub.getApprovalStatus()).isEqualTo("APPROVED");
        assertThat(p5Sub).isNotNull();
        assertThat(p5Sub.getOriginalFaculty()).isEqualTo("Ms. Priya");
        assertThat(p5Sub.getSubstituteFaculty()).isEqualTo("Mr. Kumar");
        assertThat(p5Sub.getSubjectName()).isEqualTo("Java Programming");
        assertThat(p5Sub.getApprovalStatus()).isEqualTo("APPROVED");

        // 6. Effective timetable for section reflects swapped P2 & P5
        mockMvc.perform(get("/api/temp-timetable/effective")
                        .param("date", nextTuesday.toString())
                        .header("Authorization", "Bearer " + stu1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overrideCount").value(2))
                .andExpect(jsonPath("$.slots[?(@.periodNumber == 2)].effectiveSubject").value(org.hamcrest.Matchers.hasItem("Database Management Systems")))
                .andExpect(jsonPath("$.slots[?(@.periodNumber == 2)].effectiveFaculty").value(org.hamcrest.Matchers.hasItem("Ms. Priya")))
                .andExpect(jsonPath("$.slots[?(@.periodNumber == 5)].effectiveSubject").value(org.hamcrest.Matchers.hasItem("Java Programming")))
                .andExpect(jsonPath("$.slots[?(@.periodNumber == 5)].effectiveFaculty").value(org.hamcrest.Matchers.hasItem("Mr. Kumar")));
    }

    @Test
    void periodInterchangeEnforcesPeriodTimingCutoffAndEmitsRoleNotificationsWithEndOfDayExpiry() throws Exception {
        TimeSlot p6 = slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 6)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(6, "02:30 PM", "03:20 PM")));
        TimeSlot p7 = slotRepo.findAll().stream().filter(s -> Objects.equals(s.getSlotNumber(), 7)).findFirst()
                .orElseGet(() -> slotRepo.save(new TimeSlot(7, "03:20 PM", "04:10 PM")));

        TimetableEntry tueP6 = new TimetableEntry();
        tueP6.setSection(secA);
        tueP6.setDay("Tuesday");
        tueP6.setTimeSlot(p6);
        tueP6.setSubject(subjJava);
        tueP6.setTeacher(fac1);
        tueP6.setAssignedFaculty("Mr. Kumar");
        tueP6.setAssignedVenue("ZZ-101");
        tueP6.setSemester(3);
        timetableRepo.save(tueP6);

        TimetableEntry tueP7 = new TimetableEntry();
        tueP7.setSection(secA);
        tueP7.setDay("Tuesday");
        tueP7.setTimeSlot(p7);
        tueP7.setSubject(subjDbms);
        tueP7.setTeacher(fac2);
        tueP7.setAssignedFaculty("Ms. Priya");
        tueP7.setAssignedVenue("ZZ-204");
        tueP7.setSemester(3);
        timetableRepo.save(tueP7);

        LocalDate todayTue = nextMonday.plusDays(1);
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Kolkata");
        String fac1Jwt = jwtFor(fac1User);
        String fac2Jwt = jwtFor(fac2User);
        String stu1Jwt = jwtFor(stu1User);

        try {
            // 1. Freeze college clock at 15:53 on Tuesday -> P6 (ends 15:20) is ENDED; P7 (ends 16:10) is ONGOING
            java.time.Instant duringP7 = todayTue.atTime(15, 53).atZone(zone).toInstant();
            timetableOperationsService.setCollegeClock(java.time.Clock.fixed(duringP7, zone));

            mockMvc.perform(get("/api/operations/interchange/day-slots")
                            .param("date", todayTue.toString())
                            .header("Authorization", "Bearer " + fac1Jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.mySlots").isEmpty())
                    .andExpect(jsonPath("$.endedSlotsSkippedCount").value(1))
                    .andExpect(jsonPath("$.allTodayPeriodsEnded").value(true));

            // Attempting to raise interchange for ended P6 today returns 400 Bad Request
            String endedTodayJson = String.format(
                    "{\"date\":\"%s\",\"sectionName\":\"II ZZC A\",\"requesterPeriodIndex\":5,\"targetPeriodIndex\":6,\"reason\":\"Late\"}",
                    todayTue);
            mockMvc.perform(post("/api/operations/interchange/requests")
                            .header("Authorization", "Bearer " + fac1Jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(endedTodayJson))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("already ended today")));

            // 2. Freeze clock at 15:00 (both P6 and P7 active) -> Raise request emits interchange_request notification (1-based periodIndex=6)
            java.time.Instant duringP6 = todayTue.atTime(15, 0).atZone(zone).toInstant();
            timetableOperationsService.setCollegeClock(java.time.Clock.fixed(duringP6, zone));

            String createdBody = mockMvc.perform(post("/api/operations/interchange/requests")
                            .header("Authorization", "Bearer " + fac1Jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(endedTodayJson))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            Long req1Id = new com.fasterxml.jackson.databind.ObjectMapper().readTree(createdBody).get("id").asLong();

            mockMvc.perform(get("/api/operations/period-notifications")
                            .header("Authorization", "Bearer " + fac2Jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.source=='interchange_request')].periodIndex").value(org.hamcrest.Matchers.hasItem(6)))
                    .andExpect(jsonPath("$[?(@.source=='interchange_request')].staff").value(org.hamcrest.Matchers.hasItem("Ms. Priya")));

            // Declining removes pending request alert and creates interchange_declined notification
            mockMvc.perform(post("/api/operations/interchange/requests/" + req1Id + "/respond")
                            .header("Authorization", "Bearer " + fac2Jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"approve\":false}"))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/operations/period-notifications")
                            .header("Authorization", "Bearer " + fac1Jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.source=='interchange_request')]").isEmpty())
                    .andExpect(jsonPath("$[?(@.source=='interchange_declined')]").isNotEmpty());

            // 3. Re-raise and accept -> creates interchange_accepted notification visible for students & faculty until EOD
            String secondBody = mockMvc.perform(post("/api/operations/interchange/requests")
                            .header("Authorization", "Bearer " + fac1Jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(endedTodayJson))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            Long req2Id = new com.fasterxml.jackson.databind.ObjectMapper().readTree(secondBody).get("id").asLong();

            mockMvc.perform(post("/api/operations/interchange/requests/" + req2Id + "/respond")
                            .header("Authorization", "Bearer " + fac2Jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"approve\":true}"))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/operations/period-notifications")
                            .header("Authorization", "Bearer " + stu1Jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.source=='interchange_accepted')].sectionName").value(org.hamcrest.Matchers.hasItem("II ZZC A")));

            // 4. Advance clock past end of day (next day 00:05) -> all today's interchange notifications vanish cleanly
            java.time.Instant nextDay = todayTue.plusDays(1).atTime(0, 5).atZone(zone).toInstant();
            timetableOperationsService.setCollegeClock(java.time.Clock.fixed(nextDay, zone));

            mockMvc.perform(get("/api/operations/period-notifications")
                            .header("Authorization", "Bearer " + stu1Jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.source=='interchange_accepted')]").isEmpty())
                    .andExpect(jsonPath("$[?(@.source=='interchange_declined')]").isEmpty())
                    .andExpect(jsonPath("$[?(@.source=='interchange_request')]").isEmpty());

            // 5. Academic Calendar holiday blocks Period Interchange day-slots and request creation
            LocalDate winterHoliday = todayTue.plusDays(7);
            String winterHolJson = "[{\"date\":\"" + winterHoliday + "\",\"label\":\"Winter Vacation\",\"type\":\"HOLIDAY\"}]";
            com.smarttimetable.admin.entity.AcademicCalendar savedHolCal = academicCalendarService.createOrUploadCalendar(
                    null, "Holiday Interchange Block Test", "2026-2027", "EVEN",
                    todayTue.minusDays(5), winterHoliday.plusMonths(4),
                    true, false, true,
                    winterHolJson,
                    "test_admin_zz");
            try {
                mockMvc.perform(get("/api/operations/interchange/day-slots")
                                .param("date", winterHoliday.toString())
                                .header("Authorization", "Bearer " + fac1Jwt))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.isHoliday").value(true))
                        .andExpect(jsonPath("$.holidayReason").value("Winter Vacation"))
                        .andExpect(jsonPath("$.mySlots").isEmpty());

                String holidayReqJson = String.format(
                        "{\"date\":\"%s\",\"sectionName\":\"II ZZC A\",\"requesterPeriodIndex\":1,\"targetPeriodIndex\":4,\"reason\":\"Holiday Swap\"}",
                        winterHoliday);
                mockMvc.perform(post("/api/operations/interchange/requests")
                                .header("Authorization", "Bearer " + fac1Jwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(holidayReqJson))
                        .andExpect(status().isBadRequest());

                // 6. Non-admin cannot call Admin Plan Change endpoint; Admin can cancel holiday leave & extend leave
                String adminJwt = jwtFor(adminUser);
                String cancelPayload = String.format(
                        "{\"action\":\"CANCEL_HOLIDAY\",\"fromDate\":\"%s\",\"toDate\":\"%s\",\"years\":[2],\"reason\":\"Leave Cancelled on Holiday\"}",
                        winterHoliday, winterHoliday);
                mockMvc.perform(post("/api/academic-calendar/plan-change")
                                .header("Authorization", "Bearer " + fac1Jwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(cancelPayload))
                        .andExpect(status().isForbidden());

                mockMvc.perform(post("/api/academic-calendar/plan-change")
                                .header("Authorization", "Bearer " + adminJwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(cancelPayload))
                        .andExpect(status().isOk());

                // Once Admin cancels leave, faculty can immediately access day-slots for II ZZC A
                mockMvc.perform(get("/api/operations/interchange/day-slots")
                                .param("date", winterHoliday.toString())
                                .header("Authorization", "Bearer " + fac1Jwt))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.isHoliday").value(false))
                        .andExpect(jsonPath("$.mySlots").isNotEmpty());

                // Admin extends holiday -> blocks newly extended date again
                LocalDate extendedDay = todayTue.plusDays(14);
                String extendPayload = String.format(
                        "{\"action\":\"EXTEND_HOLIDAY\",\"fromDate\":\"%s\",\"toDate\":\"%s\",\"years\":[2],\"reason\":\"Extended Winter Vacation\"}",
                        winterHoliday, extendedDay);
                mockMvc.perform(post("/api/academic-calendar/plan-change")
                                .header("Authorization", "Bearer " + adminJwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(extendPayload))
                        .andExpect(status().isOk());

                mockMvc.perform(get("/api/operations/interchange/day-slots")
                                .param("date", extendedDay.toString())
                                .header("Authorization", "Bearer " + fac1Jwt))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.isHoliday").value(true));
            } finally {
                academicCalendarService.deleteCalendar(savedHolCal.getId());
            }

            // 7. Image OCR & Re-Extract parsing recognizes II Year date ranges without bleeding years from adjacent lines
            org.springframework.mock.web.MockMultipartFile sampleImg = new org.springframework.mock.web.MockMultipartFile(
                    "file",
                    "cal.png",
                    "image/png",
                    new byte[]{1, 2, 3, 4});
            String multiLineCalText = "Academic Calendar 2026-2027\n"
                    + "I Year Commencement of Classes 10.08.2026\n"
                    + "Winter Holidays for II Year from 25.12.2026 to 03.01.2027\n"
                    + "III Year Industrial Visit";
            String ocrCalResp = mockMvc.perform(multipart("/api/academic-calendar")
                            .file(sampleImg)
                            .param("title", "OCR Year Holiday Extraction")
                            .param("academicYear", "2026-2027")
                            .param("semesterType", "EVEN")
                            .param("extractedText", multiLineCalText)
                            .header("Authorization", "Bearer " + jwtFor(adminUser)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            Long ocrCalId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(ocrCalResp).get("id").asLong();
            try {
                com.smarttimetable.admin.entity.AcademicCalendar ocrCal = academicCalendarService.getCalendarById(ocrCalId).orElseThrow();
                assertThat(academicCalendarService.evaluateWorkingDayForSection(ocrCal, LocalDate.of(2026, 12, 25), "I CSE A").get("workingDay")).isEqualTo(true);
                assertThat(academicCalendarService.evaluateWorkingDayForSection(ocrCal, LocalDate.of(2026, 12, 25), "II CSE C").get("workingDay")).isEqualTo(false);
                assertThat(academicCalendarService.evaluateWorkingDayForSection(ocrCal, LocalDate.of(2026, 12, 25), "III CSE A").get("workingDay")).isEqualTo(true);

                // Admin can also re-extract holidays on an existing calendar via POST /{id}/reextract
                mockMvc.perform(post("/api/academic-calendar/" + ocrCalId + "/reextract")
                                .header("Authorization", "Bearer " + jwtFor(adminUser))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"extractedText\":\"Pooja Holiday 20.10.2026 to 21.10.2026\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.holidays[?(@.date=='2026-10-20')]").isNotEmpty());
            } finally {
                academicCalendarService.deleteCalendar(ocrCalId);
            }
        } finally {
            timetableOperationsService.setCollegeClock(null);
        }
    }

    @Test
    void testScannedMatrixCalendarExtractionAndBackfill() throws Exception {
        // Render a pure scanned-image 1-page PDF (no embedded text) with Dec 2026, Jan 2027, Feb 2027 matrix columns
        int w = 1600, h = 1500;
        java.awt.image.BufferedImage sheet = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = sheet.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, w, h);

        int[] vx = {80, 140, 184, 560, 604, 980, 1024, 1400};
        int yHdrTop = 90;
        int yHdrBot = 125;
        int rowH = 30;
        int rows = 36;
        int yBot = yHdrBot + rows * rowH;

        // Shade Sundays (r % 7 == 6) gray across the full table width
        g.setColor(new java.awt.Color(175, 175, 175));
        for (int r = 0; r < rows; r++) {
            if (r % 7 == 6) {
                g.fillRect(vx[0], yHdrBot + r * rowH, vx[vx.length - 1] - vx[0], rowH);
            }
        }

        // Shade specific green holidays: 2026-12-25, 2027-01-01, 2027-01-02, 2027-01-15, 2027-02-20
        g.setColor(new java.awt.Color(92, 168, 92));
        java.time.YearMonth[] yms = {
                java.time.YearMonth.of(2026, 12),
                java.time.YearMonth.of(2027, 1),
                java.time.YearMonth.of(2027, 2)
        };
        int[][] mCols = {{140, 184, 560}, {560, 604, 980}, {980, 1024, 1400}};
        java.util.Set<java.time.LocalDate> greenDates = java.util.Set.of(
                java.time.LocalDate.of(2026, 12, 25),
                java.time.LocalDate.of(2027, 1, 1),
                java.time.LocalDate.of(2027, 1, 2),
                java.time.LocalDate.of(2027, 1, 15),
                java.time.LocalDate.of(2027, 2, 20)
        );
        java.util.Set<java.time.LocalDate> yellowDates = java.util.Set.of(
                java.time.LocalDate.of(2026, 12, 7),
                java.time.LocalDate.of(2026, 12, 14),
                java.time.LocalDate.of(2027, 1, 4),
                java.time.LocalDate.of(2027, 2, 6)
        );
        for (int m = 0; m < yms.length; m++) {
            java.time.YearMonth ym = yms[m];
            int off = ym.atDay(1).getDayOfWeek().getValue() - 1;
            for (int d = 1; d <= ym.lengthOfMonth(); d++) {
                java.time.LocalDate dt = ym.atDay(d);
                if (greenDates.contains(dt)) {
                    int r = off + d - 1;
                    g.setColor(new java.awt.Color(92, 168, 92));
                    g.fillRect(mCols[m][1] + 2, yHdrBot + r * rowH + 2, mCols[m][2] - mCols[m][1] - 4, rowH - 4);
                } else if (yellowDates.contains(dt)) {
                    int r = off + d - 1;
                    g.setColor(new java.awt.Color(248, 224, 64));
                    g.fillRect(mCols[m][1] + 2, yHdrBot + r * rowH + 2, mCols[m][2] - mCols[m][1] - 4, rowH - 4);
                }
            }
        }

        // Draw black table grid borders and day-number ink blocks inside each month's narrow column
        g.setColor(java.awt.Color.BLACK);
        g.setStroke(new java.awt.BasicStroke(2f));
        for (int x : vx) g.drawLine(x, yHdrTop, x, yBot);
        g.drawLine(vx[0], yHdrTop, vx[vx.length - 1], yHdrTop);
        g.drawLine(vx[0], yHdrBot, vx[vx.length - 1], yHdrBot);
        for (int r = 1; r <= rows; r++) {
            int y = yHdrBot + r * rowH;
            g.drawLine(vx[0], y, vx[vx.length - 1], y);
        }

        // Draw rotated vertical white-out vacation box on Dec 26..Dec 31 (through bottom Sun)
        int decOff = yms[0].atDay(1).getDayOfWeek().getValue() - 1;
        int dec26Top = yHdrBot + (decOff + 25) * rowH + 2;
        int decSunBot = yHdrBot + 35 * rowH - 2;
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(mCols[0][1] + 22, dec26Top, 72, decSunBot - dec26Top);
        g.setColor(java.awt.Color.BLACK);
        g.drawRect(mCols[0][1] + 22, dec26Top, 72, decSunBot - dec26Top);

        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 16));
        for (int m = 0; m < yms.length; m++) {
            java.time.YearMonth ym = yms[m];
            int off = ym.atDay(1).getDayOfWeek().getValue() - 1;
            for (int d = 1; d <= ym.lengthOfMonth(); d++) {
                int r = off + d - 1;
                g.drawString(String.valueOf(d), mCols[m][0] + 10, yHdrBot + r * rowH + 20);
            }
        }
        g.dispose();

        // Package image inside a PDF (zero embedded text)
        java.io.ByteArrayOutputStream imgBytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(sheet, "png", imgBytes);
        java.io.ByteArrayOutputStream pdfOut = new java.io.ByteArrayOutputStream();
        try (org.apache.pdfbox.pdmodel.PDDocument pdfDoc = new org.apache.pdfbox.pdmodel.PDDocument()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage(
                    new org.apache.pdfbox.pdmodel.common.PDRectangle(800, 750));
            pdfDoc.addPage(page);
            org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject pdImg =
                    org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject.createFromByteArray(pdfDoc, imgBytes.toByteArray(), "cal");
            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs =
                         new org.apache.pdfbox.pdmodel.PDPageContentStream(pdfDoc, page)) {
                cs.drawImage(pdImg, 0, 0, 800, 750);
            }
            pdfDoc.save(pdfOut);
        }

        org.springframework.mock.web.MockMultipartFile scannedPdf = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "scanned-even-2026-2027.pdf",
                "application/pdf",
                pdfOut.toByteArray());
        String uploadResp = mockMvc.perform(multipart("/api/academic-calendar")
                        .file(scannedPdf)
                        .param("title", "Scanned Matrix 2026-2027")
                        .param("academicYear", "2026-2027")
                        .param("semesterType", "EVEN")
                        .header("Authorization", "Bearer " + jwtFor(adminUser)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Long calId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(uploadResp).get("id").asLong();
        try {
            com.smarttimetable.admin.entity.AcademicCalendar cal = academicCalendarService.getCalendarById(calId).orElseThrow();
            assertThat(academicCalendarService.evaluateWorkingDayForSection(cal, java.time.LocalDate.of(2026, 12, 25), "II CSE C").get("workingDay")).isEqualTo(false);
            assertThat(academicCalendarService.evaluateWorkingDayForSection(cal, java.time.LocalDate.of(2026, 12, 28), "II CSE C").get("workingDay")).isEqualTo(false);
            assertThat(academicCalendarService.evaluateWorkingDayForSection(cal, java.time.LocalDate.of(2027, 1, 15), "II CSE C").get("workingDay")).isEqualTo(false);
            assertThat(academicCalendarService.evaluateWorkingDayForSection(cal, java.time.LocalDate.of(2027, 2, 20), "II CSE C").get("workingDay")).isEqualTo(false);
            assertThat(academicCalendarService.evaluateWorkingDayForSection(cal, java.time.LocalDate.of(2027, 1, 6), "II CSE C").get("workingDay")).isEqualTo(true);

            // Preview endpoint renders PNG cleanly for browser Tesseract OCR
            mockMvc.perform(get("/api/academic-calendar/" + calId + "/preview-image")
                            .header("Authorization", "Bearer " + jwtFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.IMAGE_PNG));

            // Prepare-OCR endpoint returns cropped colored (green + yellow + vacation) cell regions
            String prepJson = mockMvc.perform(get("/api/academic-calendar/" + calId + "/prepare-ocr")
                            .header("Authorization", "Bearer " + jwtFor(adminUser)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            var prepNode = new com.fasterxml.jackson.databind.ObjectMapper().readTree(prepJson);
            assertThat(prepNode.get("cells").isArray()).isTrue();
            assertThat(prepNode.get("matrixStartDate").asText()).isEqualTo("2026-12-01");
            assertThat(prepNode.get("matrixEndDate").asText()).isEqualTo("2027-02-28");
            java.util.Set<String> detectedYellow = new java.util.HashSet<>();
            java.util.Set<String> detectedGreen = new java.util.HashSet<>();
            for (var cNode : prepNode.get("cells")) {
                if ("YELLOW".equals(cNode.get("kind").asText())) detectedYellow.add(cNode.get("date").asText());
                if ("HOLIDAY".equals(cNode.get("kind").asText())) detectedGreen.add(cNode.get("date").asText());
            }
            assertThat(detectedYellow).contains("2026-12-07", "2026-12-14", "2027-01-04", "2027-02-06");
            assertThat(detectedGreen).contains("2026-12-25", "2027-01-15", "2027-02-20");

            // Re-extract with noisy cell-level OCR text verifying OCR self-healing & prior garbled row cleanup
            String noisyAnnotationsJson = "["
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2026-12-05\",\"endDate\":\"2026-12-05\",\"text\":\"Nuturdoy Holiduy\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2026-12-19\",\"endDate\":\"2026-12-19\",\"text\":\"Suturduy (lolidiy\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-01\",\"endDate\":\"2027-01-01\",\"text\":\"New Yeur'Holittoy\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-11\",\"endDate\":\"2027-01-11\",\"text\":\"1 Halt L\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-14\",\"endDate\":\"2027-01-14\",\"text\":\"Bupi Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-15\",\"endDate\":\"2027-01-15\",\"text\":\"F n In u i) Fok «l it y\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-16\",\"endDate\":\"2027-01-16\",\"text\":\"Thiruvalluvar Diy Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-22\",\"endDate\":\"2027-01-22\",\"text\":\"list Poosam Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-26\",\"endDate\":\"2027-01-26\",\"text\":\"Republic Bay Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-02-20\",\"endDate\":\"2027-02-20\",\"text\":\"0 Sutwrtny Holiday (Hr srudénty)\"},"
                    + "{\"kind\":\"YELLOW\",\"date\":\"2027-02-06\",\"endDate\":\"2027-02-06\",\"text\":\"6 11LYr Parents Meeting\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-03-06\",\"endDate\":\"2027-03-06\",\"text\":\"Suturuicy, Hatiuiy\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-03-10\",\"endDate\":\"2027-03-10\",\"text\":\"Kitmaim Holey.\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-03-26\",\"endDate\":\"2027-03-26\",\"text\":\"Cie beidny Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-03-27\",\"endDate\":\"2027-03-27\",\"text\":\"Itotiuny\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-04-07\",\"endDate\":\"2027-04-07\",\"text\":\"Telugu NE Yen Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-04-14\",\"endDate\":\"2027-04-14\",\"text\":\"CT Tarik New Veatittolidny\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-05-01\",\"endDate\":\"2027-05-01\",\"text\":\"May Dayy Sat Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-05-17\",\"endDate\":\"2027-05-17\",\"text\":\"Bakrid Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-06-15\",\"endDate\":\"2027-06-15\",\"text\":\"Ni Ghareany Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-07-03\",\"endDate\":\"2027-07-03\",\"text\":\"Bh NHtu Rny\"},"
                    + "{\"kind\":\"VACATION\",\"date\":\"2026-12-26\",\"endDate\":\"2027-01-03\",\"text\":\"OLALIN ITU ZDWI1L.LVL0 IB UD UL.LUL)\"}"
                    + "]";
            mockMvc.perform(post("/api/academic-calendar/" + calId + "/reextract")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                                    Map.of("cellAnnotationsJson", noisyAnnotationsJson))))
                    .andExpect(status().isOk());
            com.smarttimetable.admin.entity.AcademicCalendar repairedCal = academicCalendarService.getCalendarById(calId).orElseThrow();
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2026, 12, 5), "II CSE C").get("reason"))).isEqualTo("Saturday Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2026, 12, 19), "II CSE C").get("reason"))).isEqualTo("Saturday Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2027, 1, 1), "II CSE C").get("reason"))).isEqualTo("New Year Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2027, 1, 11), "II CSE C").get("reason"))).isEqualTo("Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2027, 1, 14), "II CSE C").get("reason"))).isEqualTo("Bogi Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2027, 1, 15), "II CSE C").get("reason"))).isEqualTo("Pongal Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2027, 1, 16), "II CSE C").get("reason"))).isEqualTo("Thiruvalluvar Day Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2027, 1, 22), "II CSE C").get("reason"))).isEqualTo("Thai Poosam Holiday");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> repairedRows = (List<Map<String, Object>>) academicCalendarService.toDto(repairedCal).get("holidays");
            Map<String, String> repairedByDate = new HashMap<>();
            for (Map<String, Object> r : repairedRows) {
                repairedByDate.put(String.valueOf(r.get("date")), String.valueOf(r.get("label")));
            }
            assertThat(repairedByDate).containsEntry("2027-01-26", "Republic Day Holiday");
            assertThat(repairedByDate).containsEntry("2027-02-06", "III Yr Parents Meeting");
            assertThat(repairedByDate).containsEntry("2027-02-20", "Saturday Holiday (for students)");
            assertThat(repairedByDate).containsEntry("2027-03-06", "Saturday Holiday");
            assertThat(repairedByDate).containsEntry("2027-03-10", "Ramzan Holiday");
            assertThat(repairedByDate).containsEntry("2027-03-26", "Good Friday Holiday");
            assertThat(repairedByDate).containsEntry("2027-03-27", "Holiday");
            assertThat(repairedByDate).containsEntry("2027-04-07", "Telugu New Year Holiday");
            assertThat(repairedByDate).containsEntry("2027-04-14", "Tamil New Year Holiday");
            assertThat(repairedByDate).containsEntry("2027-05-01", "May Day / Sat Holiday");
            assertThat(repairedByDate).containsEntry("2027-05-17", "Bakrid Holiday");
            assertThat(repairedByDate).containsEntry("2027-06-15", "Muharram Holiday");
            assertThat(repairedByDate).containsEntry("2027-07-03", "Saturday Holiday");
            var parsedIcs = com.smarttimetable.admin.service.HolidayReferenceApiClient.parseIcsEvents(
                    "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART;VALUE=DATE:20270616\nSUMMARY:Muharram/Ashura (tentative)\nEND:VEVENT\nEND:VCALENDAR\n");
            assertThat(com.smarttimetable.admin.service.HolidayReferenceApiClient.reconcileWithReferenceMap(
                    "Ni Ghareany Holiday", java.time.LocalDate.of(2027, 6, 15), parsedIcs)).isEqualTo("Muharram Holiday");
            assertThat(com.smarttimetable.admin.service.HolidayReferenceApiClient.reconcileWithReferenceMap(
                    "Xyz Abc", java.time.LocalDate.of(2028, 3, 29),
                    Map.of(java.time.LocalDate.of(2028, 3, 29), List.of("Ugadi")))).isEqualTo("Telugu New Year Holiday");
            assertThat(com.smarttimetable.admin.service.HolidayReferenceApiClient.reconcileWithReferenceMap(
                    "Independence Day / Saturday Holiday", java.time.LocalDate.of(2026, 8, 15),
                    Map.of(java.time.LocalDate.of(2026, 8, 15), List.of("Independence Day")))).isEqualTo("Independence Day / Saturday Holiday");
            assertThat(com.smarttimetable.admin.service.HolidayReferenceApiClient.reconcileWithReferenceMap(
                    "Gonesh Chatrthi", java.time.LocalDate.of(2027, 9, 4),
                    Map.of(java.time.LocalDate.of(2027, 9, 4), List.of("Ganesh Chaturthi")))).isEqualTo("Vinayagar Chaturthi Holiday");
            assertThat(com.smarttimetable.admin.service.HolidayReferenceApiClient.reconcileWithReferenceMap(
                    "Deapovoli", java.time.LocalDate.of(2027, 10, 29),
                    Map.of(java.time.LocalDate.of(2027, 10, 29), List.of("Diwali/Deepavali")))).isEqualTo("Deepavali Holiday");
            assertThat(com.smarttimetable.admin.service.HolidayReferenceApiClient.reconcileWithReferenceMap(
                    "Goad Fridy", java.time.LocalDate.of(2028, 4, 14),
                    Map.of(java.time.LocalDate.of(2028, 4, 14), List.of("Ambedkar Jayanti", "Good Friday")))).isEqualTo("Good Friday Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(repairedCal, java.time.LocalDate.of(2026, 12, 28), "II CSE C").get("reason"))).isEqualTo("Winter / Declared Vacation");

            // Re-extract with cell-level OCR annotations covering year opening dates & 1st Sat working override
            String annotationsJson = "["
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-01-15\",\"endDate\":\"2027-01-15\",\"text\":\"Pongal Holiday\"},"
                    + "{\"kind\":\"HOLIDAY\",\"date\":\"2027-02-20\",\"endDate\":\"2027-02-20\",\"text\":\"Saturday Holiday (for students)\"},"
                    + "{\"kind\":\"VACATION\",\"date\":\"2026-12-26\",\"endDate\":\"2027-01-03\",\"text\":\"Winter Vacation for Students and Staffs from 25.012.2026 to 03.01.2027\"},"
                    + "{\"kind\":\"YELLOW\",\"date\":\"2026-12-07\",\"endDate\":\"2026-12-07\",\"text\":\"Reopening of Classes for IV Years\"},"
                    + "{\"kind\":\"YELLOW\",\"date\":\"2026-12-14\",\"endDate\":\"2026-12-14\",\"text\":\"Commencement of II Year Classes / HOD Meeting with II Yrs\"},"
                    + "{\"kind\":\"YELLOW\",\"date\":\"2027-01-04\",\"endDate\":\"2027-01-04\",\"text\":\"Commencement of III Year Classes / HOD Meeting with III Yrs\"},"
                    + "{\"kind\":\"YELLOW\",\"date\":\"2027-02-06\",\"endDate\":\"2027-02-06\",\"text\":\"III Yr Parents Meeting\"}"
                    + "]";
            mockMvc.perform(post("/api/academic-calendar/" + calId + "/reextract")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                                    Map.of("cellAnnotationsJson", annotationsJson))))
                    .andExpect(status().isOk());

            com.smarttimetable.admin.entity.AcademicCalendar annotated = academicCalendarService.getCalendarById(calId).orElseThrow();
            var dtoMap = academicCalendarService.toDto(annotated);
            @SuppressWarnings("unchecked")
            Map<String, String> yrStarts = (Map<String, String>) dtoMap.get("yearStartDates");
            assertThat(yrStarts).containsEntry("4", "2026-12-07");
            assertThat(yrStarts).containsEntry("2", "2026-12-14");
            assertThat(yrStarts).containsEntry("3", "2027-01-04");

            // On 2026-12-18 (Fri): Year 2 & Year 4 are open; Year 3 has not commenced yet
            assertThat(academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2026, 12, 18), "II CSE C").get("workingDay")).isEqualTo(true);
            assertThat(academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2026, 12, 18), "IV CSE A").get("workingDay")).isEqualTo(true);
            Map<String, Object> yr3Dec18 = academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2026, 12, 18), "III CSE A");
            assertThat(yr3Dec18.get("workingDay")).isEqualTo(false);
            assertThat(String.valueOf(yr3Dec18.get("reason"))).contains("2027-01-04");

            // On 2027-01-04 (Mon): Year 3 opens cleanly as a working day
            assertThat(academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2027, 1, 4), "III CSE A").get("workingDay")).isEqualTo(true);

            // On 2027-02-06 (1st Saturday): Yellow "III Yr Parents Meeting" makes it working for Year 3, holiday for Year 2
            Map<String, Object> yr3Feb6 = academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2027, 2, 6), "III CSE A");
            assertThat(yr3Feb6.get("workingDay")).isEqualTo(true);
            assertThat(String.valueOf(yr3Feb6.get("reason"))).contains("Parents Meeting");
            assertThat(academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2027, 2, 6), "II CSE C").get("workingDay")).isEqualTo(false);

            // On 2027-02-20: Green Saturday Holiday (for students) retains specific label
            Map<String, Object> feb20Eval = academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2027, 2, 20), "II CSE C");
            assertThat(feb20Eval.get("workingDay")).isEqualTo(false);
            assertThat(String.valueOf(feb20Eval.get("reason"))).contains("Saturday Holiday");
            assertThat(String.valueOf(academicCalendarService.evaluateWorkingDayForSection(annotated, java.time.LocalDate.of(2027, 1, 3), "II CSE C").get("reason"))).isEqualTo("Winter Vacation for Students and Staffs");

            // Simulate pre-existing DB calendar with empty holidaysJson=[] -> backfill populates it
            academicCalendarService.updateCalendar(calId, Map.of("holidays", List.of()));
            academicCalendarService.backfillEmptyMatrixCalendars();
            com.smarttimetable.admin.entity.AcademicCalendar backfilled = academicCalendarService.getCalendarById(calId).orElseThrow();
            assertThat(academicCalendarService.evaluateWorkingDayForSection(backfilled, java.time.LocalDate.of(2026, 12, 25), "II CSE C").get("workingDay")).isEqualTo(false);

            // Holiday plan change: EXTEND_HOLIDAY (unchanged/holiday) creates NO notification;
            // CANCEL_HOLIDAY (converted to working day) creates a calendar_working notification, and reverting removes it
            long beforeWorkNotifs = periodNotificationRepo.findAll().stream()
                    .filter(n -> "calendar_working".equalsIgnoreCase(n.getSource()))
                    .count();
            assertThat(beforeWorkNotifs).isZero();

            LocalDate testHolDate = LocalDate.of(2027, 2, 20);
            mockMvc.perform(post("/api/academic-calendar/plan-change")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
                                    "action", "EXTEND_HOLIDAY",
                                    "fromDate", testHolDate.toString(),
                                    "toDate", testHolDate.toString(),
                                    "reason", "Holiday remains declared"))))
                    .andExpect(status().isOk());
            assertThat(periodNotificationRepo.findAll().stream()
                    .filter(n -> "calendar_working".equalsIgnoreCase(n.getSource()))
                    .count()).isZero();

            mockMvc.perform(post("/api/academic-calendar/plan-change")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
                                    "action", "CANCEL_HOLIDAY",
                                    "fromDate", testHolDate.toString(),
                                    "toDate", testHolDate.toString(),
                                    "reason", "Makeup classes scheduled"))))
                    .andExpect(status().isOk());
            var createdWorkNotifs = periodNotificationRepo.findAll().stream()
                    .filter(n -> "calendar_working".equalsIgnoreCase(n.getSource()) && testHolDate.equals(n.getDate()))
                    .toList();
            assertThat(createdWorkNotifs).hasSize(1);
            assertThat(createdWorkNotifs.get(0).getReason()).contains("Converted to Working Day");

            mockMvc.perform(post("/api/academic-calendar/plan-change")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
                                    "action", "EXTEND_HOLIDAY",
                                    "fromDate", testHolDate.toString(),
                                    "toDate", testHolDate.toString(),
                                    "reason", "Restored as Holiday"))))
                    .andExpect(status().isOk());
            assertThat(periodNotificationRepo.findAll().stream()
                    .filter(n -> "calendar_working".equalsIgnoreCase(n.getSource()) && testHolDate.equals(n.getDate()))
                    .count()).isZero();

            // Past dates before today cannot be cancelled to working day or extended
            LocalDate pastLeaveDate = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(7);
            mockMvc.perform(post("/api/academic-calendar/plan-change")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
                                    "action", "CANCEL_HOLIDAY",
                                    "fromDate", pastLeaveDate.toString(),
                                    "toDate", pastLeaveDate.toString(),
                                    "reason", "Past date cancel"))))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/academic-calendar/plan-change")
                            .header("Authorization", "Bearer " + jwtFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
                                    "action", "EXTEND_HOLIDAY",
                                    "fromDate", pastLeaveDate.toString(),
                                    "toDate", pastLeaveDate.plusDays(1).toString(),
                                    "reason", "Past date extend"))))
                    .andExpect(status().isBadRequest());
        } finally {
            academicCalendarService.deleteCalendar(calId);
        }
    }

}
