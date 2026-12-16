package com.smarttimetable;

import com.smarttimetable.admin.entity.*;
import com.smarttimetable.admin.repository.*;
import com.smarttimetable.admin.service.AiTimetableParserService;
import com.smarttimetable.advisor.entity.PeriodNotification;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.entity.SectionSemesterTimetable;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.advisor.repository.PeriodNotificationRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.common.security.JwtUtil;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.repository.FacultyTimetableRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SemesterAcademicYearIsolationTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private UserDetailsService userDetailsService;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private CourseRepository courseRepository;
    @Autowired private SectionRepository sectionRepository;
    @Autowired private SectionSemesterTimetableRepository sectionSemesterRepo;
    @Autowired private TeacherRepository teacherRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private ClassroomRepository classroomRepository;
    @Autowired private TimeSlotRepository timeSlotRepository;
    @Autowired private TimetableRepository timetableRepository;
    @Autowired private FacultyTimetableRepository facultyTimetableRepository;
    @Autowired private AiTimetableParserService aiTimetableParserService;
    @Autowired private PeriodNotificationRepository periodNotificationRepository;

    private User adminUser;
    private Teacher facSem3Only;
    private Teacher facSem4Only;
    private Section sec2CseC;
    private Student stuSem3;
    private Student stuSem4;
    private Student stuSem3OldAy;

    @BeforeEach
    void setup() {
        adminUser = userRepository.save(new User("iso_admin_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_ADMIN, "iso_admin@test.edu", true));
        User f3u = userRepository.save(new User("iso_fac3_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_FACULTY, "iso_f3@test.edu", true));
        User f4u = userRepository.save(new User("iso_fac4_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_FACULTY, "iso_f4@test.edu", true));
        User s3u = userRepository.save(new User("iso_stu3_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_STUDENT, "iso_s3@test.edu", true));
        User s4u = userRepository.save(new User("iso_stu4_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_STUDENT, "iso_s4@test.edu", true));
        User s3OldU = userRepository.save(new User("iso_stu3old_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_STUDENT, "iso_s3o@test.edu", true));

        Department dept = departmentRepository.findByCode("CSE")
                .orElseGet(() -> departmentRepository.save(new Department("CSE", "Computer Science & Engineering")));
        Course course = courseRepository.findByCode("BTECH-CSE")
                .orElseGet(() -> courseRepository.save(new Course("BTECH-CSE", "B.Tech CSE", dept)));
        sec2CseC = sectionRepository.findBySectionName("II ZZT C")
                .orElseGet(() -> sectionRepository.save(new Section("II ZZT C", course, 3, 60)));

        classroomRepository.findAll().stream()
                .filter(c -> "SF 05".equalsIgnoreCase(c.getRoomNumber()))
                .findFirst()
                .orElseGet(() -> classroomRepository.save(new Classroom("SF 05", "Main", 60, "THEORY")));
        timeSlotRepository.findAll().stream()
                .filter(t -> Integer.valueOf(1).equals(t.getSlotNumber()))
                .findFirst()
                .orElseGet(() -> timeSlotRepository.save(new TimeSlot(1, "08:40", "09:40")));

        facSem3Only = teacherRepository.save(new Teacher("ISO_EMP_3", "SemThree", "Faculty", "f3p@test.edu", "f3@test.edu", "9000000001", "", "DM", dept, f3u));
        facSem3Only.setDisplayName("Ms. SemThree Faculty");
        facSem3Only = teacherRepository.save(facSem3Only);

        facSem4Only = teacherRepository.save(new Teacher("ISO_EMP_4", "SemFour", "Faculty", "f4p@test.edu", "f4@test.edu", "9000000002", "", "OS", dept, f4u));
        facSem4Only.setDisplayName("Dr. SemFour Faculty");
        facSem4Only = teacherRepository.save(facSem4Only);

        stuSem3 = new Student("9991110003", "StuSemThree", "T", "s3@test.edu", "s3@test.edu", dept, course, sec2CseC, 3, s3u);
        stuSem3 = studentRepository.save(stuSem3);

        stuSem4 = new Student("9991110004", "StuSemFour", "T", "s4@test.edu", "s4@test.edu", dept, course, sec2CseC, 4, s4u);
        stuSem4 = studentRepository.save(stuSem4);

        stuSem3OldAy = new Student("9991110005", "StuSemThreeOld", "T", "s3o@test.edu", "s3o@test.edu", dept, course, sec2CseC, 3, s3OldU);
        stuSem3OldAy.setAcademicYear("2025-2026");
        stuSem3OldAy = studentRepository.save(stuSem3OldAy);
    }

    @Test
    void storesMultipleSemestersAndAcademicYearsSeparatelyWhileStudentGetsAllocatedSemAndFacultyGetsLatestUpload() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String stu3Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("iso_stu3_zz"), "ROLE_STUDENT");
        String stu4Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("iso_stu4_zz"), "ROLE_STUDENT");
        String stu3OldJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("iso_stu3old_zz"), "ROLE_STUDENT");
        String fac3Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("iso_fac3_zz"), "ROLE_FACULTY");
        String fac4Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("iso_fac4_zz"), "ROLE_FACULTY");

        // 1. Upload 2025-2026 Sem 3 TT
        String sem3OldPayload = """
            {
              "section": "II ZZT C",
              "semester": 3,
              "academicYear": "2025-2026",
              "year": "II",
              "columns": [
                {"key": "P1", "label": "Period 1", "isBreak": false, "defTime": "08.40 - 09.40"},
                {"key": "TEA", "label": "Tea Break", "isBreak": true, "defTime": "10.40 - 11.00"}
              ],
              "headers": {"P1": "08.40 - 09.40", "TEA": "10.40 - 11.00"},
              "grid": {
                "Monday": {"P1": "DM_OLD, Ms. SemThree Faculty, SF 05"}
              }
            }
            """;
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sem3OldPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(3))
                .andExpect(jsonPath("$.academicYear").value("2025-2026"));

        // 2. Upload 2026-2027 Sem 3 TT (same class & same sem 3, different academic year 2026)
        String sem3NewPayload = """
            {
              "section": "II ZZT C",
              "semester": 3,
              "academicYear": "2026",
              "year": "II",
              "columns": [
                {"key": "P1", "label": "Period 1", "isBreak": false, "defTime": "08.40 - 09.40"},
                {"key": "TEA", "label": "Tea Break", "isBreak": true, "defTime": "10.40 - 11.00"}
              ],
              "headers": {"P1": "08.40 - 09.40", "TEA": "10.40 - 11.00"},
              "grid": {
                "Monday": {"P1": "DM_2026, Ms. SemThree Faculty, SF 05"}
              }
            }
            """;
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sem3NewPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(3))
                .andExpect(jsonPath("$.academicYear").value("2026"));

        // 3. Upload 2026-2027 Sem 4 TT with Activity column FIRST (different layout & subject/faculty)
        String sem4Payload = """
            {
              "section": "II ZZT C",
              "semester": 4,
              "academicYear": "2026-2027",
              "year": "II",
              "columns": [
                {"key": "ACT", "label": "Activity", "isBreak": true, "defTime": "08.40 - 09.15"},
                {"key": "P1", "label": "Period 1", "isBreak": false, "defTime": "09.15 - 10.05"}
              ],
              "headers": {"ACT": "08.40 - 09.15", "P1": "09.15 - 10.05"},
              "grid": {
                "Monday": {"P1": "OS_2026, Dr. SemFour Faculty, SF 05"}
              }
            }
            """;
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sem4Payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(4))
                .andExpect(jsonPath("$.academicYear").value("2026-2027"));

        // Verify ALL THREE snapshots & entry sets persist without overwriting each other
        List<SectionSemesterTimetable> snapshots = sectionSemesterRepo.findBySectionIdOrderByLastUploadedAtDesc(sec2CseC.getId());
        assertThat(snapshots).hasSize(3);
        List<TimetableEntry> allSecEntries = timetableRepository.findBySectionId(sec2CseC.getId());
        assertThat(allSecEntries).hasSize(3);

        // Verify Student in Sem 3 gets Sem 3 (2026) TT & Sem 3 layout (NOT Sem 4's Activity-first layout!)
        mockMvc.perform(get("/api/timetable").header("Authorization", "Bearer " + stu3Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectName").value("DM_2026"))
                .andExpect(jsonPath("$[0].semester").value(3));

        mockMvc.perform(get("/api/student/dashboard/current").header("Authorization", "Bearer " + stu3Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(3))
                .andExpect(jsonPath("$.academicYear").value("2026"))
                .andExpect(jsonPath("$.columns[0].key").value("P1"))
                .andExpect(jsonPath("$.headers.P1").value("08.40 - 09.40"));

        // Verify Student explicitly allocated to 2025-2026 Sem 3 gets DM_OLD
        mockMvc.perform(get("/api/timetable").header("Authorization", "Bearer " + stu3OldJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectName").value("DM_OLD"));

        // Verify Student in Sem 4 gets Sem 4 TT & Activity-first layout!
        mockMvc.perform(get("/api/timetable").header("Authorization", "Bearer " + stu4Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectName").value("OS_2026"))
                .andExpect(jsonPath("$[0].semester").value(4));

        mockMvc.perform(get("/api/student/dashboard/current").header("Authorization", "Bearer " + stu4Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value(4))
                .andExpect(jsonPath("$.academicYear").value("2026-2027"))
                .andExpect(jsonPath("$.columns[0].key").value("ACT"))
                .andExpect(jsonPath("$.columns[1].key").value("P1"))
                .andExpect(jsonPath("$.headers.P1").value("09.15 - 10.05"));

        // Verify Faculty ONLY sees the LATEST uploaded TT (Sem 4), NOT Sem 3!
        mockMvc.perform(get("/api/timetable").header("Authorization", "Bearer " + fac3Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/timetable").header("Authorization", "Bearer " + fac4Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectName").value("OS_2026"));

        var fac3Personal = facultyTimetableRepository.findByUsernameIgnoreCase("iso_fac3_zz").orElse(null);
        assertThat(fac3Personal == null || !fac3Personal.getDataJson().contains("DM_2026")).isTrue();
        var fac4Personal = facultyTimetableRepository.findByUsernameIgnoreCase("iso_fac4_zz").orElseThrow();
        assertThat(fac4Personal.getDataJson()).contains("OS_2026").contains("09.15 - 10.05");
    }

    @Test
    void extractsSemesterAndAcademicYearAndDynamicBreaksFromOriginalPdf() throws Exception {
        Path pdfPath = Path.of("C:/Users/ELCOT/.gemini/antigravity/brain/7864d5a7-5754-4d42-b4ca-092fcc69ebf3/.user_uploaded/media_1797175781377_5a910e84.pdf");
        if (!Files.exists(pdfPath)) {
            return;
        }
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "II_CSE_C.pdf",
                "application/pdf",
                Files.readAllBytes(pdfPath)
        );
        Map<String, Object> parsed = aiTimetableParserService.parseTimetableFile(file);
        @SuppressWarnings("unchecked")
        Map<String, String> meta = (Map<String, String>) parsed.get("metadata");
        assertThat(meta).isNotNull();
        assertThat(meta.get("sectionName")).isEqualTo("II CSE C");
        assertThat(meta.get("semester")).isEqualTo("3");
        assertThat(meta.get("academicYear")).isEqualTo("2025-2026");
        assertThat(meta.get("batchStartYear")).isEqualTo("2024");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cols = (List<Map<String, Object>>) parsed.get("columns");
        assertThat(cols).isNotNull();
        List<String> keys = cols.stream().map(c -> String.valueOf(c.get("key"))).toList();
        assertThat(keys).containsExactly("P1", "P2", "TEA", "P3", "P4", "LUNCH", "P5", "P6", "P7");
    }

    @Test
    void timetableUpdateNotifiesSectionStudentsAndOnlyAffectedFacultyWithEndOfDayExpiry() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");
        String stu4Jwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("iso_stu4_zz"), "ROLE_STUDENT");

        Department cseDept = departmentRepository.findByCode("CSE").orElseThrow();
        User fac5u = userRepository.save(new User("iso_fac5_zz", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_FACULTY, "iso_f5@test.edu", true));
        Teacher fac5 = new Teacher("ISO_EMP_5", "Third", "Faculty", "f5p@test.edu", "f5@test.edu", "9000000005", "", "CC", cseDept, fac5u);
        fac5.setDisplayName("Prof. Third Faculty");
        fac5 = teacherRepository.save(fac5);

        String initialPayload = """
            {
              "section": "II ZZT C",
              "semester": 4,
              "academicYear": "2026-2027",
              "grid": {
                "Monday": { "P1": "PS, Ms. SemThree Faculty, SF 05" },
                "Tuesday": { "P2": "OS, Dr. SemFour Faculty, SF 05" }
              }
            }
            """;
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(initialPayload))
                .andExpect(status().isOk());

        periodNotificationRepository.deleteAll();

        // Update ONLY Tuesday P2 (Dr. SemFour Faculty -> Prof. Third Faculty); Monday P1 stays unchanged for Ms. SemThree Faculty
        String updatedPayload = """
            {
              "section": "II ZZT C",
              "semester": 4,
              "academicYear": "2026-2027",
              "grid": {
                "Monday": { "P1": "PS, Ms. SemThree Faculty, SF 05" },
                "Tuesday": { "P2": "CC, Prof. Third Faculty, SF 05" }
              }
            }
            """;
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatedPayload))
                .andExpect(status().isOk());

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        List<PeriodNotification> allToday = periodNotificationRepository.findByDate(today);

        // 1. Class notification for II ZZT C today
        assertThat(allToday).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("class_tt_update");
            assertThat(n.getSectionName()).isEqualTo("II ZZT C");
            assertThat(n.getReason()).contains("II ZZT C").contains("updated today");
        });

        // 2. Affected faculty (iso_fac4_zz removed from Tue P2, iso_fac5_zz assigned Tue P2) are notified
        assertThat(allToday).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("admin_faculty_tt_change");
            assertThat(n.getOriginalFaculty()).isEqualTo("iso_fac4_zz");
            assertThat(n.getReason()).contains("II ZZT C").contains("Removed Tue P2");
        });
        assertThat(allToday).anySatisfy(n -> {
            assertThat(n.getSource()).isEqualTo("admin_faculty_tt_change");
            assertThat(n.getOriginalFaculty()).isEqualTo("iso_fac5_zz");
            assertThat(n.getReason()).contains("II ZZT C").contains("Assigned Tue P2");
        });

        // 3. Unaffected faculty (iso_fac3_zz whose Mon P1 did not change) is NOT notified
        assertThat(allToday).noneSatisfy(n ->
                assertThat(n.getOriginalFaculty()).isEqualTo("iso_fac3_zz"));

        // 4. Past-dated notifications (yesterday -> after end of that day) are excluded from API
        PeriodNotification expiredNotif = new PeriodNotification();
        expiredNotif.setDate(today.minusDays(1));
        expiredNotif.setDay("Monday");
        expiredNotif.setPeriodIndex(0);
        expiredNotif.setSectionName("II ZZT C");
        expiredNotif.setSource("class_tt_update");
        expiredNotif.setReason("EXPIRED_YESTERDAY_CLASS_TT");
        periodNotificationRepository.save(expiredNotif);

        mockMvc.perform(get("/api/operations/period-notifications")
                        .header("Authorization", "Bearer " + stu4Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].reason", not(hasItem(containsString("EXPIRED_YESTERDAY_CLASS_TT")))))
                .andExpect(jsonPath("$[*].source", hasItem("class_tt_update")));
    }

    @Test
    void sanitizesOcrFacultyAndVenueNoiseAndSeparatesCoeVenueFromFaculty() throws Exception {
        String adminJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(adminUser.getUsername()), "ROLE_ADMIN");

        String noisyPayload = """
            {
              "section": "II ZZT C",
              "semester": 4,
              "academicYear": "2026-2027",
              "courseCatalog": [
                { "shortName": "OS", "subjectCode": "U23CB401", "title": "Operating Systems", "faculty": "Ms.J.KeemhkaAP", "venue": "sos" },
                { "shortName": "OS LAB", "subjectCode": "U23CB451", "title": "Operating Systems Laboratory", "faculty": "gg", "venue": "Full Stack Lab" },
                { "shortName": "CoE", "subjectCode": "CoE", "title": "Centres of Excellence", "faculty": "peal", "venue": "Respective COE" }
              ],
              "grid": {
                "Monday": {
                  "P1": "OS, Ms.J.KeemhkaAP, sos",
                  "P2": "FSD, Ms. SemThree Faculty, SF 05 EE eos",
                  "P3": "CN, Ms. SemThree Faculty, SF 05 )",
                  "P4": "OS LAB, gg, Full Stack Lab",
                  "P5": "CoE, Respective COE Lab",
                  "P6": "CoE, peal"
                }
              }
            }
            """;
        mockMvc.perform(post("/api/timetable/save-manual")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(noisyPayload))
                .andExpect(status().isOk());

        // No fake teachers ("peal", "gg", "Ms.J.KeemhkaAP") created
        List<Teacher> teachers = teacherRepository.findAll();
        assertThat(teachers).noneSatisfy(t -> {
            String full = (t.getDisplayName() + " " + t.getName()).toLowerCase();
            assertThat(full).containsAnyOf("peal", "keemhka");
        });

        List<TimetableEntry> saved = timetableRepository.findBySectionId(sec2CseC.getId()).stream()
                .filter(e -> Integer.valueOf(4).equals(e.getSemester()))
                .toList();
        assertThat(saved).anySatisfy(e -> {
            assertThat(e.getSubject().getSubjectName()).isEqualTo("OS");
            assertThat(e.getAssignedFaculty()).isEqualTo("Ms.J.Keerthika");
            assertThat(e.getAssignedVenue()).isEqualTo("SF 05");
        });
        assertThat(saved).anySatisfy(e -> {
            assertThat(e.getSubject().getSubjectName()).isEqualTo("FSD");
            assertThat(e.getAssignedVenue()).isEqualTo("SF 05");
        });
        assertThat(saved).anySatisfy(e -> {
            assertThat(e.getSubject().getSubjectName()).isEqualTo("CN");
            assertThat(e.getAssignedVenue()).isEqualTo("SF 05");
        });
        assertThat(saved).anySatisfy(e -> {
            assertThat(e.getSubject().getSubjectName()).isEqualTo("OS LAB");
            assertThat(e.getAssignedFaculty()).isEqualTo("-");
            assertThat(e.getAssignedVenue()).isEqualTo("Full Stack Lab");
        });
        assertThat(saved).filteredOn(e -> "CoE".equalsIgnoreCase(e.getSubject().getSubjectName()))
                .allSatisfy(e -> {
                    assertThat(e.getAssignedFaculty()).isEqualTo("-");
                    assertThat(e.getAssignedVenue()).isEqualTo("Respective COE Lab");
                });

        mockMvc.perform(get("/api/operations/tt-suggestions")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venues[*].label", not(hasItem(anyOf(equalTo("sos"), equalTo("gg"), equalTo("peal"), equalTo("SF 05 EE eos"), equalTo("SF 05 )"))))))
                .andExpect(jsonPath("$.venues[*].label", hasItem("Respective COE Lab")));
    }
}
