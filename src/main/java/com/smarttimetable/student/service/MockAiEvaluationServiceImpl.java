package com.smarttimetable.student.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttimetable.student.entity.StudentAnswer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class MockAiEvaluationServiceImpl implements AiEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(MockAiEvaluationServiceImpl.class);

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    private final RestTemplate restTemplate = createRestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        return new RestTemplate(factory);
    }

    private static final Map<String, String> CONCEPT_PATTERNS = new LinkedHashMap<>();
    static {
        CONCEPT_PATTERNS.put("binary search", "Binary Search");
        CONCEPT_PATTERNS.put("lifo", "Stack / LIFO");
        CONCEPT_PATTERNS.put("stack", "Stack / LIFO");
        CONCEPT_PATTERNS.put("fifo", "Queue / FIFO");
        CONCEPT_PATTERNS.put("queue", "Queue / FIFO");
        CONCEPT_PATTERNS.put("linked list", "Linked Lists");
        CONCEPT_PATTERNS.put("binary tree", "Trees");
        CONCEPT_PATTERNS.put("bst", "Trees");
        CONCEPT_PATTERNS.put("graph", "Graphs");
        CONCEPT_PATTERNS.put("recursion", "Recursion");
        CONCEPT_PATTERNS.put("time complexity", "Time Complexity");
        CONCEPT_PATTERNS.put("sorting", "Sorting Algorithms");
        CONCEPT_PATTERNS.put("hashing", "Hashing");
        CONCEPT_PATTERNS.put("abstraction", "Abstraction & Design");
        CONCEPT_PATTERNS.put("deadlock", "Deadlocks");
        CONCEPT_PATTERNS.put("paging", "Memory & Paging");
        CONCEPT_PATTERNS.put("scheduling", "CPU Scheduling");
        CONCEPT_PATTERNS.put("normalization", "Normalization");
        CONCEPT_PATTERNS.put("sql", "SQL & Queries");
        CONCEPT_PATTERNS.put("tcp", "Transport & TCP/UDP");
        CONCEPT_PATTERNS.put("virtualization", "Virtualization");
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    private static String sanitizeStem(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("(?i)\\[add\\s+gemini\\.api\\.key[^\\]]*\\]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String resolveTopicLabel(String topicConcept, String questionText) {
        String cleanConcept = topicConcept == null ? "" : sanitizeStem(topicConcept);
        boolean generic = cleanConcept.isBlank()
                || "general".equalsIgnoreCase(cleanConcept)
                || "core fundamentals".equalsIgnoreCase(cleanConcept);
        if (!generic) {
            return cleanConcept;
        }
        String lowerQ = sanitizeStem(questionText).toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : CONCEPT_PATTERNS.entrySet()) {
            if (lowerQ.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return cleanConcept.isBlank() ? "Core Fundamentals" : cleanConcept;
    }

    private static String buildCompactSummary(List<StudentAnswer> missed) {
        Map<String, Integer> topicMisses = new LinkedHashMap<>();
        for (StudentAnswer a : missed) {
            String label = resolveTopicLabel(a.getQuestion().getTopicConcept(), a.getQuestion().getQuestionText());
            topicMisses.merge(label, 1, Integer::sum);
        }

        String weakTopicsLine = topicMisses.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(4)
                .map(e -> e.getKey() + " (" + e.getValue() + " missed)")
                .collect(Collectors.joining(", "));

        String topTopic = topicMisses.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("Core Concepts");

        String teachingMethod = missed.size() >= 5
                ? "Hold a 10-min recap on " + topTopic + " using visual trace & 2 worked examples, then give a short re-test."
                : "Walk through missed logic on " + topTopic + " in tutorial hour and assign 5 targeted practice problems.";

        return truncate(
                "Weak Topics: " + weakTopicsLine
                        + "\nFocus Gap: Missed " + missed.size() + " question(s), mainly around " + topTopic + "."
                        + "\nTeaching Method: " + teachingMethod,
                600);
    }

    @Override
    public String analyzeWeakness(List<StudentAnswer> incorrectAnswers) {
        if (incorrectAnswers == null || incorrectAnswers.isEmpty()) {
            return "No significant weaknesses detected. Good job!";
        }

        List<StudentAnswer> missed = incorrectAnswers.stream()
                .filter(a -> a != null && a.getQuestion() != null)
                .toList();
        if (missed.isEmpty()) {
            return "No significant weaknesses detected. Good job!";
        }

        String fallbackSummary = buildCompactSummary(missed);
        if (geminiApiKey == null || geminiApiKey.trim().isEmpty()) {
            return fallbackSummary;
        }

        String compactTopics = truncate(missed.stream()
                .map(a -> resolveTopicLabel(a.getQuestion().getTopicConcept(), a.getQuestion().getQuestionText())
                        + ": " + truncate(sanitizeStem(a.getQuestion().getQuestionText()), 90))
                .limit(6)
                .collect(Collectors.joining(" | ")), 700);

        try {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent";

            String prompt = "A student failed a quiz on these weak items:\n" + compactTopics + "\n\n"
                    + "Reply in plain text using EXACTLY 3 short lines (under 420 characters total, no markdown):\n"
                    + "Weak Topics: <comma-separated weak topics>\n"
                    + "Focus Gap: <1 short phrase on what concept they misunderstood>\n"
                    + "Teaching Method: <1 practical classroom/remedial step faculty can use>";

            String requestBody = objectMapper.writeValueAsString(Map.of(
                    "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt))))
            ));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", geminiApiKey.trim());
            HttpEntity<String> entity = new HttpEntity<>(requestBody, headers);

            ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);

            JsonNode rootNode = objectMapper.readTree(response.getBody());
            JsonNode textNode = rootNode.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            String text = textNode.asText("").trim();
            if (!text.isEmpty()) {
                return truncate(text, 600);
            }
            return fallbackSummary;
        } catch (Exception e) {
            log.warn("Gemini API failed for evaluation, using compact topic summary: {}", e.getMessage());
            return fallbackSummary;
        }
    }
}
