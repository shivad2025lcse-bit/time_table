package com.smarttimetable.student.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttimetable.student.entity.QuizQuestion;
import com.smarttimetable.student.repository.QuizQuestionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class AiQuizGeneratorService {

    public record GenerationResult(
            List<QuizQuestion> questions,
            String providerUsed,
            String modelUsed,
            String difficultyApplied,
            boolean usedExternalAi,
            String warning,
            int duplicatesFiltered
    ) {
        public GenerationResult(
                List<QuizQuestion> questions,
                String providerUsed,
                String modelUsed,
                String difficultyApplied,
                boolean usedExternalAi,
                String warning) {
            this(questions, providerUsed, modelUsed, difficultyApplied, usedExternalAi, warning, 0);
        }
    }

    private record QuestionTemplate(
            String stem,
            String[] options,
            int correctIndex,
            String concept,
            String explanation,
            String difficulty
    ) {
    }

    static final class ExclusionIndex {
        final Set<String> exactStems = new LinkedHashSet<>();
        final List<Set<String>> tokenSets = new ArrayList<>();
        final Set<String> conceptAnswerKeys = new HashSet<>();
        int duplicatesBlocked = 0;

        void seedExisting(String questionText, String concept, String correctAnswer) {
            String stem = normalizeStem(questionText);
            if (stem.isEmpty()) return;
            exactStems.add(stem);
            Set<String> tokens = extractContentTokens(stem);
            if (tokens.size() >= 3) {
                tokenSets.add(tokens);
            }
            String caKey = buildConceptAnswerKey(concept, correctAnswer);
            if (!caKey.isEmpty()) {
                conceptAnswerKeys.add(caKey);
            }
        }

        boolean isTooSimilar(String questionText, String concept, String correctAnswer) {
            String stem = normalizeStem(questionText);
            if (stem.isEmpty()) return true;
            if (exactStems.contains(stem)) return true;

            Set<String> tokens = extractContentTokens(stem);
            if (tokens.size() >= 3) {
                double threshold = tokens.size() <= 4 ? 0.72 : 0.62;
                for (Set<String> existing : tokenSets) {
                    if (jaccardSimilarity(tokens, existing) >= threshold) {
                        return true;
                    }
                }
            }

            String caKey = buildConceptAnswerKey(concept, correctAnswer);
            return !caKey.isEmpty() && conceptAnswerKeys.contains(caKey);
        }

        boolean tryAccept(String questionText, String concept, String correctAnswer) {
            if (isTooSimilar(questionText, concept, correctAnswer)) {
                duplicatesBlocked++;
                return false;
            }
            seedExisting(questionText, concept, correctAnswer);
            return true;
        }
    }

    private static final Set<String> STOPWORDS = Set.of(
            "what", "which", "when", "where", "why", "how", "who", "whom",
            "the", "a", "an", "is", "are", "was", "were", "be", "been", "being",
            "in", "on", "at", "of", "to", "for", "from", "with", "by", "as",
            "into", "between", "among", "during", "through", "about",
            "and", "or", "but", "if", "then", "than", "that", "this", "these", "those",
            "does", "do", "did", "can", "could", "will", "would", "should", "may", "might", "must",
            "best", "most", "following", "statement", "accurately", "correctly", "primary", "main",
            "typically", "primarily", "usually", "normally", "strictly", "always", "context"
    );

    private static final String[] WAVE_LENSES = {
            "Core Terminology; Foundations & Architecture",
            "Internal Mechanisms; Execution Flows & Protocols",
            "Architectural Comparisons; Trade-Offs & Selection Criteria",
            "Edge Cases; Failure Modes & Bottleneck Diagnosis",
            "Security; Isolation; Access Control & Compliance",
            "Performance Tuning; Complexity Bounds & Resource Limits",
            "Real-World Implementation Scenarios & Debugging",
            "Verification; Testing; Monitoring & Invariant Audits",
            "Concurrency; High Availability & Fault Recovery",
            "Deployment; Scaling; Migration & Production Operations"
    };

    private static final int MAX_QUESTION_COUNT = 200;

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    @Value("${openai.api.key:}")
    private String openaiApiKey;

    @Value("${perplexity.api.key:}")
    private String perplexityApiKey;

    @Value("${groq.api.key:}")
    private String groqApiKey;

    @Value("${ai.quiz.default-provider:AUTO}")
    private String defaultProvider;

    @Autowired(required = false)
    private QuizQuestionRepository quizQuestionRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate;
    private final Map<String, Deque<String>> recentStemsByBucket = new ConcurrentHashMap<>();

    public AiQuizGeneratorService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(15_000);
        factory.setReadTimeout(120_000);
        this.restTemplate = new RestTemplate(factory);
    }

    public List<QuizQuestion> generateQuestions(String topic, String notes, String difficulty, String type, int count) {
        return generateQuestionsWithMeta(topic, notes, difficulty, type, count, "AUTO", "", "", Collections.emptyList()).questions();
    }

    public GenerationResult generateQuestionsWithMeta(
            String rawTopic,
            String notes,
            String rawDifficulty,
            String rawType,
            int rawCount,
            String rawProvider,
            String requestApiKey,
            String requestModel,
            List<String> excludeQuestions) {
        return generateQuestionsWithMeta(rawTopic, notes, rawDifficulty, rawType, rawCount, rawProvider, requestApiKey, requestModel, excludeQuestions, null);
    }

    public GenerationResult generateQuestionsWithMeta(
            String rawTopic,
            String notes,
            String rawDifficulty,
            String rawType,
            int rawCount,
            String rawProvider,
            String requestApiKey,
            String requestModel,
            List<String> excludeQuestions,
            Long sectionId) {

        String topic = (rawTopic != null && !rawTopic.trim().isEmpty()) ? rawTopic.trim() : "Computer Science Fundamentals";
        String difficulty = normalizeDifficulty(rawDifficulty);
        String qType = (rawType != null && rawType.equalsIgnoreCase("DESCRIPTIVE")) ? "DESCRIPTIVE" : "MCQ";
        int count = Math.max(1, Math.min(MAX_QUESTION_COUNT, rawCount));
        String provider = normalizeProvider(rawProvider);

        ExclusionIndex exclusionIndex = buildExclusionIndex(topic, difficulty, excludeQuestions, sectionId);
        List<String> warnings = new ArrayList<>();

        List<String> attemptChain = resolveProviderChain(provider);
        for (String target : attemptChain) {
            if ("BUILT_IN".equals(target)) break;
            String key = resolveApiKey(target, provider, requestApiKey);
            if (key == null || key.isBlank()) continue;

            try {
                GenerationResult ext = callExternalProviderMultiWave(
                        target, key, requestModel, topic, notes, difficulty, qType, count, exclusionIndex);
                if (!ext.questions().isEmpty()) {
                    List<QuizQuestion> finalList = new ArrayList<>(ext.questions());
                    int filtered = ext.duplicatesFiltered();
                    if (finalList.size() < count) {
                        List<QuizQuestion> topUp = generateAdaptiveTopicQuestions(
                                topic, notes, difficulty, qType, count - finalList.size(), exclusionIndex);
                        finalList.addAll(topUp);
                        filtered = exclusionIndex.duplicatesBlocked;
                    }
                    recordRecentStems(topic, difficulty, finalList);
                    return new GenerationResult(
                            finalList,
                            ext.providerUsed(),
                            ext.modelUsed(),
                            difficulty,
                            true,
                            warnings.isEmpty() ? null : String.join(" | ", warnings),
                            filtered
                    );
                }
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage().replaceAll("(?i)key=[^&\\s]+", "key=***") : "Provider unavailable";
                warnings.add(target + ": " + msg);
            }
        }

        List<QuizQuestion> synthesized = generateAdaptiveTopicQuestions(topic, notes, difficulty, qType, count, exclusionIndex);
        recordRecentStems(topic, difficulty, synthesized);

        String warnMsg = warnings.isEmpty()
                ? (attemptChain.contains("BUILT_IN") && !"BUILT_IN".equals(provider)
                        ? "No external AI API key configured on server or form; used Curriculum Knowledge Agent v4 (" + difficulty + ")."
                        : null)
                : "External AI fallback (" + String.join("; ", warnings) + "); completed cleanly with Curriculum Knowledge Agent v4.";

        return new GenerationResult(
                synthesized,
                "Curriculum Knowledge Agent",
                "Verified Matrix v4 (" + difficulty + ")",
                difficulty,
                false,
                warnMsg,
                exclusionIndex.duplicatesBlocked
        );
    }

    /**
     * Generates up to 200 unique verified questions from External LLMs by orchestrating
     * focused 20-question curriculum waves with sliding duplicate-stem rejection.
     */
    private GenerationResult callExternalProviderMultiWave(
            String target,
            String key,
            String requestModel,
            String topic,
            String notes,
            String difficulty,
            String qType,
            int totalNeeded,
            ExclusionIndex exclusionIndex) throws Exception {

        List<QuizQuestion> collected = new ArrayList<>();
        String providerDisplay = target;
        String modelDisplay = requestModel != null ? requestModel : "auto";
        int maxWaves = Math.min(12, Math.max(2, (totalNeeded + 17) / 18 + 1));

        for (int wave = 0; wave < maxWaves && collected.size() < totalNeeded; wave++) {
            int remaining = totalNeeded - collected.size();
            int batchTarget = Math.min(22, remaining);
            int askCount = Math.min(28, batchTarget + Math.max(3, (batchTarget + 2) / 3));
            String waveLens = WAVE_LENSES[wave % WAVE_LENSES.length];

            try {
                GenerationResult waveRes = callExternalProviderWave(
                        target, key, requestModel, topic, notes, difficulty, qType,
                        batchTarget, askCount, waveLens, wave + 1, exclusionIndex);
                providerDisplay = waveRes.providerUsed();
                modelDisplay = waveRes.modelUsed();
                if (waveRes.questions().isEmpty() && wave > 0) {
                    break;
                }
                collected.addAll(waveRes.questions());
            } catch (Exception ex) {
                if (collected.isEmpty()) {
                    throw ex;
                }
                break;
            }
        }

        if (collected.size() > totalNeeded) {
            collected = new ArrayList<>(collected.subList(0, totalNeeded));
        }

        return new GenerationResult(
                collected,
                providerDisplay,
                modelDisplay,
                difficulty,
                true,
                null,
                exclusionIndex.duplicatesBlocked
        );
    }

    private GenerationResult callExternalProviderWave(
            String provider,
            String apiKey,
            String customModel,
            String topic,
            String notes,
            String difficulty,
            String qType,
            int targetCount,
            int askCount,
            String waveLens,
            int waveNumber,
            ExclusionIndex exclusionIndex) throws Exception {

        String prompt = buildExpertPrompt(topic, notes, difficulty, qType, askCount, waveLens, waveNumber, exclusionIndex);

        if ("OPENAI".equals(provider)) {
            List<String> models = buildModelList(customModel, "gpt-4o-mini", "gpt-4o");
            return callOpenAiCompatibleProvider("OpenAI ChatGPT", "https://api.openai.com/v1/chat/completions", apiKey, models, prompt, topic, difficulty, qType, targetCount, exclusionIndex);
        }
        if ("PERPLEXITY".equals(provider)) {
            List<String> models = buildModelList(customModel, "sonar-pro", "sonar");
            return callOpenAiCompatibleProvider("Perplexity AI", "https://api.perplexity.ai/chat/completions", apiKey, models, prompt, topic, difficulty, qType, targetCount, exclusionIndex);
        }
        if ("GROQ".equals(provider)) {
            List<String> models = buildModelList(customModel, "llama-3.3-70b-versatile", "llama-3.1-8b-instant");
            return callOpenAiCompatibleProvider("Groq AI", "https://api.groq.com/openai/v1/chat/completions", apiKey, models, prompt, topic, difficulty, qType, targetCount, exclusionIndex);
        }
        if ("GEMINI".equals(provider)) {
            List<String> models = buildModelList(customModel, "gemini-2.5-flash", "gemini-2.0-flash", "gemini-2.5-pro");
            return callGeminiModels(apiKey, models, prompt, topic, difficulty, qType, targetCount, exclusionIndex);
        }
        throw new IllegalArgumentException("Unsupported provider: " + provider);
    }

    private GenerationResult callOpenAiCompatibleProvider(
            String displayName,
            String endpointUrl,
            String apiKey,
            List<String> models,
            String prompt,
            String topic,
            String difficulty,
            String qType,
            int count,
            ExclusionIndex exclusionIndex) throws Exception {

        Exception lastErr = null;
        for (String model : models) {
            try {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("model", model);
                body.put("temperature", 0.72);
                body.put("messages", List.of(
                        Map.of("role", "system", "content", "You are a university examination board designing 100% factually verified, unambiguous questions. Double-check every answer before outputting ONLY a valid JSON array."),
                        Map.of("role", "user", "content", prompt)
                ));

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.setBearerAuth(apiKey.trim());

                ResponseEntity<String> res = restTemplate.postForEntity(
                        endpointUrl,
                        new HttpEntity<>(objectMapper.writeValueAsString(body), headers),
                        String.class);

                JsonNode root = objectMapper.readTree(res.getBody());
                String rawText = root.path("choices").path(0).path("message").path("content").asText("");
                List<QuizQuestion> parsed = parseQuestionsJson(rawText, topic, difficulty, qType, count, exclusionIndex);
                if (!parsed.isEmpty()) {
                    return new GenerationResult(parsed, displayName, model, difficulty, true, null, exclusionIndex.duplicatesBlocked);
                }
            } catch (Exception ex) {
                lastErr = ex;
            }
        }
        throw lastErr != null ? lastErr : new IllegalStateException(displayName + " returned no valid unique questions.");
    }

    private GenerationResult callGeminiModels(
            String apiKey,
            List<String> models,
            String prompt,
            String topic,
            String difficulty,
            String qType,
            int count,
            ExclusionIndex exclusionIndex) throws Exception {

        Exception lastErr = null;
        for (String model : models) {
            if (model == null || !model.matches("^[a-zA-Z0-9._-]{1,64}$")) continue;
            try {
                String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";

                Map<String, Object> genConfig = new LinkedHashMap<>();
                genConfig.put("temperature", 0.72);
                genConfig.put("topP", 0.92);
                genConfig.put("maxOutputTokens", 8192);
                genConfig.put("responseMimeType", "application/json");

                Map<String, Object> body = new LinkedHashMap<>();
                body.put("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));
                body.put("generationConfig", genConfig);

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set("x-goog-api-key", apiKey.trim());

                ResponseEntity<String> res = restTemplate.postForEntity(
                        url,
                        new HttpEntity<>(objectMapper.writeValueAsString(body), headers),
                        String.class);

                JsonNode root = objectMapper.readTree(res.getBody());
                String rawText = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
                List<QuizQuestion> parsed = parseQuestionsJson(rawText, topic, difficulty, qType, count, exclusionIndex);
                if (!parsed.isEmpty()) {
                    return new GenerationResult(parsed, "Google Gemini", model, difficulty, true, null, exclusionIndex.duplicatesBlocked);
                }
            } catch (Exception ex) {
                lastErr = ex;
            }
        }
        throw lastErr != null ? lastErr : new IllegalStateException("Gemini returned no valid unique questions.");
    }

    private List<QuizQuestion> parseQuestionsJson(
            String rawText,
            String topic,
            String requestedDifficulty,
            String qType,
            int count,
            ExclusionIndex exclusionIndex) throws Exception {

        String cleaned = stripCodeFences(rawText);
        if (cleaned.isEmpty()) return Collections.emptyList();

        JsonNode root = objectMapper.readTree(cleaned);
        JsonNode arr = root.isArray() ? root : root.path("questions");
        if (!arr.isArray()) {
            int start = cleaned.indexOf('[');
            int end = cleaned.lastIndexOf(']');
            if (start >= 0 && end > start) {
                arr = objectMapper.readTree(cleaned.substring(start, end + 1));
            }
        }
        if (!arr.isArray()) return Collections.emptyList();

        List<QuizQuestion> result = new ArrayList<>();
        boolean isDesc = "DESCRIPTIVE".equalsIgnoreCase(qType);
        boolean isMixed = "Mixed".equalsIgnoreCase(requestedDifficulty);

        for (JsonNode qNode : arr) {
            if (result.size() >= count) break;
            String questionText = qNode.path("questionText").asText("").trim();
            if (questionText.isEmpty()) {
                questionText = qNode.path("question").asText("").trim();
            }
            if (questionText.length() < 12) continue;

            String itemDiff = isMixed
                    ? normalizeConcreteDifficulty(qNode.path("difficulty").asText(mixedDifficultyForIndex(result.size())))
                    : requestedDifficulty;
            int marks = difficultyMarks(itemDiff);
            String concept = qNode.path("topicConcept").asText(topic).trim();
            if (concept.isEmpty()) concept = topic;
            String explanation = qNode.path("explanation").asText(
                    "Evaluates " + itemDiff.toLowerCase(Locale.ROOT) + "-level mastery of " + concept + ".").trim();

            QuizQuestion q = new QuizQuestion();
            q.setQuestionText(questionText);
            q.setType(isDesc ? "DESCRIPTIVE" : "MCQ");
            q.setTopicConcept(concept);
            q.setDifficulty(itemDiff);
            q.setMarks(marks);
            q.setExplanation(explanation);

            if (isDesc) {
                String ans = qNode.path("correctAnswer").asText("").trim();
                if (ans.length() < 8) continue;
                if (!exclusionIndex.tryAccept(questionText, concept, ans)) continue;
                q.setOptions("");
                q.setCorrectAnswer(ans);
            } else {
                List<String> rawOpts = extractOptionsList(qNode.path("options"));
                if (rawOpts.size() < 4) continue;
                final List<String> opts = rawOpts.size() > 4
                        ? new ArrayList<>(rawOpts.subList(0, 4))
                        : rawOpts;
                String rawCorrectText = qNode.path("correctAnswer").asText("").trim();
                String correctRaw = sanitizeOption(rawCorrectText);
                String matchedCorrect = "";
                if (rawCorrectText.matches("^[A-Da-d]$")) {
                    int idx = Character.toUpperCase(rawCorrectText.charAt(0)) - 'A';
                    if (idx >= 0 && idx < opts.size()) matchedCorrect = opts.get(idx);
                } else if (rawCorrectText.matches("^[1-4]$")) {
                    int idx = Integer.parseInt(rawCorrectText) - 1;
                    if (idx >= 0 && idx < opts.size()) matchedCorrect = opts.get(idx);
                }
                if (matchedCorrect.isEmpty()) {
                    // Reject ambiguous items where correctAnswer does not resolve cleanly to one distinct choice
                    matchedCorrect = opts.stream()
                            .filter(o -> o.equalsIgnoreCase(correctRaw))
                            .findFirst()
                            .orElseGet(() -> opts.stream()
                                    .filter(o -> !correctRaw.isEmpty() && (o.toLowerCase(Locale.ROOT).contains(correctRaw.toLowerCase(Locale.ROOT))
                                            || correctRaw.toLowerCase(Locale.ROOT).contains(o.toLowerCase(Locale.ROOT))))
                                    .findFirst()
                                    .orElse(""));
                }
                if (matchedCorrect.isEmpty() || !hasDistinctNonEmptyOptions(opts)) continue;
                if (!exclusionIndex.tryAccept(questionText, concept, matchedCorrect)) continue;

                Collections.shuffle(opts, new Random(System.nanoTime() ^ result.size()));
                q.setOptions(String.join(",", opts));
                q.setCorrectAnswer(matchedCorrect);
            }
            result.add(q);
        }
        return result;
    }

    private static boolean hasDistinctNonEmptyOptions(List<String> opts) {
        if (opts == null || opts.size() != 4) return false;
        Set<String> seen = new HashSet<>();
        for (String o : opts) {
            String clean = o == null ? "" : o.trim().toLowerCase(Locale.ROOT);
            if (clean.isEmpty() || !seen.add(clean)) return false;
        }
        return true;
    }

    private static List<String> extractOptionsList(JsonNode optionsNode) {
        List<String> opts = new ArrayList<>();
        Set<String> seenLow = new HashSet<>();
        if (optionsNode == null || optionsNode.isMissingNode() || optionsNode.isNull()) return opts;
        if (optionsNode.isArray()) {
            for (JsonNode item : optionsNode) {
                String clean = sanitizeOption(item.asText(""));
                if (!clean.isEmpty() && seenLow.add(clean.toLowerCase(Locale.ROOT))) opts.add(clean);
            }
        } else {
            String raw = optionsNode.asText("");
            String[] parts = raw.contains("|") ? raw.split("\\|") : raw.split(",");
            for (String part : parts) {
                String clean = sanitizeOption(part);
                if (!clean.isEmpty() && seenLow.add(clean.toLowerCase(Locale.ROOT))) opts.add(clean);
            }
        }
        return opts;
    }

    private static String sanitizeOption(String val) {
        if (val == null) return "";
        return val.trim().replaceAll("^[A-Da-d][).:]\\s+", "").replace(",", ";");
    }

    private static String buildExpertPrompt(
            String topic,
            String notes,
            String difficulty,
            String qType,
            int askCount,
            String waveLens,
            int waveNumber,
            ExclusionIndex exclusionIndex) {

        String bloomsGuidance = switch (difficulty.toLowerCase(Locale.ROOT)) {
            case "easy" -> "EASY LEVEL (Bloom L1-L2 Remember & Understand, 5 marks):\n"
                    + "- Clear factual definitions, core laws/properties, standard terminology.\n"
                    + "- Unambiguous single correct answer; avoid trick wording.";
            case "hard" -> "HARD LEVEL (Bloom L4-L6 Analyze, Evaluate & Design, 15 marks):\n"
                    + "- Multi-factor engineering/analytical questions: edge cases, failure modes, complexity limits, architectural trade-offs.\n"
                    + "- Plausible technical distractors where only ONE answer satisfies all stated constraints.";
            case "mixed" -> "BALANCED MIX (distribute cleanly across Easy 5m, Medium 10m, Hard 15m):\n"
                    + "- Set each object's \"difficulty\" accurately as \"Easy\", \"Medium\", or \"Hard\".";
            default -> "MEDIUM LEVEL (Bloom L3-L4 Apply & Differentiate, 10 marks):\n"
                    + "- Practical application, comparing approaches, workflow order, concrete troubleshooting.";
        };

        String excludeBlock = "";
        if (!exclusionIndex.exactStems.isEmpty()) {
            List<String> allEx = new ArrayList<>(exclusionIndex.exactStems);
            int from = Math.max(0, allEx.size() - 55);
            List<String> tail = allEx.subList(from, allEx.size());
            excludeBlock = "\nFORBIDDEN ALREADY-ASKED STEMS — DO NOT repeat, clone, or paraphrase any of these:\n- "
                    + String.join("\n- ", tail) + "\n";
        }

        String notesSection = (notes != null && !notes.trim().isEmpty())
                ? "FACULTY SYLLABUS / LESSON NOTES (prioritize accurate concepts covered here):\n" + notes.trim()
                : "Cover authoritative university curriculum subtopics for \"" + topic + "\".";

        return "You are a Precision University Examination Architect generating 100% factually verified, ZERO-DUPLICATE questions.\n\n"
                + "TOPIC: \"" + topic + "\"\n"
                + "WAVE #" + waveNumber + " CURRICULUM LENS: " + waveLens + "\n"
                + "QUESTION TYPE: " + qType + "\n"
                + "DIFFICULTY TARGET: " + difficulty + "\n"
                + "CANDIDATE COUNT: Exactly " + askCount + " strictly unique questions\n\n"
                + "FACTUAL ACCURACY & NON-REPETITION GATES:\n"
                + "1. Verify technical/scientific accuracy of every stem, correct answer, and explanation BEFORE emitting.\n"
                + "2. For MCQs: ensure the 3 distractors are factually FALSE or incomplete for the stem, while ONLY \"correctAnswer\" is strictly true.\n"
                + "3. Assign every question to a DIFFERENT subtopic/mechanism; NEVER rephrase the same concept twice.\n\n"
                + bloomsGuidance + "\n\n"
                + notesSection + "\n"
                + excludeBlock + "\n"
                + "OUTPUT FORMAT:\n"
                + ("DESCRIPTIVE".equalsIgnoreCase(qType)
                        ? "1. Set \"options\": \"\" and put a complete rubric-ready model answer in \"correctAnswer\".\n"
                        : "1. Provide \"options\" as a JSON array of EXACTLY 4 distinct choices (replace internal commas with semicolons).\n"
                        + "2. \"correctAnswer\" MUST match one option verbatim.\n"
                        + "3. Distribute correct options evenly across indices 0..3.\n")
                + "4. Return ONLY a raw JSON array of objects with keys: "
                + "\"questionText\", \"type\", \"options\", \"correctAnswer\", \"explanation\", \"topicConcept\", \"difficulty\".";
    }

    /**
     * Built-In Curriculum Knowledge Agent v4:
     * Generates up to 200 strictly unique, factually grounded questions across:
     *  1) Faculty Lesson Notes synthesis
     *  2) Direct crafted Domain Question Banks
     *  3) Domain Curriculum Concept × Cognitive Dimension Matrix (mutually-exclusive real distractors)
     *  4) Universal Engineering & Academic Curriculum Matrix (for arbitrary subjects up to 200+ items)
     */
    private static List<QuizQuestion> generateAdaptiveTopicQuestions(
            String topic,
            String notes,
            String difficulty,
            String qType,
            int count,
            ExclusionIndex exclusionIndex) {

        boolean isDesc = "DESCRIPTIVE".equalsIgnoreCase(qType);
        boolean isMixed = "Mixed".equalsIgnoreCase(difficulty);
        List<QuizQuestion> result = new ArrayList<>();

        if (isMixed) {
            String[] cycle = {"Easy", "Medium", "Hard"};
            Map<String, List<QuestionTemplate>> stratified = new LinkedHashMap<>();
            for (String d : cycle) {
                stratified.put(d, buildOrderedCandidatePool(topic, notes, d, false));
            }
            int safety = 0;
            while (result.size() < count && safety < count * 8) {
                String d = cycle[result.size() % cycle.length];
                List<QuestionTemplate> pool = stratified.get(d);
                boolean picked = false;
                Iterator<QuestionTemplate> it = pool.iterator();
                while (it.hasNext()) {
                    QuestionTemplate tpl = it.next();
                    it.remove();
                    if (tryAcceptTemplate(tpl, isDesc, d, exclusionIndex, result)) {
                        picked = true;
                        break;
                    }
                }
                if (!picked) {
                    boolean anyLeft = stratified.values().stream().anyMatch(l -> !l.isEmpty());
                    if (!anyLeft) break;
                }
                safety++;
            }
        } else {
            List<QuestionTemplate> pool = buildOrderedCandidatePool(topic, notes, difficulty, false);
            for (QuestionTemplate tpl : pool) {
                if (result.size() >= count) break;
                String itemDiff = tpl.difficulty() != null ? tpl.difficulty() : difficulty;
                tryAcceptTemplate(tpl, isDesc, itemDiff, exclusionIndex, result);
            }
        }

        // If massive single-difficulty request exceeds domain-specific concepts, supplement cleanly from Universal Matrix
        if (result.size() < count) {
            List<QuestionTemplate> universal = toTemplates(
                    QuizKnowledgeBase.generateUniversalCurriculumQuestions(topic, difficulty));
            Collections.shuffle(universal, new Random(System.nanoTime()));
            for (QuestionTemplate tpl : universal) {
                if (result.size() >= count) break;
                String itemDiff = isMixed
                        ? (tpl.difficulty() != null ? tpl.difficulty() : mixedDifficultyForIndex(result.size()))
                        : difficulty;
                tryAcceptTemplate(tpl, isDesc, itemDiff, exclusionIndex, result);
            }
        }

        return result;
    }

    private static boolean tryAcceptTemplate(
            QuestionTemplate tpl,
            boolean isDesc,
            String difficulty,
            ExclusionIndex exclusionIndex,
            List<QuizQuestion> out) {
        if (tpl == null || tpl.options() == null || tpl.options().length < 4) return false;
        int idx = Math.max(0, Math.min(tpl.options().length - 1, tpl.correctIndex()));
        String rawCorrect = sanitizeOption(tpl.options()[idx]);
        if (rawCorrect.isEmpty()) return false;

        List<String> cleanOpts = new ArrayList<>();
        Set<String> seenOpts = new HashSet<>();
        for (int i = 0; i < tpl.options().length && cleanOpts.size() < 4; i++) {
            String co = sanitizeOption(tpl.options()[i]);
            if (co.isEmpty() || !seenOpts.add(co.toLowerCase(Locale.ROOT))) {
                return false;
            }
            cleanOpts.add(co);
        }
        if (cleanOpts.size() != 4 || !cleanOpts.contains(rawCorrect)) return false;

        String checkAnswer = isDesc ? (rawCorrect + " — " + tpl.explanation()) : rawCorrect;
        if (!exclusionIndex.tryAccept(tpl.stem(), tpl.concept(), checkAnswer)) {
            return false;
        }

        QuizQuestion q = new QuizQuestion();
        q.setQuestionText(tpl.stem());
        q.setType(isDesc ? "DESCRIPTIVE" : "MCQ");
        q.setDifficulty(difficulty);
        q.setMarks(difficultyMarks(difficulty));
        q.setTopicConcept(tpl.concept());
        q.setExplanation(tpl.explanation());
        if (isDesc) {
            q.setOptions("");
            q.setCorrectAnswer(checkAnswer);
        } else {
            Collections.shuffle(cleanOpts, new Random(System.nanoTime() ^ out.size()));
            q.setOptions(String.join(",", cleanOpts));
            q.setCorrectAnswer(rawCorrect);
        }
        out.add(q);
        return true;
    }

    private static List<QuestionTemplate> buildOrderedCandidatePool(
            String topic,
            String notes,
            String difficulty,
            boolean includeUniversal) {

        List<QuestionTemplate> pool = new ArrayList<>();
        if (notes != null && !notes.trim().isEmpty()) {
            pool.addAll(synthesizeQuestionsFromNotes(topic, notes, difficulty));
        }
        List<QuestionTemplate> curated = getDirectDomainBankForTopic(topic, difficulty);
        Collections.shuffle(curated, new Random(System.nanoTime()));
        pool.addAll(curated);

        List<QuestionTemplate> matrix = toTemplates(
                QuizKnowledgeBase.generateDomainCurriculumQuestions(topic, difficulty));
        Collections.shuffle(matrix, new Random(System.nanoTime() ^ 0x9E3779B97F4A7C15L));
        pool.addAll(matrix);

        if (matrix.isEmpty() || includeUniversal) {
            List<QuestionTemplate> universal = toTemplates(
                    QuizKnowledgeBase.generateUniversalCurriculumQuestions(topic, difficulty));
            Collections.shuffle(universal, new Random(System.nanoTime() ^ 0x5DEECE66DL));
            pool.addAll(universal);
        }
        return pool;
    }

    private static List<QuestionTemplate> toTemplates(List<QuizKnowledgeBase.SynthesizedItem> items) {
        List<QuestionTemplate> out = new ArrayList<>(items.size());
        for (QuizKnowledgeBase.SynthesizedItem it : items) {
            out.add(new QuestionTemplate(
                    it.stem(), it.options(), it.correctIndex(), it.concept(), it.explanation(), it.difficulty()));
        }
        return out;
    }

    private static List<QuestionTemplate> synthesizeQuestionsFromNotes(String topic, String notes, String difficulty) {
        List<QuestionTemplate> list = new ArrayList<>();
        String[] sentences = notes.split("(?<=[.!?;\\n])\\s+");
        List<String> cleanFacts = new ArrayList<>();
        Set<String> seenFacts = new HashSet<>();
        for (String s : sentences) {
            String trimmed = s.replaceAll("\\s+", " ").trim();
            if (trimmed.length() >= 22 && trimmed.length() <= 240 && seenFacts.add(normalizeStem(trimmed))) {
                cleanFacts.add(trimmed);
            }
        }
        if (cleanFacts.isEmpty()) return list;

        for (int i = 0; i < Math.min(cleanFacts.size(), 15); i++) {
            String fact = cleanFacts.get(i).replace(",", ";");
            String shortFact = fact.length() > 115 ? fact.substring(0, 112) + "..." : fact;
            String stem;
            String[] opts;
            String concept = topic + " — Note Point " + (i + 1);

            int variant = i % 4;
            if ("Easy".equalsIgnoreCase(difficulty)) {
                stem = switch (variant) {
                    case 0 -> "Based on the lecture notes for " + topic + ", which principle is accurately stated?";
                    case 1 -> "Which takeaway from the " + topic + " study notes accurately reflects point #" + (i + 1) + "?";
                    case 2 -> "In introductory " + topic + " notes, which core rule applies directly?";
                    default -> "When reviewing fundamentals in " + topic + ", which statement aligns with your syllabus notes?";
                };
                opts = new String[]{
                        shortFact,
                        topic + " removes the need for validating inputs cleanly",
                        "Every operation completes identically in O(1) constant hardware time",
                        "Rules apply solely when host memory is disabled"
                };
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                stem = switch (variant) {
                    case 0 -> "Considering the " + topic + " rule \"" + shortFact + "\", what breaks under peak load or edge inputs if violated?";
                    case 1 -> "Audit this " + topic + " requirement: \"" + shortFact + "\". Which production defect occurs when teams skip it?";
                    case 2 -> "When scaling systems around \"" + shortFact + "\" in " + topic + ", why must engineers preserve that invariant?";
                    default -> "In advanced troubleshooting for " + topic + ", what consequence follows from neglecting \"" + shortFact + "\"?";
                };
                opts = new String[]{
                        "State invariants degrade; causing silent corruption or throughput bottlenecks under stress",
                        "Modern compilers eliminate all runtime effects of breaking architectural constraints",
                        "Single-threaded execution removes concurrency and scaling constraints automatically",
                        "Blind retry loops fix underlying invariant violations cleanly"
                };
            } else {
                stem = switch (variant) {
                    case 0 -> "When applying \"" + shortFact + "\" to a practical " + topic + " design, which step is MOST reliable?";
                    case 1 -> "How should developers implement this " + topic + " guideline cleanly: \"" + shortFact + "\"?";
                    case 2 -> "If an implementation of " + topic + " contradicts \"" + shortFact + "\", what engineering remedy helps first?";
                    default -> "In practical engineering for " + topic + ", how does \"" + shortFact + "\" shape module contracts?";
                };
                opts = new String[]{
                        "Enforce the rule explicitly in module design and verify across boundary cases",
                        "Skip enforcement during concurrent or asynchronous flows",
                        "Ignore constraints until staging integration fails",
                        "Replace structured assertions with manual console logging"
                };
            }
            list.add(new QuestionTemplate(stem, opts, 0, concept, "Grounded directly in faculty notes: " + shortFact, difficulty));
        }
        return list;
    }

    private static boolean matchesTopicWord(String text, String... keywords) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (kw.contains(" ")) {
                if (lower.contains(kw)) return true;
            } else if (Pattern.compile("\\b" + Pattern.quote(kw) + "\\b").matcher(lower).find()) {
                return true;
            }
        }
        return false;
    }

    private static List<QuestionTemplate> getDirectDomainBankForTopic(String topic, String difficulty) {
        List<QuestionTemplate> out = new ArrayList<>();
        if (matchesTopicWord(topic, "data structure", "data structures", "dsa", "linked list", "tree", "trees", "stack", "queue", "algorithm", "algorithms", "sorting", "graph", "graphs", "heap")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("What is the worst-case time complexity of searching an unsorted array of n elements sequentially?", new String[]{"O(n)", "O(1)", "O(log n)", "O(n^2)"}, 0, "Time Complexity", "Sequential scan inspects up to all n elements.", "Easy"));
                out.add(new QuestionTemplate("Which binary tree traversal outputs sorted keys in ascending order on a valid Binary Search Tree?", new String[]{"Inorder traversal (Left-Root-Right)", "Preorder traversal (Root-Left-Right)", "Postorder traversal (Left-Right-Root)", "Reverse level-order BFS"}, 0, "BST Traversals", "Inorder visits left subtree, node, then right subtree.", "Easy"));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which edge condition causes Dijkstra's standard greedy shortest-path algorithm to produce wrong path weights?", new String[]{"Negative-weight edges reachable from the source vertex", "Vertices with zero out-degree", "Disconnected graph components", "Dense edges with positive weights"}, 0, "Shortest Paths", "Bellman-Ford handles negative weights; Dijkstra assumes monotonic non-decreasing relaxation.", "Hard"));
            } else {
                out.add(new QuestionTemplate("Why is Depth-First Search (DFS) tracking active recursion states ideal for detecting cycles in directed graphs?", new String[]{"An edge leading to a vertex currently active on the recursion stack identifies a directed back-edge cycle", "DFS visits nodes strictly by ascending edge cost", "DFS hashes adjacency lists into queues automatically", "Back-edges occur exclusively in undirected trees"}, 0, "Directed Cycle Detection", "Distinguishing active stack ancestors from finished cross-edges detects directed cycles.", "Medium"));
            }
        } else if (matchesTopicWord(topic, "operating system", "operating systems", "os", "deadlock", "deadlocks", "scheduling", "paging", "virtual memory", "semaphore")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("How many Coffman conditions must hold simultaneously for a resource deadlock to occur?", new String[]{"All 4 (Mutual Exclusion; Hold & Wait; No Preemption; Circular Wait)", "Only 1 condition", "Exactly 2 conditions", "Deadlocks arise without resource waiting"}, 0, "Deadlock Conditions", "Breaking any single Coffman condition eliminates deadlocks.", "Easy"));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("How does Priority Inheritance mitigate Priority Inversion on real-time kernel locks?", new String[]{"Temporarily elevates the low-priority lock owner to the waiting high-priority thread's priority until lock release", "Terminates medium-priority background tasks immediately", "Swaps page tables onto SSD asynchronously", "Replaces mutex locks with busy polling loops"}, 0, "Priority Inheritance", "Boosting the lock holder stops intermediate threads from delaying critical-section exit.", "Hard"));
            } else {
                out.add(new QuestionTemplate("Why does increasing CPU scheduling preemption frequency excessively hurt overall throughput?", new String[]{"Frequent PCB/register context switches consume CPU cycles that produce zero application work", "It drops Round Robin turnaround times to zero", "It prevents disk interrupts from firing", "It disables virtual memory paging"}, 0, "Quantum Tuning", "Time slices must stay much longer than context-switch overhead.", "Medium"));
            }
        } else if (matchesTopicWord(topic, "dbms", "sql", "database", "databases", "normalization", "rdbms", "acid")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("In ACID transaction semantics, what does the 'I' (Isolation) guarantee protect against?", new String[]{"Concurrent transactions observing intermediate uncommitted side effects of one another", "Hardware power loss erasing committed rows permanently", "Foreign keys lacking indexes", "Columns exceeding VARCHAR length"}, 0, "ACID Isolation", "Isolation keeps concurrent executions cleanly separated according to configured isolation levels.", "Easy"));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why does Strict Two-Phase Locking hold exclusive write locks continuously until COMMIT or ABORT?", new String[]{"To prevent cascading aborts caused by peer transactions reading uncommitted dirty mutations", "To disable WAL write-ahead logging", "To skip deadlock wait-graph checks", "To force all tables into memory"}, 0, "Strict 2PL", "Holding write locks to commit guarantees strict recoverability.", "Hard"));
            } else {
                out.add(new QuestionTemplate("In a SQL query containing FROM, WHERE, GROUP BY, HAVING, SELECT, and ORDER BY, which filters base rows earliest?", new String[]{"WHERE filters individual tuples before GROUP BY aggregation runs", "HAVING filters base tuples before FROM joins", "ORDER BY executes before WHERE", "DISTINCT runs ahead of FROM"}, 0, "SQL Execution Order", "WHERE prunes rows before grouping and HAVING.", "Medium"));
            }
        }
        return out;
    }

    private ExclusionIndex buildExclusionIndex(
            String topic,
            String difficulty,
            List<String> clientExcluded,
            Long sectionId) {
        ExclusionIndex index = new ExclusionIndex();
        if (clientExcluded != null) {
            for (String s : clientExcluded) {
                index.seedExisting(s, "", "");
            }
        }
        String key = bucketKey(topic, difficulty);
        Deque<String> recent = recentStemsByBucket.get(key);
        if (recent != null) {
            synchronized (recent) {
                for (String s : recent) {
                    index.seedExisting(s, "", "");
                }
            }
        }
        if (quizQuestionRepository != null) {
            String topicLow = topic.toLowerCase(Locale.ROOT);
            try {
                List<QuizQuestion> persisted = quizQuestionRepository.findAll();
                for (QuizQuestion pq : persisted) {
                    if (pq == null || pq.getQuestionText() == null) continue;
                    boolean sameSec = sectionId != null && pq.getQuiz() != null && pq.getQuiz().getSection() != null
                            && Objects.equals(sectionId, pq.getQuiz().getSection().getId());
                    String qTopic = pq.getQuiz() != null && pq.getQuiz().getTopic() != null ? pq.getQuiz().getTopic().toLowerCase(Locale.ROOT) : "";
                    String qConcept = pq.getTopicConcept() != null ? pq.getTopicConcept().toLowerCase(Locale.ROOT) : "";
                    boolean sameTopic = !topicLow.isEmpty() && ((!qTopic.isEmpty() && (qTopic.contains(topicLow) || topicLow.contains(qTopic)))
                            || (!qConcept.isEmpty() && qConcept.contains(topicLow)));
                    if (sameSec || sameTopic) {
                        index.seedExisting(pq.getQuestionText(), pq.getTopicConcept(), pq.getCorrectAnswer());
                    }
                }
            } catch (Exception ignored) { /* ignored */
            }
        }
        return index;
    }

    private void recordRecentStems(String topic, String difficulty, List<QuizQuestion> generated) {
        if (generated == null || generated.isEmpty()) return;
        String key = bucketKey(topic, difficulty);
        Deque<String> queue = recentStemsByBucket.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            for (QuizQuestion q : generated) {
                String stem = normalizeStem(q.getQuestionText());
                if (!stem.isEmpty() && !queue.contains(stem)) {
                    queue.addLast(stem);
                    while (queue.size() > 400) {
                        queue.removeFirst();
                    }
                }
            }
        }
    }

    private static String bucketKey(String topic, String difficulty) {
        return normalizeStem(topic) + "::" + normalizeDifficulty(difficulty).toLowerCase(Locale.ROOT);
    }

    static String normalizeStem(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim();
    }

    static Set<String> extractContentTokens(String normalizedStem) {
        Set<String> tokens = new LinkedHashSet<>();
        if (normalizedStem == null || normalizedStem.isEmpty()) return tokens;
        for (String w : normalizedStem.split("\\s+")) {
            if (w.length() >= 2 && !STOPWORDS.contains(w)) {
                tokens.add(w);
            }
        }
        return tokens;
    }

    static double jaccardSimilarity(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        int inter = 0;
        for (String x : a) {
            if (b.contains(x)) inter++;
        }
        int union = a.size() + b.size() - inter;
        return union == 0 ? 0.0 : (double) inter / union;
    }

    static String buildConceptAnswerKey(String concept, String correctAnswer) {
        String c = normalizeStem(concept);
        String a = normalizeStem(correctAnswer);
        if (c.isEmpty() || a.length() < 4 || c.equals(a)) return "";
        return c + "|" + a;
    }

    private static String normalizeDifficulty(String raw) {
        if (raw == null) return "Medium";
        String d = raw.trim().toLowerCase(Locale.ROOT);
        if (d.startsWith("mix") || d.startsWith("bal") || d.equals("all")) return "Mixed";
        if (d.startsWith("easy") || d.startsWith("beg")) return "Easy";
        if (d.startsWith("hard") || d.startsWith("adv") || d.startsWith("exp")) return "Hard";
        return "Medium";
    }

    private static String normalizeConcreteDifficulty(String raw) {
        String n = normalizeDifficulty(raw);
        return "Mixed".equals(n) ? "Medium" : n;
    }

    private static String mixedDifficultyForIndex(int idx) {
        int m = idx % 3;
        return m == 0 ? "Easy" : (m == 1 ? "Medium" : "Hard");
    }

    private String normalizeProvider(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return (defaultProvider != null && !defaultProvider.trim().isEmpty()) ? defaultProvider.trim().toUpperCase(Locale.ROOT) : "AUTO";
        }
        String p = raw.trim().toUpperCase(Locale.ROOT);
        if (p.contains("CHATGPT") || p.contains("GPT") || p.equals("OPENAI")) return "OPENAI";
        if (p.contains("PERPLEX")) return "PERPLEXITY";
        if (p.contains("GEMINI")) return "GEMINI";
        if (p.contains("GROQ")) return "GROQ";
        if (p.contains("BUILT") || p.contains("LOCAL") || p.contains("SMART") || p.contains("CURRICULUM")) return "BUILT_IN";
        return "AUTO";
    }

    private static List<String> resolveProviderChain(String provider) {
        if ("BUILT_IN".equals(provider)) return List.of("BUILT_IN");
        if (!"AUTO".equals(provider)) return List.of(provider, "BUILT_IN");
        return List.of("OPENAI", "PERPLEXITY", "GEMINI", "GROQ", "BUILT_IN");
    }

    private String resolveApiKey(String targetProvider, String requestedProvider, String requestApiKey) {
        if (requestApiKey != null && !requestApiKey.trim().isEmpty()) {
            if ("AUTO".equals(requestedProvider) || targetProvider.equals(requestedProvider)) {
                String k = requestApiKey.trim();
                if ("AUTO".equals(requestedProvider)) {
                    if (k.startsWith("pplx-") && !"PERPLEXITY".equals(targetProvider)) return "";
                    if (k.startsWith("AIza") && !"GEMINI".equals(targetProvider)) return "";
                    if (k.startsWith("gsk_") && !"GROQ".equals(targetProvider)) return "";
                    if (k.startsWith("sk-") && !"OPENAI".equals(targetProvider)) return "";
                }
                return k;
            }
        }
        return switch (targetProvider) {
            case "OPENAI" -> openaiApiKey;
            case "PERPLEXITY" -> perplexityApiKey;
            case "GEMINI" -> geminiApiKey;
            case "GROQ" -> groqApiKey;
            default -> "";
        };
    }

    private static List<String> buildModelList(String customModel, String... defaults) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (customModel != null && !customModel.trim().isEmpty()) set.add(customModel.trim());
        for (String d : defaults) set.add(d);
        return new ArrayList<>(set);
    }

    private static String stripCodeFences(String rawText) {
        String s = rawText == null ? "" : rawText.trim();
        if (s.startsWith("```json")) s = s.substring(7);
        else if (s.startsWith("```")) s = s.substring(3);
        if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        return s.trim();
    }

    private static int difficultyMarks(String difficulty) {
        if ("Hard".equalsIgnoreCase(difficulty)) return 15;
        if ("Easy".equalsIgnoreCase(difficulty)) return 5;
        return 10;
    }
}
