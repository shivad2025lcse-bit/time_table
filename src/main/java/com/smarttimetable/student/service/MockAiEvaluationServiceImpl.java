package com.smarttimetable.student.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttimetable.student.entity.StudentAnswer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class MockAiEvaluationServiceImpl implements AiEvaluationService {

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    @Override
    public String analyzeWeakness(List<StudentAnswer> incorrectAnswers) {
        if (incorrectAnswers == null || incorrectAnswers.isEmpty()) {
            return "No significant weaknesses detected. Good job!";
        }

        String concepts = truncate(incorrectAnswers.stream()
                .filter(a -> a != null && a.getQuestion() != null)
                .map(a -> a.getQuestion().getQuestionText() + " (Topic: " + a.getQuestion().getTopicConcept() + ")")
                .collect(Collectors.joining(", ")), 1400);

        if (geminiApiKey == null || geminiApiKey.trim().isEmpty()) {
            return truncate("AI Analysis: The student seems to struggle with the following concepts based on incorrect answers: ["
                    + concepts + "]. Recommend reviewing these topics and practicing similar problems.", 1950);
        }

        try {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent";

            String prompt = "You are an expert AI tutor. A student has answered the following questions incorrectly in their recent quiz:\n"
                            + concepts + "\n\n"
                            + "Please provide a brief, encouraging, and highly specific analysis of their weaknesses based ONLY on these failed concepts. "
                            + "Provide actionable steps on how they can improve. Keep it under 3-4 sentences. Do not use markdown format, just plain text.";

            String requestBody = objectMapper.writeValueAsString(java.util.Map.of(
                    "contents", java.util.List.of(java.util.Map.of("parts", java.util.List.of(java.util.Map.of("text", prompt))))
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
                return truncate(text, 1950);
            }
            return truncate("AI Analysis (Fallback): The student struggles with these concepts: [" + concepts + "]. Please review them.", 1950);
        } catch (Exception e) {
            System.err.println("Gemini API failed for evaluation, falling back to basic mock.");
            return truncate("AI Analysis (Fallback): The student struggles with these concepts: ["
                    + concepts + "]. Please review them.", 1950);
        }
    }
}
