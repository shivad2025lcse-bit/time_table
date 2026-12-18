package com.smarttimetable.student.service;

import com.smarttimetable.student.entity.Quiz;
import com.smarttimetable.student.entity.QuizQuestion;
import com.smarttimetable.student.entity.QuizRetestRequest;
import com.smarttimetable.student.entity.QuizSubmission;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.entity.StudentAnswer;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.student.entity.TopicPerformance;
import com.smarttimetable.student.repository.QuizQuestionRepository;
import com.smarttimetable.student.repository.QuizRepository;
import com.smarttimetable.student.repository.QuizRetestRequestRepository;
import com.smarttimetable.student.repository.QuizSubmissionRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.student.repository.StudentAnswerRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.student.repository.TopicPerformanceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class QuizService {
    @Autowired
    private QuizRepository quizRepository;
    @Autowired
    private QuizQuestionRepository questionRepository;
    @Autowired
    private QuizSubmissionRepository submissionRepository;
    @Autowired
    private QuizRetestRequestRepository retestRequestRepository;
    @Autowired
    private StudentAnswerRepository answerRepository;
    @Autowired
    private AiEvaluationService aiEvaluationService;
    @Autowired
    private SectionRepository sectionRepository;
    @Autowired
    private TeacherRepository teacherRepository;
    @Autowired
    private StudentRepository studentRepository;
    @Autowired
    private TopicPerformanceRepository topicPerformanceRepository;

    @Transactional
    public Quiz createQuiz(Long sectionId, Long teacherId, com.smarttimetable.student.dto.QuizCreateRequest request) {
        Section section = sectionRepository.findById(sectionId).orElseThrow(() -> new RuntimeException("Section not found"));
        Teacher teacher = teacherRepository.findById(teacherId).orElseThrow(() -> new RuntimeException("Teacher not found"));
        
        Quiz quiz = new Quiz();
        quiz.setTitle(request.title);
        quiz.setSubjectName(request.subjectName);
        quiz.setTopic(request.topic);
        quiz.setDifficulty(request.difficulty);
        if (request.durationMinutes != null) quiz.setDurationMinutes(request.durationMinutes);
        if (request.passingPercentage != null) quiz.setPassingPercentage(request.passingPercentage);
        quiz.setSection(section);
        quiz.setTeacher(teacher);
        quiz = quizRepository.save(quiz);
        
        if (request.questions != null) {
            if (quiz.getQuestions() == null) {
                quiz.setQuestions(new java.util.ArrayList<>());
            }
            java.util.Set<String> seenStems = new java.util.HashSet<>();
            for (com.smarttimetable.student.dto.QuizCreateRequest.QuestionDto dto : request.questions) {
                if (dto == null || dto.questionText == null || dto.questionText.trim().isEmpty()) continue;
                String stem = AiQuizGeneratorService.normalizeStem(dto.questionText);
                if (!seenStems.add(stem)) continue;
                QuizQuestion q = new QuizQuestion();
                q.setQuestionText(dto.questionText.trim());
                q.setType(dto.type != null && !dto.type.isBlank() ? dto.type.trim() : "MCQ");
                q.setOptions(dto.options);
                q.setCorrectAnswer(dto.correctAnswer);
                q.setMarks(dto.marks != null ? dto.marks : 10);
                q.setTopicConcept(dto.topicConcept);
                q.setExplanation(dto.explanation);
                q.setDifficulty(dto.difficulty);
                q.setQuiz(quiz);
                quiz.getQuestions().add(questionRepository.save(q));
            }
        }
        return quiz;
    }

    public List<Quiz> getQuizzesBySection(Long sectionId) {
        return quizRepository.findBySectionId(sectionId);
    }
    
    public List<Quiz> getQuizzesByTeacher(Long teacherId) {
        return quizRepository.findByTeacherId(teacherId);
    }

    @Transactional
    public QuizSubmission submitQuiz(Long quizId, Long studentId, List<StudentAnswer> answers) {
        Quiz quiz = quizRepository.findById(quizId).orElseThrow(() -> new RuntimeException("Quiz not found"));
        Student student = studentRepository.findById(studentId).orElseThrow(() -> new RuntimeException("Student not found"));
        List<QuizSubmission> existingSubs = submissionRepository.findByQuizIdAndStudentIdOrderBySubmittedAtDesc(quizId, studentId);
        if (!existingSubs.isEmpty()) {
            QuizRetestRequest approvedRequest = retestRequestRepository
                    .findByQuizIdAndStudentIdOrderByRequestedAtDesc(quizId, studentId)
                    .stream()
                    .filter(r -> "APPROVED".equalsIgnoreCase(r.getStatus()))
                    .findFirst()
                    .orElse(null);
            if (approvedRequest == null) {
                throw new IllegalStateException("You have already completed your allowed attempt for this quiz. Request a retest from your assigning faculty.");
            }
            approvedRequest.setStatus("CONSUMED");
            retestRequestRepository.save(approvedRequest);
        }

        QuizSubmission submission = new QuizSubmission();
        submission.setQuiz(quiz);
        submission.setStudent(student);
        submission = submissionRepository.save(submission);

        int totalMaxMarks = (quiz.getQuestions() != null && !quiz.getQuestions().isEmpty())
                ? quiz.getQuestions().stream().mapToInt(q -> q.getMarks() != null ? q.getMarks() : 0).sum()
                : 0;
        int totalAwardedMarks = 0;
        java.util.Set<Long> seenQuestionIds = new java.util.HashSet<>();
        List<StudentAnswer> persistedAnswers = new java.util.ArrayList<>();

        for (StudentAnswer answer : answers) {
            if (answer.getQuestion() == null || answer.getQuestion().getId() == null) {
                throw new IllegalArgumentException("Question ID is required.");
            }
            Long qId = answer.getQuestion().getId();
            if (!seenQuestionIds.add(qId)) {
                continue;
            }
            QuizQuestion question = questionRepository.findById(qId).orElseThrow(() -> new RuntimeException("Question not found"));
            if (question.getQuiz() == null || !question.getQuiz().getId().equals(quizId)) {
                throw new IllegalArgumentException("Question does not belong to this quiz.");
            }
            answer.setSubmission(submission);
            answer.setQuestion(question);

            if (totalMaxMarks <= 0 && question.getMarks() != null) {
                totalMaxMarks += question.getMarks();
            }

            if ("MCQ".equalsIgnoreCase(question.getType())) {
                String expected = question.getCorrectAnswer() != null ? question.getCorrectAnswer().trim() : "";
                String actual = answer.getAnswerText() != null ? answer.getAnswerText().trim() : "";
                if (!expected.isEmpty() && expected.equalsIgnoreCase(actual)) {
                    answer.setMarksAwarded(question.getMarks());
                    answer.setIsCorrect(true);
                } else {
                    answer.setMarksAwarded(0);
                    answer.setIsCorrect(false);
                }
            } else {
                answer.setMarksAwarded(0);
                answer.setIsCorrect(false);
            }

            totalAwardedMarks += answer.getMarksAwarded();
            persistedAnswers.add(answerRepository.save(answer));
        }
        
        submission.setTotalScore(totalAwardedMarks);
        double percentage = totalMaxMarks > 0 ? ((double) totalAwardedMarks / totalMaxMarks) * 100 : 0;
        submission.setPercentage(percentage);

        // Update Topic Performance from deduplicated saved answers using case-insensitive topic keys
        java.util.Map<String, String> topicDisplayMap = new java.util.LinkedHashMap<>();
        java.util.Map<String, int[]> topicStats = new java.util.LinkedHashMap<>();
        for (StudentAnswer answer : persistedAnswers) {
            String rawTopic = answer.getQuestion().getTopicConcept();
            String topic = (rawTopic == null || rawTopic.isBlank()) ? "General" : rawTopic.trim();
            String topicKey = topic.toLowerCase(java.util.Locale.ROOT);
            topicDisplayMap.putIfAbsent(topicKey, topic);
            topicStats.putIfAbsent(topicKey, new int[]{0, 0}); // [correct, total]
            topicStats.get(topicKey)[1]++;
            if (Boolean.TRUE.equals(answer.getIsCorrect())) {
                topicStats.get(topicKey)[0]++;
            }
        }

        List<TopicPerformance> existingPerformances = new java.util.ArrayList<>(topicPerformanceRepository.findByStudentId(studentId));
        String quizSubject = (quiz.getSubjectName() != null && !quiz.getSubjectName().isBlank()) ? quiz.getSubjectName().trim() : "General";
        for (java.util.Map.Entry<String, int[]> entry : topicStats.entrySet()) {
            String topicKey = entry.getKey();
            String topic = topicDisplayMap.getOrDefault(topicKey, topicKey);
            int correct = entry.getValue()[0];
            int total = entry.getValue()[1];
            double currentScore = ((double) correct / total) * 100;

            TopicPerformance tp = existingPerformances.stream()
                .filter(p -> p.getTopicName() != null && p.getTopicName().trim().equalsIgnoreCase(topic)
                        && (p.getSubjectName() == null || p.getSubjectName().trim().equalsIgnoreCase(quizSubject)))
                .findFirst()
                .orElse(new TopicPerformance());

            boolean isNewTp = tp.getId() == null;
            if (isNewTp) {
                tp.setStudent(student);
                tp.setTopicName(topic);
                tp.setSubjectName(quizSubject);
                tp.setPercentage(currentScore);
            } else {
                tp.setSubjectName(quizSubject);
                tp.setPercentage((tp.getPercentage() + currentScore) / 2);
            }

            if (tp.getPercentage() >= 90) tp.setCompetencyLevel("Excellent");
            else if (tp.getPercentage() >= 75) tp.setCompetencyLevel("Good");
            else if (tp.getPercentage() >= 50) tp.setCompetencyLevel("Developing");
            else tp.setCompetencyLevel("Needs Improvement");

            TopicPerformance savedTp = topicPerformanceRepository.save(tp);
            if (isNewTp) existingPerformances.add(savedTp);
        }
        
        double passingPct = quiz.getPassingPercentage() != null ? quiz.getPassingPercentage() : 50.0;
        if (percentage < passingPct) {
            List<StudentAnswer> incorrect = persistedAnswers.stream()
                .filter(a -> a.getIsCorrect() == null || !a.getIsCorrect())
                .collect(Collectors.toList());
            String analysis = aiEvaluationService.analyzeWeakness(incorrect);
            if (analysis != null && analysis.length() > 1950) {
                analysis = analysis.substring(0, 1950);
            }
            submission.setAiWeaknessAnalysis(analysis);
        }
        
        return submissionRepository.save(submission);
    }

    public List<QuizSubmission> getResultsForQuiz(Long quizId) {
        return submissionRepository.findByQuizId(quizId);
    }

    public List<QuizSubmission> getWeakStudentsForQuiz(Long quizId) {
        Quiz quiz = quizRepository.findById(quizId).orElse(null);
        double passingPct = (quiz != null && quiz.getPassingPercentage() != null) ? quiz.getPassingPercentage() : 50.0;
        return submissionRepository.findByQuizId(quizId)
            .stream().filter(s -> s.getPercentage() != null && s.getPercentage() < passingPct)
            .collect(Collectors.toList());
    }



    @Transactional
    public void deleteQuizSubmission(Long submissionId) {
        QuizSubmission submission = submissionRepository.findById(submissionId)
            .orElseThrow(() -> new RuntimeException("Submission not found with id: " + submissionId));
        submissionRepository.delete(submission); // Cascades to answers
    }

    public java.util.Optional<QuizSubmission> getSubmissionForStudent(Long quizId, Long studentId) {
        return submissionRepository.findByQuizIdAndStudentIdOrderBySubmittedAtDesc(quizId, studentId)
                .stream()
                .findFirst();
    }

    public java.util.Map<String, Object> getStudentQuizAttemptState(Long quizId, Long studentId) {
        List<QuizSubmission> subs = submissionRepository.findByQuizIdAndStudentIdOrderBySubmittedAtDesc(quizId, studentId);
        int attemptCount = subs.size();
        QuizRetestRequest latestReq = retestRequestRepository
                .findByQuizIdAndStudentIdOrderByRequestedAtDesc(quizId, studentId)
                .stream()
                .findFirst()
                .orElse(null);

        String retestStatus = latestReq != null ? latestReq.getStatus() : "NONE";
        boolean canAttempt = attemptCount == 0 || "APPROVED".equalsIgnoreCase(retestStatus);

        java.util.Map<String, Object> state = new java.util.LinkedHashMap<>();
        state.put("attempted", attemptCount > 0);
        state.put("attemptCount", attemptCount);
        state.put("canAttempt", canAttempt);
        state.put("retestStatus", retestStatus);
        state.put("retestRequestId", latestReq != null ? latestReq.getId() : null);
        if (!subs.isEmpty()) {
            QuizSubmission latestSub = subs.get(0);
            state.put("latestScore", latestSub.getTotalScore());
            state.put("latestPercentage", latestSub.getPercentage());
        }
        return state;
    }

    @Transactional
    public QuizRetestRequest requestRetest(Long quizId, Long studentId, String reason) {
        Quiz quiz = quizRepository.findById(quizId)
                .orElseThrow(() -> new IllegalArgumentException("Quiz not found."));
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found."));

        if (quiz.getTeacher() == null) {
            throw new IllegalStateException("This quiz has no assigning faculty to review retest requests.");
        }
        if (quiz.getSection() != null && student.getSection() != null
                && !quiz.getSection().getId().equals(student.getSection().getId())) {
            throw new IllegalStateException("Students can only request retests for quizzes assigned to their class.");
        }

        List<QuizSubmission> subs = submissionRepository.findByQuizIdAndStudentIdOrderBySubmittedAtDesc(quizId, studentId);
        if (subs.isEmpty()) {
            throw new IllegalStateException("You have not taken this quiz yet. Your initial attempt is already available.");
        }

        QuizRetestRequest latest = retestRequestRepository
                .findByQuizIdAndStudentIdOrderByRequestedAtDesc(quizId, studentId)
                .stream()
                .findFirst()
                .orElse(null);

        if (latest != null && "PENDING".equalsIgnoreCase(latest.getStatus())) {
            throw new IllegalStateException("Your retest request is already pending approval from the assigning faculty.");
        }
        if (latest != null && "APPROVED".equalsIgnoreCase(latest.getStatus())) {
            throw new IllegalStateException("Your retest request is already approved. You can start the retest now.");
        }

        QuizRetestRequest req = new QuizRetestRequest();
        req.setQuiz(quiz);
        req.setStudent(student);
        req.setTeacher(quiz.getTeacher());
        req.setStatus("PENDING");
        String cleanReason = reason != null ? reason.trim() : "";
        req.setReason(cleanReason.length() > 450 ? cleanReason.substring(0, 450) : cleanReason);
        req.setRequestedAt(java.time.LocalDateTime.now());
        return retestRequestRepository.save(req);
    }

    public List<QuizRetestRequest> getRetestRequestsForTeacher(Long teacherId) {
        if (teacherId == null) return java.util.Collections.emptyList();
        return retestRequestRepository.findByTeacherIdOrderByRequestedAtDesc(teacherId);
    }

    public List<QuizRetestRequest> getRetestRequestsForStudent(Long studentId) {
        if (studentId == null) return java.util.Collections.emptyList();
        return retestRequestRepository.findByStudentIdOrderByRequestedAtDesc(studentId);
    }

    @Transactional
    public QuizRetestRequest respondToRetestRequest(Long requestId, Long actingTeacherId, boolean approve, String respondedBy) {
        QuizRetestRequest req = retestRequestRepository.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Retest request not found."));
        Long ownerTeacherId = req.getTeacher() != null ? req.getTeacher().getId() : null;
        if (ownerTeacherId == null || !ownerTeacherId.equals(actingTeacherId)) {
            throw new SecurityException("Only the faculty who assigned this quiz can accept or decline this retest request.");
        }
        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new IllegalStateException("This retest request has already been processed (" + req.getStatus() + ").");
        }
        req.setStatus(approve ? "APPROVED" : "REJECTED");
        req.setRespondedAt(java.time.LocalDateTime.now());
        req.setRespondedBy(respondedBy != null ? respondedBy : "Faculty");
        return retestRequestRepository.save(req);
    }

    public List<QuizSubmission> getStudentQuizHistory(Long studentId) {
        return submissionRepository.findByStudentId(studentId);
    }

    @Transactional
    public void deleteQuiz(Long quizId) {
        Quiz quiz = quizRepository.findById(quizId)
            .orElseThrow(() -> new RuntimeException("Quiz not found with id: " + quizId));

        retestRequestRepository.deleteByQuizId(quizId);

        List<QuizSubmission> submissions = submissionRepository.findByQuizId(quizId);
        for (QuizSubmission sub : submissions) {
            if (sub.getAnswers() != null && !sub.getAnswers().isEmpty()) {
                answerRepository.deleteAll(sub.getAnswers());
                sub.getAnswers().clear();
            }
        }
        answerRepository.flush();

        submissionRepository.deleteAll(submissions);
        submissionRepository.flush();

        quizRepository.delete(quiz);
    }
}
