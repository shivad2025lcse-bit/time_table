package com.smarttimetable;

import com.smarttimetable.admin.entity.Course;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.common.security.JwtUtil;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.student.dto.QuizCreateRequest;
import com.smarttimetable.student.entity.Quiz;
import com.smarttimetable.student.entity.QuizQuestion;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.entity.StudentAnswer;
import com.smarttimetable.student.repository.QuizRetestRequestRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.student.service.AiEvaluationService;
import com.smarttimetable.student.service.AiQuizGeneratorService;
import com.smarttimetable.student.service.QuizService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AiQuizGeneratorAgentTests {

    @Autowired private AiQuizGeneratorService aiQuizGeneratorService;
    @Autowired private AiEvaluationService aiEvaluationService;
    @Autowired private QuizService quizService;
    @Autowired private MockMvc mockMvc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private UserDetailsService userDetailsService;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private CourseRepository courseRepository;
    @Autowired private SectionRepository sectionRepository;
    @Autowired private TeacherRepository teacherRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private QuizRetestRequestRepository retestRequestRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void generatesDistinctZeroRepeatQuestionsAcrossLargeAndConsecutiveBatches() {
        // Large 18-question request on Operating Systems should have 0 repeated or paraphrased stems
        AiQuizGeneratorService.GenerationResult batch1 = aiQuizGeneratorService.generateQuestionsWithMeta(
                "Operating Systems", "", "Medium", "MCQ", 12, "BUILT_IN", "", "", List.of());

        assertThat(batch1.questions()).hasSize(12);
        Set<String> stems1 = new HashSet<>();
        for (QuizQuestion q : batch1.questions()) {
            assertThat(q.getQuestionText()).isNotBlank();
            assertThat(q.getOptions().split(",")).hasSize(4);
            assertThat(Arrays.asList(q.getOptions().split(","))).contains(q.getCorrectAnswer());
            assertThat(stems1.add(q.getQuestionText().trim().toLowerCase(Locale.ROOT))).isTrue();
        }

        // Consecutive call for the same topic/difficulty must NOT recycle batch 1 stems
        AiQuizGeneratorService.GenerationResult batch2 = aiQuizGeneratorService.generateQuestionsWithMeta(
                "Operating Systems", "", "Medium", "MCQ", 6, "BUILT_IN", "", "", List.of());

        assertThat(batch2.questions()).hasSize(6);
        for (QuizQuestion q : batch2.questions()) {
            assertThat(stems1).doesNotContain(q.getQuestionText().trim().toLowerCase(Locale.ROOT));
        }
    }

    @Test
    void usesWordBoundaryTopicMatchingAndSupportsMixedBloomDifficulty() {
        // "DevOps CI/CD" contains "os" letters in DevOps but must route to Software Engineering/DevOps, NOT OS Scheduling/TLB
        AiQuizGeneratorService.GenerationResult devopsRes = aiQuizGeneratorService.generateQuestionsWithMeta(
                "DevOps CI/CD", "", "Easy", "MCQ", 5, "BUILT_IN", "", "", List.of());
        assertThat(devopsRes.questions()).hasSize(5);
        String devopsJoined = devopsRes.questions().stream()
                .map(QuizQuestion::getTopicConcept)
                .collect(Collectors.joining(" "))
                .toLowerCase(Locale.ROOT);
        assertThat(devopsJoined).doesNotContain("paging");
        assertThat(devopsJoined).doesNotContain("coffman");

        // Mixed difficulty mixes Easy (5), Medium (10), and Hard (15) across a 6-question quiz
        AiQuizGeneratorService.GenerationResult mixedRes = aiQuizGeneratorService.generateQuestionsWithMeta(
                "Cloud Computing", "", "Mixed", "MCQ", 6, "BUILT_IN", "", "", List.of());
        assertThat(mixedRes.questions()).hasSize(6);
        assertThat(mixedRes.questions().stream().map(QuizQuestion::getDifficulty).collect(Collectors.toSet()))
                .containsExactlyInAnyOrder("Easy", "Medium", "Hard");
        assertThat(mixedRes.questions().stream().map(QuizQuestion::getMarks).collect(Collectors.toSet()))
                .containsExactlyInAnyOrder(5, 10, 15);
    }

    @Test
    void deduplicatesQuizCreationAndExcludesSavedQuestionsInGenerateEndpoint() throws Exception {
        User facUser = userRepository.save(new User("quiz_agent_fac", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_FACULTY, "qaf@test.edu", true));
        Department dept = departmentRepository.findByCode("CSE")
                .orElseGet(() -> departmentRepository.save(new Department("CSE", "CSE")));
        Course course = courseRepository.findByCode("BTECH-CSE")
                .orElseGet(() -> courseRepository.save(new Course("BTECH-CSE", "B.Tech CSE", dept)));
        Section sec = sectionRepository.findBySectionName("II QAZ A")
                .orElseGet(() -> sectionRepository.save(new Section("II QAZ A", course, 3, 60)));
        Teacher teacher = new Teacher();
        teacher.setEmployeeId("EMP_QAZ_1");
        teacher.setFirstName("QuizAgent");
        teacher.setLastName("Fac");
        teacher.setDisplayName("Dr. QuizAgent Fac");
        teacher.setPersonalEmail("qafp@test.edu");
        teacher.setCollegeEmail("qaf@test.edu");
        teacher.setDepartment(dept);
        teacher.setUser(facUser);
        teacher = teacherRepository.save(teacher);

        // Saving a quiz with duplicate questions removes duplicate stems cleanly
        QuizCreateRequest req = new QuizCreateRequest();
        req.sectionId = sec.getId();
        req.teacherId = teacher.getId();
        req.title = "Networks Agent Check";
        req.subjectName = "Computer Networks";
        req.topic = "Computer Networks";
        req.difficulty = "Easy";

        QuizCreateRequest.QuestionDto q1 = new QuizCreateRequest.QuestionDto();
        q1.questionText = "Which OSI layer is responsible for logical IP addressing and packet routing across heterogeneous networks?";
        q1.type = "MCQ";
        q1.options = "Network Layer (Layer 3),Physical Layer (Layer 1),Data Link Layer (Layer 2),Presentation Layer (Layer 6)";
        q1.correctAnswer = "Network Layer (Layer 3)";
        q1.marks = 5;
        q1.topicConcept = "OSI Model";
        q1.difficulty = "Easy";

        QuizCreateRequest.QuestionDto qDup = new QuizCreateRequest.QuestionDto();
        qDup.questionText = "  Which OSI layer is responsible for logical IP addressing and packet routing across heterogeneous networks? ";
        qDup.type = "MCQ";
        qDup.options = q1.options;
        qDup.correctAnswer = q1.correctAnswer;
        qDup.marks = 5;
        qDup.topicConcept = "OSI Model";
        qDup.difficulty = "Easy";

        req.questions = List.of(q1, qDup);
        Quiz saved = quizService.createQuiz(sec.getId(), teacher.getId(), req);
        assertThat(saved.getQuestions()).hasSize(1);

        // Endpoint returns uniqueCount + does not regenerate the saved question or its paraphrase
        String facJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(facUser.getUsername()), "ROLE_FACULTY");
        String genPayload = """
            {
              "topic": "Computer Networks",
              "difficulty": "Easy",
              "type": "MCQ",
              "count": 4,
              "provider": "BUILT_IN",
              "sectionId": %d,
              "excludeQuestions": [
                "Which Transport Layer protocol provides reliable, ordered, connection-oriented byte streams?"
              ]
            }
            """.formatted(sec.getId());

        String respJson = mockMvc.perform(post("/api/quizzes/generate")
                        .header("Authorization", "Bearer " + facJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(genPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uniqueCount").value(4))
                .andReturn().getResponse().getContentAsString();

        assertThat(respJson).doesNotContain("heterogeneous networks");
        assertThat(respJson).doesNotContain("connection-oriented byte streams");
    }

    @Test
    void generates100To200UniqueVerifiedQuestionsForBothKnownAndArbitrarySubjects() {
        var cloudResult = aiQuizGeneratorService.generateQuestionsWithMeta(
                "Cloud Computing", "INTRO", "Medium", "MCQ", 100, "BUILT_IN", "", "", List.of());

        assertThat(cloudResult.questions()).hasSize(100);
        Set<String> cloudStems = cloudResult.questions().stream()
                .map(q -> q.getQuestionText().trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        assertThat(cloudStems).hasSize(100);
        for (QuizQuestion q : cloudResult.questions()) {
            List<String> opts = Arrays.stream(q.getOptions().split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .toList();
            assertThat(opts).hasSize(4);
            assertThat(new HashSet<>(opts)).hasSize(4);
            assertThat(opts).contains(q.getCorrectAnswer());
        }

        var quantumResult = aiQuizGeneratorService.generateQuestionsWithMeta(
                "Quantum Computing", "", "Mixed", "MCQ", 200, "BUILT_IN", "", "", List.of());

        assertThat(quantumResult.questions()).hasSize(200);
        Set<String> quantumStems = quantumResult.questions().stream()
                .map(q -> q.getQuestionText().trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        assertThat(quantumStems).hasSize(200);
        for (QuizQuestion q : quantumResult.questions()) {
            List<String> opts = Arrays.stream(q.getOptions().split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .toList();
            assertThat(opts).hasSize(4);
            assertThat(new HashSet<>(opts)).hasSize(4);
            assertThat(opts).contains(q.getCorrectAnswer());
        }
    }

    @Test
    void formatsConciseTopicBasedWeaknessSummaryForFailingStudents() {
        QuizQuestion q1 = new QuizQuestion();
        q1.setTopicConcept("Core Fundamentals");
        q1.setQuestionText("Which data structure follows LIFO (Last In First Out) order?");

        QuizQuestion q2 = new QuizQuestion();
        q2.setTopicConcept("Core Fundamentals");
        q2.setQuestionText("What is the worst-case time complexity of Binary Search? [Add gemini.api.key in application.properties for real AI questions]");

        QuizQuestion q3 = new QuizQuestion();
        q3.setTopicConcept("Core Fundamentals");
        q3.setQuestionText("Which pitfall happens in Binary Search overflow?");

        StudentAnswer a1 = new StudentAnswer();
        a1.setQuestion(q1);
        a1.setIsCorrect(false);
        StudentAnswer a2 = new StudentAnswer();
        a2.setQuestion(q2);
        a2.setIsCorrect(false);
        StudentAnswer a3 = new StudentAnswer();
        a3.setQuestion(q3);
        a3.setIsCorrect(false);

        String summary = aiEvaluationService.analyzeWeakness(List.of(a1, a2, a3));
        assertThat(summary).contains("Weak Topics:");
        assertThat(summary).contains("Binary Search (2 missed)");
        assertThat(summary).contains("Stack / LIFO (1 missed)");
        assertThat(summary).contains("Teaching Method:");
        assertThat(summary).doesNotContain("Add gemini.api.key");
        assertThat(summary).doesNotContain("The student seems to struggle with the following concepts");
    }

    @Test
    void enforcesSingleAttemptAndAssigningFacultyOnlyRetestApproval() throws Exception {
        Department dept = departmentRepository.findByCode("CSE")
                .orElseGet(() -> departmentRepository.save(new Department("CSE", "CSE")));
        Course course = courseRepository.findByCode("BTECH-CSE")
                .orElseGet(() -> courseRepository.save(new Course("BTECH-CSE", "B.Tech CSE", dept)));
        Section sec = sectionRepository.findBySectionName("II RETEST A")
                .orElseGet(() -> sectionRepository.save(new Section("II RETEST A", course, 3, 60)));

        User facAUser = userRepository.save(new User("retest_fac_a", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_FACULTY, "rfa@test.edu", true));
        Teacher facA = new Teacher();
        facA.setEmployeeId("EMP_RFA_1");
        facA.setFirstName("Alpha");
        facA.setLastName("Assigner");
        facA.setDisplayName("Dr. Alpha Assigner");
        facA.setPersonalEmail("rfap@test.edu");
        facA.setCollegeEmail("rfa@test.edu");
        facA.setDepartment(dept);
        facA.setUser(facAUser);
        facA = teacherRepository.save(facA);

        User facBUser = userRepository.save(new User("retest_fac_b", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_FACULTY, "rfb@test.edu", true));
        Teacher facB = new Teacher();
        facB.setEmployeeId("EMP_RFB_2");
        facB.setFirstName("Beta");
        facB.setLastName("Other");
        facB.setDisplayName("Mr. Beta Other");
        facB.setPersonalEmail("rfbp@test.edu");
        facB.setCollegeEmail("rfb@test.edu");
        facB.setDepartment(dept);
        facB.setUser(facBUser);
        teacherRepository.save(facB);

        User stuUser = userRepository.save(new User("retest_stu_1", passwordEncoder.encode("pass123"), "pass123", Role.ROLE_STUDENT, "rstu@test.edu", true));
        Student stu = new Student();
        stu.setRegisterNumber("25CS999");
        stu.setFirstName("Retest");
        stu.setLastName("Student");
        stu.setEmail("rstu@test.edu");
        stu.setCollegeEmail("rstu@test.edu");
        stu.setDepartment(dept);
        stu.setCourse(course);
        stu.setSection(sec);
        stu.setSemester(3);
        stu.setUser(stuUser);
        stu = studentRepository.save(stu);

        QuizCreateRequest req = new QuizCreateRequest();
        req.sectionId = sec.getId();
        req.teacherId = facA.getId();
        req.title = "Single Attempt Lock Quiz";
        req.subjectName = "DSA";
        req.topic = "Stacks";
        req.difficulty = "Easy";
        QuizCreateRequest.QuestionDto q1 = new QuizCreateRequest.QuestionDto();
        q1.questionText = "Which principle governs a Stack?";
        q1.type = "MCQ";
        q1.options = "LIFO,FIFO,Random,Priority";
        q1.correctAnswer = "LIFO";
        q1.marks = 10;
        q1.topicConcept = "Stack / LIFO";
        q1.difficulty = "Easy";
        req.questions = List.of(q1);
        Quiz quiz = quizService.createQuiz(sec.getId(), facA.getId(), req);
        Long questionId = quiz.getQuestions().get(0).getId();

        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(stuUser.getUsername()), "ROLE_STUDENT");
        String facAJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(facAUser.getUsername()), "ROLE_FACULTY");
        String facBJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername(facBUser.getUsername()), "ROLE_FACULTY");

        String submitBody = """
            {"studentId": %d, "answers": [{"questionId": %d, "answerText": "FIFO"}]}
            """.formatted(stu.getId(), questionId);

        // 1st attempt succeeds
        mockMvc.perform(post("/api/quizzes/" + quiz.getId() + "/submit")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.percentage").value(0.0));

        // Immediate 2nd attempt without approval is blocked
        mockMvc.perform(post("/api/quizzes/" + quiz.getId() + "/submit")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody))
                .andExpect(status().isForbidden());

        // Student sends retest request
        String reqResp = mockMvc.perform(post("/api/quizzes/" + quiz.getId() + "/retest-request")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Need retest after revision\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();

        // Non-assigning faculty B sees empty queue and is forbidden from responding
        mockMvc.perform(get("/api/quizzes/retest-requests/faculty")
                        .header("Authorization", "Bearer " + facBJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        Long retestReqId = retestRequestRepository.findByQuizIdAndStudentIdOrderByRequestedAtDesc(quiz.getId(), stu.getId()).get(0).getId();
        mockMvc.perform(post("/api/quizzes/retest-requests/" + retestReqId + "/respond")
                        .header("Authorization", "Bearer " + facBJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isForbidden());

        // Assigning faculty A sees the request and approves it
        mockMvc.perform(get("/api/quizzes/retest-requests/faculty")
                        .header("Authorization", "Bearer " + facAJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(retestReqId))
                .andExpect(jsonPath("$[0].status").value("PENDING"));

        mockMvc.perform(post("/api/quizzes/retest-requests/" + retestReqId + "/respond")
                        .header("Authorization", "Bearer " + facAJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // Student section list shows approved retest available
        mockMvc.perform(get("/api/quizzes/section/" + sec.getId())
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].attempted").value(true))
                .andExpect(jsonPath("$[0].canAttempt").value(true))
                .andExpect(jsonPath("$[0].retestStatus").value("APPROVED"));

        // Approved retest submission succeeds once, then locks again
        String retakeBody = """
            {"studentId": %d, "answers": [{"questionId": %d, "answerText": "LIFO"}]}
            """.formatted(stu.getId(), questionId);
        mockMvc.perform(post("/api/quizzes/" + quiz.getId() + "/submit")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(retakeBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.percentage").value(100.0));

        mockMvc.perform(post("/api/quizzes/" + quiz.getId() + "/submit")
                        .header("Authorization", "Bearer " + stuJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(retakeBody))
                .andExpect(status().isForbidden());
    }

    @Test
    void exposesOwnStoredCredentialsAndSupportsFullPasswordLoginAfterReset() throws Exception {
        Department dept = departmentRepository.findByCode("CSE")
                .orElseGet(() -> departmentRepository.save(new Department("CSE", "CSE")));
        Course course = courseRepository.findByCode("BTECH-CSE")
                .orElseGet(() -> courseRepository.save(new Course("BTECH-CSE", "B.Tech CSE", dept)));
        Section sec = sectionRepository.findBySectionName("II CRED A")
                .orElseGet(() -> sectionRepository.save(new Section("II CRED A", course, 3, 60)));

        User stuUser = userRepository.save(new User("25cs888", passwordEncoder.encode("CRED1234"), "CRED1234", Role.ROLE_STUDENT, "cred@test.edu", true));
        Student stu = new Student();
        stu.setRegisterNumber("25CS888");
        stu.setFirstName("Cred");
        stu.setLastName("User");
        stu.setPhone("9876541234");
        stu.setEmail("cred@test.edu");
        stu.setCollegeEmail("cred@test.edu");
        stu.setDepartment(dept);
        stu.setCourse(course);
        stu.setSection(sec);
        stu.setSemester(3);
        stu.setUser(stuUser);
        studentRepository.save(stu);

        // Unauthenticated caller cannot read /api/auth/me/credentials
        mockMvc.perform(get("/api/auth/me/credentials"))
                .andExpect(status().isForbidden());

        // Authenticated student reads only their own stored username and password
        String stuJwt = jwtUtil.generateToken(userDetailsService.loadUserByUsername("25cs888"), "ROLE_STUDENT");
        mockMvc.perform(get("/api/auth/me/credentials")
                        .header("Authorization", "Bearer " + stuJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("25cs888"))
                .andExpect(jsonPath("$.rawPassword").value("CRED1234"));

        // Reset with mixed-case and special-character password succeeds and allows login
        mockMvc.perform(post("/api/auth/reset-password/mobile")
                        .param("username", "25cs888")
                        .param("accountType", "STUDENT")
                        .param("mobile", "9876541234")
                        .param("newPassword", "NewPass@2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"25cs888\",\"password\":\"NewPass@2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("25cs888"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }
}
