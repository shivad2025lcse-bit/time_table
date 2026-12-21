package com.smarttimetable.student.controller;

import com.smarttimetable.student.dto.QuizCreateRequest;
import com.smarttimetable.student.dto.QuizSubmitRequest;
import com.smarttimetable.student.entity.Quiz;
import com.smarttimetable.student.entity.QuizQuestion;
import com.smarttimetable.student.entity.QuizRetestRequest;
import com.smarttimetable.student.entity.QuizSubmission;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.entity.StudentAnswer;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.student.service.QuizService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.smarttimetable.student.service.AiQuizGeneratorService;
import com.smarttimetable.student.service.QuizVisibilityService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/quizzes")
@CrossOrigin(origins = "*")
public class QuizController {

    @Autowired
    private QuizService quizService;

    @Autowired
    private AiQuizGeneratorService aiQuizGeneratorService;

    @Autowired
    private QuizVisibilityService quizVisibilityService;

    @Autowired
    private com.smarttimetable.student.repository.QuizRepository quizRepository;

    @Autowired
    private com.smarttimetable.student.repository.StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserRepository userRepository;

    private Teacher resolveTeacherActor(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) return null;
        User user = userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null);
        if (user != null) {
            Optional<Teacher> byUid = teacherRepository.findByUserId(user.getId());
            if (byUid.isPresent()) return byUid.get();
        }
        return teacherRepository.findByEmployeeId(authentication.getName()).orElse(null);
    }

    private static boolean isFacultyOnly(Authentication authentication) {
        if (authentication == null) return false;
        boolean hasFaculty = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_FACULTY".equals(a.getAuthority()));
        boolean hasAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return hasFaculty && !hasAdmin;
    }

    private static String formatTeacherName(Teacher t) {
        if (t == null) return "Assigned Faculty";
        if (t.getDisplayName() != null && !t.getDisplayName().isBlank()) return t.getDisplayName().trim();
        String full = ((t.getFirstName() != null ? t.getFirstName() : "") + " "
                + (t.getLastName() != null ? t.getLastName() : "")).trim();
        return full.isEmpty() ? "Assigned Faculty" : full;
    }

    private static boolean isStudentOnly(Authentication authentication) {
        if (authentication == null) return false;
        boolean hasStudent = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_STUDENT".equals(a.getAuthority()));
        boolean hasPrivileged = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_FACULTY".equals(a.getAuthority()));
        return hasStudent && !hasPrivileged;
    }

    @GetMapping("/visibility")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<Map<String, Object>> getQuizVisibility() {
        return ResponseEntity.ok(quizVisibilityService.getVisibilitySnapshot());
    }

    @GetMapping("/visibility/student")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, Object>> getStudentQuizVisibility(
            Authentication authentication,
            @RequestParam(required = false) Long sectionId) {
        return ResponseEntity.ok(quizVisibilityService.getStudentQuizVisibility(authentication, sectionId));
    }

    @PutMapping("/visibility/section/{sectionId}")
    @PreAuthorize("hasAnyAuthority('ROLE_FACULTY', 'ROLE_ADMIN')")
    public ResponseEntity<?> updateSectionQuizVisibility(
            @PathVariable Long sectionId,
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        boolean enabled = body != null && Boolean.parseBoolean(String.valueOf(body.get("enabled")));
        String actor = authentication != null ? authentication.getName() : "system";
        try {
            return ResponseEntity.ok(quizVisibilityService.setSectionQuizEnabled(sectionId, enabled, actor));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }
    }

    @PutMapping("/visibility/global")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> updateGlobalQuizVisibility(
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        boolean enabled = body != null && Boolean.parseBoolean(String.valueOf(body.get("enabled")));
        String actor = authentication != null ? authentication.getName() : "admin";
        return ResponseEntity.ok(quizVisibilityService.setGlobalQuizEnabled(enabled, actor));
    }

    @PutMapping("/visibility/all")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> updateAllClassesQuizVisibility(
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        boolean enabled = body != null && Boolean.parseBoolean(String.valueOf(body.get("enabled")));
        String actor = authentication != null ? authentication.getName() : "admin";
        return ResponseEntity.ok(quizVisibilityService.setAllSectionsQuizEnabled(enabled, actor));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> createQuiz(@RequestBody QuizCreateRequest request, Authentication authentication) {
        try {
            Long effectiveTeacherId = request.teacherId;
            if (isFacultyOnly(authentication)) {
                Teacher actor = resolveTeacherActor(authentication);
                if (actor != null) {
                    effectiveTeacherId = actor.getId();
                }
            }
            Quiz quiz = quizService.createQuiz(request.sectionId, effectiveTeacherId, request);
            return ResponseEntity.ok(quiz);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error: " + e.getMessage());
        }
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> generateQuestions(@RequestBody Map<String, Object> request) {
        try {
            String topic = request.get("topic") != null ? request.get("topic").toString().trim() : "";
            String notes = request.get("notes") != null ? request.get("notes").toString() : "";
            String difficulty = String.valueOf(request.getOrDefault("difficulty", "Medium"));
            String type = String.valueOf(request.getOrDefault("type", "MCQ"));
            int count = 5;
            Object rawCount = request.get("count");
            if (rawCount != null && !rawCount.toString().isBlank()) {
                count = Integer.parseInt(rawCount.toString().trim());
            }
            String provider = request.get("provider") != null ? request.get("provider").toString() : "AUTO";
            String apiKey = request.get("apiKey") != null ? request.get("apiKey").toString() : "";
            String model = request.get("model") != null ? request.get("model").toString() : "";
            List<String> excludeQuestions = request.get("excludeQuestions") instanceof List<?> rawExclude
                    ? rawExclude.stream().filter(java.util.Objects::nonNull).map(String::valueOf).toList()
                    : java.util.Collections.emptyList();
            Long sectionId = null;
            Object rawSec = request.get("sectionId");
            if (rawSec != null && !rawSec.toString().isBlank()) {
                try { sectionId = Long.parseLong(rawSec.toString().trim()); } catch (NumberFormatException ignored) { /* ignored */ }
            }

            AiQuizGeneratorService.GenerationResult result = aiQuizGeneratorService.generateQuestionsWithMeta(
                    topic, notes, difficulty, type, count, provider, apiKey, model, excludeQuestions, sectionId);
            java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("questions", result.questions());
            body.put("providerUsed", result.providerUsed());
            body.put("modelUsed", result.modelUsed());
            body.put("difficultyApplied", result.difficultyApplied());
            body.put("usedExternalAi", result.usedExternalAi());
            body.put("uniqueCount", result.questions().size());
            body.put("duplicatesFiltered", result.duplicatesFiltered());
            body.put("warning", result.warning() != null ? result.warning() : "");
            return ResponseEntity.ok(body);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() != null ? e.getMessage() : "AI generation failed"));
        }
    }

    @GetMapping("/section/{sectionId}")
    public ResponseEntity<?> getQuizzesBySection(@PathVariable Long sectionId, Authentication authentication) {
        if (isStudentOnly(authentication)) {
            Student me = resolveStudentActor(authentication);
            if (me == null || me.getSection() == null || !me.getSection().getId().equals(sectionId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "You can only access quizzes for your assigned class."));
            }
            if (!quizVisibilityService.isQuizVisibleForSection(sectionId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Quiz access is currently disabled for your class."));
            }
            List<Quiz> rawQuizzes = quizService.getQuizzesBySection(sectionId);
            List<Map<String, Object>> sanitized = new ArrayList<>();
            for (Quiz q : rawQuizzes) {
                Map<String, Object> qm = new java.util.LinkedHashMap<>();
                qm.put("id", q.getId());
                qm.put("title", q.getTitle());
                qm.put("subjectName", q.getSubjectName());
                qm.put("topic", q.getTopic());
                qm.put("difficulty", q.getDifficulty());
                qm.put("durationMinutes", q.getDurationMinutes());
                qm.put("passingPercentage", q.getPassingPercentage());
                qm.put("createdAt", q.getCreatedAt());
                Map<String, Object> secInfo = new java.util.LinkedHashMap<>();
                if (q.getSection() != null) {
                    secInfo.put("id", q.getSection().getId());
                    secInfo.put("sectionName", q.getSection().getSectionName());
                }
                qm.put("section", q.getSection() != null ? secInfo : null);
                Map<String, Object> teacherInfo = new java.util.LinkedHashMap<>();
                if (q.getTeacher() != null) {
                    teacherInfo.put("id", q.getTeacher().getId());
                    teacherInfo.put("name", q.getTeacher().getName());
                    teacherInfo.put("displayName", q.getTeacher().getDisplayName());
                }
                qm.put("teacher", q.getTeacher() != null ? teacherInfo : null);
                List<Map<String, Object>> qs = new ArrayList<>();
                if (q.getQuestions() != null) {
                    for (QuizQuestion qq : q.getQuestions()) {
                        Map<String, Object> qqm = new java.util.LinkedHashMap<>();
                        qqm.put("id", qq.getId());
                        qqm.put("questionText", qq.getQuestionText());
                        qqm.put("type", qq.getType());
                        qqm.put("options", qq.getOptions());
                        qqm.put("marks", qq.getMarks());
                        qqm.put("topicConcept", qq.getTopicConcept());
                        qqm.put("difficulty", qq.getDifficulty());
                        qs.add(qqm);
                    }
                }
                qm.put("questions", qs);
                qm.put("assignedTeacherName", formatTeacherName(q.getTeacher()));
                qm.putAll(quizService.getStudentQuizAttemptState(q.getId(), me.getId()));
                sanitized.add(qm);
            }
            return ResponseEntity.ok(sanitized);
        }
        return ResponseEntity.ok(quizService.getQuizzesBySection(sectionId));
    }

    private Student resolveStudentActor(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) return null;
        return userRepository.findByUsernameIgnoreCase(authentication.getName())
                .flatMap(u -> studentRepository.findByUserId(u.getId()))
                .orElse(null);
    }

    @GetMapping("/teacher/{teacherId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<Quiz>> getQuizzesByTeacher(@PathVariable Long teacherId) {
        return ResponseEntity.ok(quizService.getQuizzesByTeacher(teacherId));
    }

    @PostMapping("/{quizId}/submit")
    public ResponseEntity<?> submitQuiz(@PathVariable Long quizId, @RequestBody QuizSubmitRequest request, Authentication authentication) {
        try {
            if (request == null || request.answers == null) {
                return ResponseEntity.badRequest().body("Error: Quiz answers are required.");
            }
            Long targetStudentId = request.studentId;
            if (isStudentOnly(authentication)) {
                Student me = resolveStudentActor(authentication);
                if (me == null || (targetStudentId != null && !me.getId().equals(targetStudentId))) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body("Students can only submit quizzes for their own account.");
                }
                targetStudentId = me.getId();
                Quiz quiz = quizRepository.findById(quizId).orElse(null);
                Long secId = (quiz != null && quiz.getSection() != null) ? quiz.getSection().getId() : null;
                if (secId != null && (me.getSection() == null || !secId.equals(me.getSection().getId()))) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body("Students can only submit quizzes assigned to their own class.");
                }
                if (!quizVisibilityService.isQuizVisibleForSection(secId)) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body("Quiz access is currently disabled for your class.");
                }
            } else if (targetStudentId == null) {
                return ResponseEntity.badRequest().body("Error: studentId is required.");
            }
            List<StudentAnswer> answers = new ArrayList<>();
            for (QuizSubmitRequest.AnswerDto dto : request.answers) {
                StudentAnswer sa = new StudentAnswer();
                QuizQuestion qq = new QuizQuestion();
                qq.setId(dto.questionId);
                sa.setQuestion(qq);
                sa.setAnswerText(dto.answerText);
                answers.add(sa);
            }
            QuizSubmission submission = quizService.submitQuiz(quizId, targetStudentId, answers);
            return ResponseEntity.ok(submission);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", ex.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error: " + (e.getMessage() != null ? e.getMessage() : "Submission failed."));
        }
    }

    @PostMapping("/{quizId}/retest-request")
    @PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> requestQuizRetest(
            @PathVariable Long quizId,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication) {
        try {
            Long targetStudentId = null;
            if (body != null && body.get("studentId") != null && !String.valueOf(body.get("studentId")).isBlank()) {
                try { targetStudentId = Long.parseLong(String.valueOf(body.get("studentId")).trim()); } catch (NumberFormatException ignored) { /* ignored */ }
            }
            if (isStudentOnly(authentication)) {
                Student me = resolveStudentActor(authentication);
                if (me == null) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Student profile not found."));
                }
                targetStudentId = me.getId();
                Quiz quiz = quizRepository.findById(quizId).orElse(null);
                Long secId = (quiz != null && quiz.getSection() != null) ? quiz.getSection().getId() : null;
                if (secId != null && !quizVisibilityService.isQuizVisibleForSection(secId)) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Quiz access is currently disabled for your class."));
                }
            }
            if (targetStudentId == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Student ID is required."));
            }
            String reason = (body != null && body.get("reason") != null) ? String.valueOf(body.get("reason")) : "";
            QuizRetestRequest created = quizService.requestRetest(quizId, targetStudentId, reason);
            return ResponseEntity.ok(Map.of(
                    "id", created.getId(),
                    "status", created.getStatus(),
                    "assignedTeacherName", formatTeacherName(created.getTeacher()),
                    "message", "Retest request sent to " + formatTeacherName(created.getTeacher()) + "."
            ));
        } catch (IllegalStateException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Could not submit retest request."));
        }
    }

    @GetMapping("/retest-requests/faculty")
    @PreAuthorize("hasAnyAuthority('ROLE_FACULTY', 'ROLE_ADMIN')")
    public ResponseEntity<?> getMyFacultyRetestRequests(Authentication authentication) {
        return getFacultyRetestRequests(null, authentication);
    }

    @GetMapping("/retest-requests/faculty/{teacherId}")
    @PreAuthorize("hasAnyAuthority('ROLE_FACULTY', 'ROLE_ADMIN')")
    public ResponseEntity<?> getFacultyRetestRequests(
            @PathVariable(required = false) Long teacherId,
            Authentication authentication) {
        Teacher me = resolveTeacherActor(authentication);
        if (isFacultyOnly(authentication)) {
            if (me == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Faculty profile not resolved."));
            }
            if (teacherId != null && !me.getId().equals(teacherId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Only the assigning faculty can view their retest requests."));
            }
            return ResponseEntity.ok(quizService.getRetestRequestsForTeacher(me.getId()));
        }
        Long targetId = teacherId != null ? teacherId : (me != null ? me.getId() : null);
        return ResponseEntity.ok(quizService.getRetestRequestsForTeacher(targetId));
    }

    @PostMapping("/retest-requests/{requestId}/respond")
    @PreAuthorize("hasAnyAuthority('ROLE_FACULTY', 'ROLE_ADMIN')")
    public ResponseEntity<?> respondToRetestRequest(
            @PathVariable Long requestId,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication) {
        try {
            Teacher me = resolveTeacherActor(authentication);
            if (me == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Only the assigning faculty account can accept or decline retest requests."));
            }
            boolean approve = body != null && Boolean.parseBoolean(String.valueOf(body.get("approve")));
            QuizRetestRequest updated = quizService.respondToRetestRequest(requestId, me.getId(), approve, formatTeacherName(me));
            return ResponseEntity.ok(Map.of(
                    "id", updated.getId(),
                    "status", updated.getStatus(),
                    "respondedAt", updated.getRespondedAt() != null ? updated.getRespondedAt().toString() : "",
                    "message", approve ? "Retest approved! Student can now retake the quiz once." : "Retest request declined."
            ));
        } catch (SecurityException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Unable to update retest request."));
        }
    }

    @GetMapping("/{quizId}/results")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<QuizSubmission>> getResults(@PathVariable Long quizId) {
        return ResponseEntity.ok(quizService.getResultsForQuiz(quizId));
    }

    @GetMapping("/{quizId}/results/weak")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<QuizSubmission>> getWeakStudents(@PathVariable Long quizId) {
        return ResponseEntity.ok(quizService.getWeakStudentsForQuiz(quizId));
    }

    @DeleteMapping("/{quizId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> deleteQuiz(@PathVariable Long quizId) {
        try {
            quizService.deleteQuiz(quizId);
            return ResponseEntity.ok("Quiz deleted successfully.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error: " + (e.getMessage() != null ? e.getMessage() : "Delete failed."));
        }
    }

    @DeleteMapping("/submission/{submissionId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> deleteQuizSubmission(@PathVariable Long submissionId) {
        try {
            quizService.deleteQuizSubmission(submissionId);
            return ResponseEntity.ok(Map.of("message", "History deleted successfully."));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Delete failed."));
        }
    }

    // Faculty: get all submissions for a quiz (full student details for analytics)
    @GetMapping("/{quizId}/submissions")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<QuizSubmission>> getSubmissions(@PathVariable Long quizId) {
        return ResponseEntity.ok(quizService.getResultsForQuiz(quizId));
    }

    // Student: check if they already submitted a specific quiz
    @GetMapping("/{quizId}/submission/{studentId}")
    public ResponseEntity<?> getMySubmission(@PathVariable Long quizId, @PathVariable Long studentId, Authentication authentication) {
        if (isStudentOnly(authentication)) {
            Student me = resolveStudentActor(authentication);
            if (me == null || !me.getId().equals(studentId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
            }
        }
        return quizService.getSubmissionForStudent(quizId, studentId)
            .<ResponseEntity<?>>map(ResponseEntity::ok)
            .orElse(ResponseEntity.noContent().build());
    }

    // Student: view entire quiz history with answers
    @GetMapping("/student/{studentId}/history")
    public ResponseEntity<?> getStudentQuizHistory(@PathVariable Long studentId, Authentication authentication) {
        if (isStudentOnly(authentication)) {
            Student me = resolveStudentActor(authentication);
            if (me == null || !me.getId().equals(studentId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Students can only view their own quiz history."));
            }
            Long secId = me.getSection() != null ? me.getSection().getId() : null;
            if (!quizVisibilityService.isQuizVisibleForSection(secId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Quiz access is currently disabled for your class."));
            }
        }
        return ResponseEntity.ok(quizService.getStudentQuizHistory(studentId));
    }


}
