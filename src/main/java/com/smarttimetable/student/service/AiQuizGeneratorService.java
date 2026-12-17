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
        QuestionTemplate(String stem, String[] options, int correctIndex, String concept, String explanation) {
            this(stem, options, correctIndex, concept, explanation, null);
        }
    }

    /**
     * Tracks exact normalized stems, content-word token sets (for Jaccard paraphrase detection),
     * and concept+answer fingerprints to guarantee zero repeated or near-duplicate questions.
     */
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
                double threshold = tokens.size() <= 4 ? 0.72 : 0.58;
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
            "typically", "primarily", "usually", "normally", "strictly", "always"
    );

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
        factory.setConnectTimeout(12_000);
        factory.setReadTimeout(45_000);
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
        int count = Math.max(1, Math.min(20, rawCount));
        String provider = normalizeProvider(rawProvider);

        ExclusionIndex exclusionIndex = buildExclusionIndex(topic, difficulty, excludeQuestions, sectionId);
        List<String> warnings = new ArrayList<>();

        List<String> attemptChain = resolveProviderChain(provider);
        for (String target : attemptChain) {
            if ("BUILT_IN".equals(target)) break;
            String key = resolveApiKey(target, provider, requestApiKey);
            if (key == null || key.isBlank()) continue;

            try {
                GenerationResult ext = callExternalProviderWithRefinement(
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
                        ? "No external AI API key configured on server or form; used Built-In Agent v3 (" + difficulty + ")."
                        : null)
                : "External AI fallback (" + String.join("; ", warnings) + "); completed with Built-In Agent v3.";

        return new GenerationResult(
                synthesized,
                "Academic Smart Agent",
                "Zero-Repeat Stratifier v3 (" + difficulty + ")",
                difficulty,
                false,
                warnMsg,
                exclusionIndex.duplicatesBlocked
        );
    }

    private GenerationResult callExternalProviderWithRefinement(
            String target,
            String key,
            String requestModel,
            String topic,
            String notes,
            String difficulty,
            String qType,
            int count,
            ExclusionIndex exclusionIndex) throws Exception {

        int overshoot = Math.min(28, count + Math.max(4, (count + 1) / 2));
        GenerationResult firstPass = callExternalProvider(
                target, key, requestModel, topic, notes, difficulty, qType, count, overshoot, exclusionIndex);

        List<QuizQuestion> collected = new ArrayList<>(firstPass.questions());
        if (collected.size() > 0 && collected.size() < count) {
            int remaining = count - collected.size();
            int retryRequestCount = Math.min(12, remaining + 3);
            try {
                GenerationResult gapPass = callExternalProvider(
                        target, key, requestModel, topic, notes, difficulty, qType, remaining, retryRequestCount, exclusionIndex);
                collected.addAll(gapPass.questions());
            } catch (Exception ignored) {
                // Fall back to deterministic built-in top-up smoothly if follow-up rate-limits
            }
        }
        return new GenerationResult(
                collected.size() > count ? collected.subList(0, count) : collected,
                firstPass.providerUsed(),
                firstPass.modelUsed(),
                difficulty,
                true,
                firstPass.warning(),
                exclusionIndex.duplicatesBlocked
        );
    }

    private GenerationResult callExternalProvider(
            String provider,
            String apiKey,
            String customModel,
            String topic,
            String notes,
            String difficulty,
            String qType,
            int targetCount,
            int askCount,
            ExclusionIndex exclusionIndex) throws Exception {

        String prompt = buildExpertPrompt(topic, notes, difficulty, qType, askCount, exclusionIndex);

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
                body.put("temperature", 0.8);
                body.put("messages", List.of(
                        Map.of("role", "system", "content", "You are a strict university examination designer. Output ONLY a valid JSON array of 100% distinct, non-overlapping questions."),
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
                genConfig.put("temperature", 0.8);
                genConfig.put("topP", 0.95);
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
            if (questionText.length() < 10) continue;

            String itemDiff = isMixed
                    ? normalizeConcreteDifficulty(qNode.path("difficulty").asText(mixedDifficultyForIndex(result.size())))
                    : requestedDifficulty;
            int marks = difficultyMarks(itemDiff);
            String concept = qNode.path("topicConcept").asText(topic).trim();
            if (concept.isEmpty()) concept = topic;

            QuizQuestion q = new QuizQuestion();
            q.setQuestionText(questionText);
            q.setType(isDesc ? "DESCRIPTIVE" : "MCQ");
            q.setTopicConcept(concept);
            q.setDifficulty(itemDiff);
            q.setMarks(marks);
            q.setExplanation(qNode.path("explanation").asText(
                    "Evaluates " + itemDiff.toLowerCase(Locale.ROOT) + "-level mastery of " + concept + ".").trim());

            if (isDesc) {
                String ans = qNode.path("correctAnswer").asText("").trim();
                if (ans.isEmpty()) {
                    ans = "Explain the core mechanism, constraints, and practical trade-offs of " + concept + ".";
                }
                if (!exclusionIndex.tryAccept(questionText, concept, ans)) continue;
                q.setOptions("");
                q.setCorrectAnswer(ans);
            } else {
                List<String> opts = extractOptionsList(qNode.path("options"));
                if (opts.size() < 2) continue;
                if (opts.size() > 4) {
                    opts = new ArrayList<>(opts.subList(0, 4));
                }
                while (opts.size() < 4) {
                    String filler = "None of the listed options (" + (opts.size() + 1) + ")";
                    if (!opts.contains(filler)) opts.add(filler);
                    else opts.add("Alternative " + (opts.size() + 1));
                }
                String correctRaw = sanitizeOption(qNode.path("correctAnswer").asText(""));
                String matchedCorrect = opts.stream()
                        .filter(o -> o.equalsIgnoreCase(correctRaw))
                        .findFirst()
                        .orElseGet(() -> opts.stream()
                                .filter(o -> !correctRaw.isEmpty() && (o.toLowerCase(Locale.ROOT).contains(correctRaw.toLowerCase(Locale.ROOT))
                                        || correctRaw.toLowerCase(Locale.ROOT).contains(o.toLowerCase(Locale.ROOT))))
                                .findFirst()
                                .orElse(opts.get(0)));

                if (!exclusionIndex.tryAccept(questionText, concept, matchedCorrect)) continue;

                Collections.shuffle(opts, new Random(System.nanoTime() ^ result.size()));
                q.setOptions(String.join(",", opts));
                q.setCorrectAnswer(matchedCorrect);
            }
            result.add(q);
        }
        return result;
    }

    private List<String> extractOptionsList(JsonNode optionsNode) {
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

    private String sanitizeOption(String val) {
        if (val == null) return "";
        return val.trim().replaceAll("^[A-Da-d][).:]\\s+", "").replace(",", ";");
    }

    private String buildExpertPrompt(
            String topic,
            String notes,
            String difficulty,
            String qType,
            int askCount,
            ExclusionIndex exclusionIndex) {

        String bloomsGuidance;
        switch (difficulty.toLowerCase(Locale.ROOT)) {
            case "easy" -> bloomsGuidance = "EASY LEVEL (Bloom L1-L2 Remember & Understand, 5 marks):\n"
                    + "- Clear definitions, fundamental invariants, core syntax/terminology.\n"
                    + "- Direct unambiguous stems without trick wording.";
            case "hard" -> bloomsGuidance = "HARD LEVEL (Bloom L4-L6 Analyze, Evaluate & Design, 15 marks):\n"
                    + "- Scenario-driven engineering questions: edge cases, concurrency hazards, complexity bottlenecks, failure modes, architectural trade-offs.\n"
                    + "- Forbid shallow 'What is X?' questions; use realistic technical distractors.";
            case "mixed" -> bloomsGuidance = "BALANCED MIX (1/3 Easy L1-L2, 1/3 Medium L3-L4, 1/3 Hard L4-L6):\n"
                    + "- Distribute questions across Easy, Medium, and Hard difficulties.\n"
                    + "- Label each item's \"difficulty\" accurately as \"Easy\", \"Medium\", or \"Hard\".";
            default -> bloomsGuidance = "MEDIUM LEVEL (Bloom L3-L4 Apply & Differentiate, 10 marks):\n"
                    + "- Practical application, comparing two designs/algorithms, execution flow, debugging concrete cases.";
        }

        String excludeBlock = "";
        if (!exclusionIndex.exactStems.isEmpty()) {
            List<String> sampleEx = exclusionIndex.exactStems.stream().limit(40).toList();
            excludeBlock = "\nFORBIDDEN QUESTIONS & CONCEPTS — NEVER repeat, clone, or paraphrase any of these:\n- "
                    + String.join("\n- ", sampleEx) + "\n";
        }

        String notesSection = (notes != null && !notes.trim().isEmpty())
                ? "FACULTY SYLLABUS / LESSON NOTES (ground distinct questions in different facts from these notes):\n" + notes.trim()
                : "Draw upon university engineering curriculum depth for \"" + topic + "\".";

        return "You are a Precision Assessment Architect generating ZERO-DUPLICATE questions.\n\n"
                + "TOPIC: \"" + topic + "\"\n"
                + "QUESTION TYPE: " + qType + "\n"
                + "DIFFICULTY: " + difficulty + "\n"
                + "CANDIDATE COUNT TO RETURN: Exactly " + askCount + " non-overlapping questions\n\n"
                + "MANDATORY DIVERSITY RULES:\n"
                + "1. Every question MUST cover a DIFFERENT sub-topic/concept and test a DIFFERENT answer.\n"
                + "2. Do NOT rephrase the same definition or swap two words to make a second question.\n"
                + "3. Self-check your JSON list before outputting: verify 0 identical/paraphrased stems.\n\n"
                + bloomsGuidance + "\n\n"
                + notesSection + "\n"
                + excludeBlock + "\n"
                + "OUTPUT FORMAT:\n"
                + ("DESCRIPTIVE".equalsIgnoreCase(qType)
                        ? "1. Set \"options\": \"\" and put a complete rubric-ready model answer in \"correctAnswer\".\n"
                        : "1. Provide \"options\" as a JSON array of EXACTLY 4 distinct choices (replace internal commas with semicolons).\n"
                        + "2. \"correctAnswer\" MUST match one option verbatim.\n"
                        + "3. Vary option positions naturally across A/B/C/D.\n")
                + "4. Return ONLY a raw JSON array of objects with keys: "
                + "\"questionText\", \"type\", \"options\", \"correctAnswer\", \"explanation\", \"topicConcept\", \"difficulty\".";
    }

    /**
     * Built-In Zero-Repeat Academic Smart Agent v3:
     * 1. Grounds questions in faculty lesson notes across multiple cognitive frames.
     * 2. Uses word-boundary matching across 10 curated university CS/Engineering banks (150+ questions).
     * 3. Balances Easy/Medium/Hard when difficulty is Mixed.
     * 4. Uses ExclusionIndex (exact + Jaccard similarity + concept/answer deduplication).
     */
    private List<QuizQuestion> generateAdaptiveTopicQuestions(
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
                stratified.put(d, buildCandidatePool(topic, notes, d));
            }
            int safety = 0;
            while (result.size() < count && safety < count * 5) {
                String d = cycle[result.size() % cycle.length];
                List<QuestionTemplate> pool = stratified.get(d);
                boolean picked = false;
                Iterator<QuestionTemplate> it = pool.iterator();
                while (it.hasNext()) {
                    QuestionTemplate tpl = it.next();
                    it.remove();
                    String ans = tpl.options()[Math.max(0, Math.min(tpl.options().length - 1, tpl.correctIndex()))];
                    if (exclusionIndex.tryAccept(tpl.stem(), tpl.concept(), ans)) {
                        result.add(materializeQuestion(tpl, isDesc, d, difficultyMarks(d)));
                        picked = true;
                        break;
                    }
                }
                if (!picked) break;
                safety++;
            }
        } else {
            List<QuestionTemplate> pool = buildCandidatePool(topic, notes, difficulty);
            int marks = difficultyMarks(difficulty);
            for (QuestionTemplate tpl : pool) {
                if (result.size() >= count) break;
                String ans = tpl.options()[Math.max(0, Math.min(tpl.options().length - 1, tpl.correctIndex()))];
                if (!exclusionIndex.tryAccept(tpl.stem(), tpl.concept(), ans)) continue;
                result.add(materializeQuestion(tpl, isDesc, difficulty, marks));
            }
        }

        // Fallback diverse analytical questions if requested count still needs unique coverage
        if (result.size() < count) {
            List<QuestionTemplate> analyticalPool = buildDiverseAnalyticalTemplates(topic, isMixed ? "Medium" : difficulty);
            Collections.shuffle(analyticalPool, new Random(System.nanoTime()));
            for (QuestionTemplate dyn : analyticalPool) {
                if (result.size() >= count) break;
                String itemDiff = dyn.difficulty() != null ? dyn.difficulty()
                        : (isMixed ? mixedDifficultyForIndex(result.size()) : difficulty);
                String ans = dyn.options()[Math.max(0, Math.min(dyn.options().length - 1, dyn.correctIndex()))];
                if (!exclusionIndex.tryAccept(dyn.stem(), dyn.concept(), ans)) continue;
                result.add(materializeQuestion(dyn, isDesc, itemDiff, difficultyMarks(itemDiff)));
            }
        }

        return result;
    }

    private List<QuestionTemplate> buildCandidatePool(String topic, String notes, String difficulty) {
        List<QuestionTemplate> pool = new ArrayList<>();
        if (notes != null && !notes.trim().isEmpty()) {
            pool.addAll(synthesizeQuestionsFromNotes(topic, notes, difficulty));
        }
        List<QuestionTemplate> domainPool = getDomainBankForTopic(topic, difficulty);
        Collections.shuffle(domainPool, new Random(System.nanoTime()));
        pool.addAll(domainPool);

        List<QuestionTemplate> generalPool = getGeneralDifficultyTemplates(topic, difficulty);
        Collections.shuffle(generalPool, new Random(System.nanoTime() ^ 0x5DEECE66DL));
        pool.addAll(generalPool);
        return pool;
    }

    private QuizQuestion materializeQuestion(QuestionTemplate tpl, boolean isDesc, String difficulty, int marks) {
        QuizQuestion q = new QuizQuestion();
        q.setQuestionText(tpl.stem());
        q.setType(isDesc ? "DESCRIPTIVE" : "MCQ");
        q.setDifficulty(difficulty);
        q.setMarks(marks);
        q.setTopicConcept(tpl.concept());
        q.setExplanation(tpl.explanation());

        if (isDesc) {
            q.setOptions("");
            q.setCorrectAnswer(tpl.options()[tpl.correctIndex()] + " — " + tpl.explanation());
        } else {
            List<String> cleanOpts = new ArrayList<>();
            for (String opt : tpl.options()) {
                cleanOpts.add(sanitizeOption(opt));
            }
            String correctOpt = cleanOpts.get(Math.max(0, Math.min(cleanOpts.size() - 1, tpl.correctIndex())));
            Collections.shuffle(cleanOpts, new Random(System.nanoTime()));
            q.setOptions(String.join(",", cleanOpts));
            q.setCorrectAnswer(correctOpt);
        }
        return q;
    }

    private List<QuestionTemplate> synthesizeQuestionsFromNotes(String topic, String notes, String difficulty) {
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

        for (int i = 0; i < Math.min(cleanFacts.size(), 12); i++) {
            String fact = cleanFacts.get(i).replace(",", ";");
            String shortFact = fact.length() > 115 ? fact.substring(0, 112) + "..." : fact;
            String stem;
            String[] opts;
            String concept = topic + " — Concept " + (i + 1);

            int variant = i % 4;
            if ("Easy".equalsIgnoreCase(difficulty)) {
                stem = switch (variant) {
                    case 0 -> "Based on the lecture notes on " + topic + ", which definition or principle is accurate?";
                    case 1 -> "In " + topic + ", what core takeaway directly aligns with note section #" + (i + 1) + "?";
                    case 2 -> "Which statement faithfully summarizes a fundamental rule from the " + topic + " study material?";
                    default -> "When reviewing core terminology in " + topic + ", which statement from the syllabus holds true?";
                };
                opts = new String[]{
                        shortFact,
                        topic + " operates solely without structured input or validation",
                        "It forces all operations to complete in fixed O(1) clock cycles",
                        "It applies only when hardware memory is disabled"
                };
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                stem = switch (variant) {
                    case 0 -> "Given the " + topic + " constraint \"" + shortFact + "\", what breaks under high-concurrency or edge-case load if ignored?";
                    case 1 -> "Analyze this engineering rule for " + topic + ": \"" + shortFact + "\". Which design failure arises if violated?";
                    case 2 -> "When auditing an architecture built around \"" + shortFact + "\" in " + topic + ", which invariant is MOST critical?";
                    default -> "In production systems applying " + topic + ", why must engineers strictly enforce: \"" + shortFact + "\"?";
                };
                opts = new String[]{
                        "Violating that invariant leads to state corruption, bottlenecks, or incorrect behavior under load",
                        "Modern compilers automatically remove all runtime costs of violating it",
                        "Single-threaded execution eliminates the underlying architectural constraint",
                        "Adding redundant network retries permanently resolves invariant breaks"
                };
            } else {
                stem = switch (variant) {
                    case 0 -> "When applying \"" + shortFact + "\" while designing a " + topic + " module, which action is soundest?";
                    case 1 -> "How should a practitioner operationalize this " + topic + " guideline: \"" + shortFact + "\"?";
                    case 2 -> "If an implementation in " + topic + " contradicts \"" + shortFact + "\", what is the recommended fix?";
                    default -> "In practical engineering for " + topic + ", why does \"" + shortFact + "\" guide module structure?";
                };
                opts = new String[]{
                        "Enforce the rule cleanly at design time and verify behavior across boundary test cases",
                        "Bypass the rule during asynchronous or multi-user flows",
                        "Ignore the specification until integration failures appear in staging",
                        "Replace automated checks with manual print debugging"
                };
            }
            list.add(new QuestionTemplate(stem, opts, 0, concept, "Grounded in faculty notes: " + shortFact));
        }
        return list;
    }

    private static boolean matchesTopicWord(String text, String... keywords) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (kw.contains(" ")) {
                if (lower.contains(kw)) return true;
            } else {
                if (Pattern.compile("\\b" + Pattern.quote(kw) + "\\b").matcher(lower).find()) return true;
            }
        }
        return false;
    }

    private List<QuestionTemplate> getDomainBankForTopic(String topic, String difficulty) {
        List<QuestionTemplate> out = new ArrayList<>();

        if (matchesTopicWord(topic, "data structure", "data structures", "dsa", "linked list", "tree", "trees", "stack", "queue", "algorithm", "algorithms", "sorting", "graph", "graphs", "heap")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which linear data structure enforces LIFO (Last-In First-Out) insertion and removal?", new String[]{"Stack", "Queue", "Binary Search Tree", "Adjacency List"}, 0, "Linear Structures", "A stack pushes and pops from the top end in LIFO order."));
                out.add(new QuestionTemplate("What does each node in a singly linked list store besides its data payload?", new String[]{"A pointer/reference to the next node", "Two parent pointers", "A hash bucket index", "An adjacency matrix row"}, 0, "Linked Lists", "Each singly linked list node holds data plus one next reference."));
                out.add(new QuestionTemplate("In a standard FIFO Queue, at which end are new elements inserted during enqueue?", new String[]{"At the rear/tail end", "Only at index 0 by shifting", "At the middle node", "At the root parent"}, 0, "Queues", "FIFO queues enqueue at the rear and dequeue from the front."));
                out.add(new QuestionTemplate("What is the worst-case time complexity of searching an unsorted array of n elements sequentially?", new String[]{"O(n)", "O(1)", "O(log n)", "O(n^2)"}, 0, "Time Complexity", "Sequential scan inspects up to n elements when unsorted."));
                out.add(new QuestionTemplate("Which binary tree traversal visits Left subtree, then Root, then Right subtree?", new String[]{"Inorder traversal", "Preorder traversal", "Postorder traversal", "Level-order BFS"}, 0, "Trees", "Inorder (Left-Root-Right) yields sorted keys on a Binary Search Tree."));
                out.add(new QuestionTemplate("Which data structure maps keys directly to array indices via a hash function for O(1) average lookup?", new String[]{"Hash Table", "Doubly Linked List", "Adjacency Matrix", "Circular Queue"}, 0, "Hashing", "Hash tables compute bucket slots from key hashes for fast average access."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why can Quicksort degrade to O(n^2) while Merge Sort stays O(n log n), and how does Introsort prevent it?", new String[]{"Adversarial pivot splits trigger deep recursion; Introsort switches to Heapsort past depth threshold", "Cache misses force bubble passes; fixed by static allocation", "Stack overflow prevents base cases; fixed by linked lists", "Merge steps fail on sorted slices; solved with binary search"}, 0, "Sorting & Introsort", "Introsort bounds worst-case Quicksort depth by switching to Heapsort."));
                out.add(new QuestionTemplate("In Floyd's cycle-finding algorithm on a linked list, once slow and fast pointers collide, how is the cycle entry found?", new String[]{"Reset one pointer to head and advance both by 1 step until they meet at the cycle start", "Advance only the fast pointer by 3 steps until null", "Sort node pointers using external merge sort", "Count nodes with a recursion stack of depth n"}, 0, "Pointer Algorithms", "Distance from head to cycle entry equals remaining cycle traversal from meeting node."));
                out.add(new QuestionTemplate("When inserting into an AVL tree triggers a Left-Right (LR) imbalance at node Z, what rotation sequence restores balance?", new String[]{"Left rotation on Z's left child followed by Right rotation on Z", "Single Left rotation directly on Z", "Two consecutive Right rotations on Z", "Deleting Z's right subtree"}, 0, "Self-Balancing Trees", "LR imbalance requires a double rotation: left on child, then right on ancestor."));
                out.add(new QuestionTemplate("Which graph condition invalidates Dijkstra's greedy shortest-path settlement?", new String[]{"Negative-weight edges reachable from the source vertex", "Multiple vertices having zero out-degree", "Disjoint connected components", "Uniform positive edge weights"}, 0, "Shortest Paths", "Greedy relaxation fails with negative weights where Bellman-Ford is required."));
                out.add(new QuestionTemplate("Why does deletion in an open-addressing hash table require a tombstone marker instead of resetting the slot to NULL?", new String[]{"Setting NULL breaks probe sequences prematurely and hides keys placed later", "NULL occupies double heap memory per slot", "Tombstones automatically convert linear probing to AVL trees", "Clearing to NULL alters the modulo table size"}, 0, "Open Addressing", "Lookups stop on NULL; tombstones preserve probe chains across deleted slots."));
                out.add(new QuestionTemplate("What property makes Kahn's topological sort algorithm detect whether a directed graph contains a cycle?", new String[]{"Total vertices emitted from the zero-indegree queue is strictly less than |V|", "Every edge weight becomes negative during BFS", "Minimum spanning tree exceeds |V| - 1 edges", "All vertices reach indegree zero simultaneously"}, 0, "DAG & Cycles", "Cycle members never drop to zero indegree so they are never dequeued."));
            } else {
                out.add(new QuestionTemplate("Which operation runs in O(1) in a singly linked list with a head pointer but O(n) in a contiguous array?", new String[]{"Prepending an element at the head of the structure", "Random index access a[i]", "Binary search on sorted values", "Computing element count"}, 0, "Linked Lists vs Arrays", "Inserting at head updates one next pointer; contiguous arrays shift all n items."));
                out.add(new QuestionTemplate("When running BFS on an unweighted graph from source S, what does the first discovery of vertex V guarantee?", new String[]{"It achieves the shortest path in terms of minimum edge count from S to V", "It maximizes total path cost", "It produces a valid topological ordering even with cycles", "It finishes after all deeper subtrees complete"}, 0, "Graph Traversal", "Level-by-level BFS discovery guarantees shortest unweighted path."));
                out.add(new QuestionTemplate("How do two LIFO stacks implement a FIFO queue with amortized O(1) time per operation?", new String[]{"Push onto an inbox stack and pour into an outbox stack only when outbox is empty", "Copy both stacks after every single push", "Sort the inbox stack on every peek", "Store only minimum items in the second stack"}, 0, "Stacks & Queues", "Each item moves between inbox and outbox at most once, giving O(1) amortized cost."));
                out.add(new QuestionTemplate("Which invariant must hold at every node in a binary Min-Heap?", new String[]{"Every parent key is less than or equal to the keys of its children", "Left child is always strictly less than right child", "All leaf nodes share identical values", "Inorder traversal produces sorted output"}, 0, "Heaps", "A Min-Heap enforces heap-order between parent and children only."));
                out.add(new QuestionTemplate("Why is Depth-First Search (DFS) naturally suited for detecting back-edges in directed graphs?", new String[]{"Tracking the active recursion stack distinguishes an ancestor back-edge from a cross-edge", "DFS evaluates vertices in non-decreasing edge weight order", "DFS stores an adjacency matrix inside a FIFO queue", "Back-edges only occur on undirected tree leaves"}, 0, "DFS Cycle Detection", "An edge to a node currently on the recursion path reveals a directed cycle."));
                out.add(new QuestionTemplate("When does Dynamic Programming beat pure Divide-and-Conquer like Merge Sort?", new String[]{"When recursive subproblems overlap heavily and exhibit optimal substructure", "When every subproblem is completely disjoint with zero shared states", "Only on fixed-length arrays under 10 elements", "Whenever memory allocation is strictly forbidden"}, 0, "Dynamic Programming", "Memoization avoids recomputing overlapping subproblems exponentially."));
            }
        } else if (matchesTopicWord(topic, "java", "oop", "oops", "spring", "spring boot", "jvm", "hibernate", "collections")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which Java keyword allows a subclass to inherit state and behavior from a parent class?", new String[]{"extends", "implements", "import", "package"}, 0, "Inheritance", "'extends' inherits a class while 'implements' realizes an interface."));
                out.add(new QuestionTemplate("Which runtime component executes compiled Java bytecode (.class files) across platforms?", new String[]{"Java Virtual Machine (JVM)", "SQL Query Planner", "BIOS Firmware", "DOM Renderer"}, 0, "JVM Fundamentals", "The JVM interprets and JIT-compiles bytecode independently of host OS."));
                out.add(new QuestionTemplate("Which Java access modifier limits member visibility strictly to the declaring class?", new String[]{"private", "public", "protected", "default"}, 0, "Encapsulation", "private members are hidden from all external classes."));
                out.add(new QuestionTemplate("Which OOP pillar protects object invariants by exposing fields through controlled methods?", new String[]{"Encapsulation", "Recursion", "Serialization", "Overloading"}, 0, "OOP Principles", "Encapsulation bundles data and validation methods inside a class."));
                out.add(new QuestionTemplate("Which Java collection guarantees unique elements with O(1) average lookup and no guaranteed ordering?", new String[]{"HashSet", "ArrayList", "LinkedList", "PriorityQueue"}, 0, "Collections", "HashSet backs uniqueness with a HashMap for fast average membership checks."));
                out.add(new QuestionTemplate("What does the 'final' keyword prevent when placed on a Java method parameter or variable?", new String[]{"Reassigning the variable or reference to another value", "Garbage collection of the JVM heap", "Throwing unchecked exceptions", "Declaring constructors in subclasses"}, 0, "Java Keywords", "A final reference cannot be reassigned after initialization."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why must overriding equals() in a Java domain class always be paired with a consistent hashCode()?", new String[]{"Hash-based collections require equal objects to share bucket hashes or lookups silently miss entries", "Javac fails to compile equals() without hashCode()", "Garbage collection compacts objects strictly by hashCode()", "JDBC uses hashCode() as a primary key index"}, 0, "equals/hashCode Contract", "Unequal hashCodes place equal objects into different HashMap/HashSet buckets."));
                out.add(new QuestionTemplate("Why does invoking a @Transactional method from another method inside the SAME Spring bean bypass transaction bounds?", new String[]{"Self-invocation calls 'this' directly instead of routing through the Spring AOP proxy", "Spring deletes @Transactional metadata on private fields", "H2 locks tables only for static methods", "BeanFactory recreates beans per SQL row"}, 0, "Spring AOP Proxies", "Spring transaction advice intercepts only calls entering via the proxy object."));
                out.add(new QuestionTemplate("What visibility guarantee does 'volatile' provide in the Java Memory Model, and why does i++ still fail thread safety?", new String[]{"Guarantees happens-before cross-thread visibility; i++ involves non-atomic read-modify-write steps", "Prevents context switches across CPU cores", "Replaces all synchronized blocks automatically", "Pins primitive variables permanently into CPU registers"}, 0, "Java Memory Model", "volatile guarantees visibility and ordering, not atomicity for compound increments."));
                out.add(new QuestionTemplate("Why can double-checked locking fail without 'volatile' on a singleton field in Java?", new String[]{"CPU/compiler reordering may publish a non-null reference before the constructor finishes writing fields", "Synchronized blocks refuse null comparisons", "Static fields cannot be initialized lazily", "JVM heap locks block multiple readers"}, 0, "Concurrency & Reordering", "volatile establishes happens-before across singleton construction and publication."));
                out.add(new QuestionTemplate("What most commonly triggers OutOfMemoryError: Metaspace in long-lived Spring applications?", new String[]{"Dynamic proxy/class generation paired with ClassLoader leaks preventing class metadata unloading", "Declaring local integer variables inside a loop", "Returning empty lists from REST endpoints", "Exceeding database connection timeout"}, 0, "JVM Memory Internals", "Class metadata lives in Metaspace and leaks if dynamically loaded ClassLoaders stay pinned."));
                out.add(new QuestionTemplate("How does ConcurrentHashMap avoid blocking all readers during concurrent updates in modern Java?", new String[]{"Uses volatile reads for lock-free lookups and fine-grained CAS / per-bin synchronization on writes", "Locks the entire heap across threads on every get()", "Serializes every read through a single worker queue", "Copies the full map into disk swap on every put()"}, 0, "Concurrent Collections", "CAS and bucket-level locking minimize contention while keeping reads lock-free."));
            } else {
                out.add(new QuestionTemplate("How does runtime method overriding differ from compile-time method overloading in Java?", new String[]{"Overriding keeps the same signature in a subclass for dynamic dispatch; overloading changes parameters in one scope", "Overloading requires subclass inheritance while overriding forbids it", "Overriding works only on static methods", "Both resolve strictly at compile time"}, 0, "Polymorphism", "Overriding resolves dynamically at runtime; overloading resolves statically by parameters."));
                out.add(new QuestionTemplate("Why is String immutable in Java, especially when used as a HashMap key or URL parameter?", new String[]{"Its cached hashCode stays invariant and callers cannot silently mutate shared keys or paths", "Immutable objects avoid allocating heap memory", "Mutable strings cannot pass through REST controllers", "It forces every String onto CPU L1 cache"}, 0, "Immutability", "Immutability guarantees thread-safety and hash stability in collections."));
                out.add(new QuestionTemplate("When should ArrayList be preferred over LinkedList in Java backend services?", new String[]{"When workloads rely on frequent indexed reads and cache-friendly sequential iteration", "Only when storing two fixed strings", "When random index lookup must be O(n)", "When O(1) arbitrary index insertion at midpoint is required"}, 0, "Collections Trade-offs", "Contiguous array backing gives O(1) indexed access and superior CPU cache locality."));
                out.add(new QuestionTemplate("What does the Spring IoC container automate across @Service and @Repository components?", new String[]{"Bean lifecycle management; configuration; and constructor/field dependency injection", "Translating HTML templates into machine code", "Managing browser localStorage directly", "Replacing SQL schemas on every request"}, 0, "Spring Dependency Injection", "IoC wires dependencies cleanly without tight manual instantiation."));
                out.add(new QuestionTemplate("What distinguishes a Checked Exception from an Unchecked RuntimeException in Java?", new String[]{"Checked exceptions must be explicitly caught or declared with throws at compile time", "RuntimeExceptions cannot be caught in try-catch blocks", "Checked exceptions bypass the JVM call stack", "Unchecked exceptions never inherit from Throwable"}, 0, "Exception Handling", "Checked exceptions enforce compile-time handling or declaration."));
                out.add(new QuestionTemplate("Why does try-with-resources prevent file descriptor and JDBC Connection leaks?", new String[]{"It automatically invokes close() on AutoCloseable resources even if exceptions occur", "It keeps every stream open until JVM shutdown", "It disables SQL transaction commits", "It converts checked exceptions into boolean flags"}, 0, "Resource Management", "AutoCloseable guarantees deterministic cleanup in reverse acquisition order."));
            }
        } else if (matchesTopicWord(topic, "dbms", "sql", "database", "databases", "normalization", "rdbms", "acid")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which relational constraint uniquely identifies each tuple in a table and forbids NULL values?", new String[]{"PRIMARY KEY", "FOREIGN KEY", "GROUP BY", "ORDER BY"}, 0, "Relational Keys", "A Primary Key guarantees unique non-null entity identification."));
                out.add(new QuestionTemplate("Which SQL clause filters individual table rows BEFORE GROUP BY aggregation runs?", new String[]{"WHERE", "HAVING", "ORDER BY", "DISTINCT"}, 0, "SQL Filtering", "WHERE filters base rows; HAVING filters aggregated groups."));
                out.add(new QuestionTemplate("In ACID database transaction properties, what does Atomicity guarantee?", new String[]{"Either every operation in a transaction commits or none takes effect", "Concurrent transactions run without locks", "Tables automatically replicate across continents", "Columns avoid duplicate values"}, 0, "ACID Properties", "Atomicity ensures all-or-nothing execution on failures."));
                out.add(new QuestionTemplate("Which SQL statement removes all rows from a table rapidly while preserving its schema definition?", new String[]{"TRUNCATE TABLE", "DROP TABLE", "CREATE VIEW", "ALTER COLUMN"}, 0, "DDL Commands", "DROP removes the table definition; TRUNCATE clears only its data."));
                out.add(new QuestionTemplate("What does a FOREIGN KEY constraint enforce between a child table and a parent table?", new String[]{"Referential integrity so child keys match an existing parent key (or NULL)", "Automatic full-text indexing of VARCHAR columns", "Descending sort order on inserts", "Immediate deletion of primary tables"}, 0, "Referential Integrity", "Foreign keys prevent orphaned child references."));
                out.add(new QuestionTemplate("Which SQL keyword eliminates duplicate rows from a SELECT query output?", new String[]{"DISTINCT", "COALESCE", "FILTER", "UNION_ALL"}, 0, "SQL Queries", "SELECT DISTINCT returns unique result combinations."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which concurrency anomalies remain possible under READ COMMITTED isolation?", new String[]{"Non-repeatable reads and phantom reads caused by concurrent committed transactions", "Dirty uncommitted writes leaking from rolled-back work", "Complete elimination of lock contention", "Automatic serialization of every query"}, 0, "Isolation Levels", "READ COMMITTED blocks dirty reads but does not lock ranges against subsequent commits."));
                out.add(new QuestionTemplate("How is Boyce-Codd Normal Form (BCNF) strictly stronger than Third Normal Form (3NF)?", new String[]{"Every non-trivial functional dependency X -> Y must have X as a superkey; even when Y is prime", "Tables must contain zero composite keys", "All foreign keys are removed from child schemas", "Multivalued attributes stay unsplit"}, 0, "Normalization (BCNF)", "3NF permits prime attributes on the RHS; BCNF mandates X is always a superkey."));
                out.add(new QuestionTemplate("Why can adding too many B+Tree indexes slow down write-heavy OLTP tables?", new String[]{"Every INSERT/UPDATE/DELETE must update multiple index pages and generate extra WAL I/O", "B+Trees block primary key lookups in WHERE clauses", "Indexes disable foreign key checks permanently", "Indexed tables forbid transactions"}, 0, "B+Tree Indexing Trade-offs", "Indexes speed selective reads at the expense of write amplification."));
                out.add(new QuestionTemplate("Why does Strict Two-Phase Locking (Strict 2PL) hold exclusive locks until transaction commit or abort?", new String[]{"To avoid cascading aborts from other transactions reading uncommitted changes", "To bypass deadlock detection permanently", "To eliminate WAL logging overhead", "To permit dirty reads cleanly"}, 0, "Concurrency Control", "Holding write locks until commit guarantees recoverability without cascading aborts."));
                out.add(new QuestionTemplate("Given a composite index on (department_id, semester, last_name), why does a filter on ONLY last_name skip index seek?", new String[]{"Leftmost prefix rule: entries sort by department_id first so trailing columns alone cannot narrow the tree", "Composite indexes support only DELETE statements", "VARCHAR columns cannot enter B+Tree leaf nodes", "Primary keys invalidate trailing index keys"}, 0, "Composite Index Prefix", "B+Tree navigation requires leading prefix key bounds unless index skip scan applies."));
                out.add(new QuestionTemplate("How does Write-Ahead Logging (WAL) guarantee Durability without flushing full data pages on every commit?", new String[]{"Sequential log records flush before commit; allowing random dirty heap pages to flush asynchronously later", "WAL deletes uncommitted heap tables on restart", "WAL disables checkpoints completely", "WAL compresses tables into read-only CSV files"}, 0, "Crash Recovery & WAL", "Sequential log writes ensure redo/undo recovery with minimal commit latency."));
            } else {
                out.add(new QuestionTemplate("How does LEFT JOIN output differ from INNER JOIN when a left-table row lacks a right-table match?", new String[]{"LEFT JOIN retains the left row with NULLs for right columns; INNER JOIN drops it", "INNER JOIN fills missing right fields with zeroes", "LEFT JOIN discards unmatched rows from both tables", "Both return identical outputs in all cases"}, 0, "SQL Joins", "LEFT JOIN preserves every row from the left relation."));
                out.add(new QuestionTemplate("What anomaly does Second Normal Form (2NF) specifically eliminate after 1NF?", new String[]{"Partial dependencies where a non-key column depends on part of a composite key", "All integer foreign key references", "Every nullable timestamp column", "Transitive dependencies across surrogate IDs"}, 0, "Normalization (2NF)", "2NF removes partial dependencies on composite primary keys."));
                out.add(new QuestionTemplate("Why do PreparedStatements stop SQL injection attacks cleanly?", new String[]{"Bind values are transmitted separately as typed literal data rather than parsed as SQL syntax", "They hash every SQL string with SHA-256", "They strip all spaces inside SELECT queries", "They execute queries inside the browser sandbox"}, 0, "SQL Security", "Separation of SQL grammar and parameters neutralizes injected payloads."));
                out.add(new QuestionTemplate("In SQL query execution, what is the role of HAVING compared to WHERE?", new String[]{"WHERE filters rows prior to grouping; HAVING filters grouped aggregates after GROUP BY", "HAVING runs before FROM and JOIN clauses", "WHERE supports only aggregate functions like COUNT(*)", "GROUP BY executes after ORDER BY"}, 0, "Aggregation Order", "HAVING evaluates conditions on aggregated groups."));
                out.add(new QuestionTemplate("What happens automatically on delete of a parent row when a child foreign key specifies ON DELETE CASCADE?", new String[]{"Referencing child records are automatically deleted alongside the parent", "Child rows convert to detached JSON logs", "The database drops the entire parent table", "Child rows keep invalid dangling foreign keys"}, 0, "Cascading Actions", "ON DELETE CASCADE propagates parent removal to referencing child tuples."));
                out.add(new QuestionTemplate("Why should Third Normal Form (3NF) remove transitive functional dependencies (A -> B -> C)?", new String[]{"To prevent update/insertion anomalies when non-key attributes depend on other non-key fields", "To force every table to hold only 2 columns", "To forbid composite keys across relationships", "To remove the need for primary keys"}, 0, "Normalization (3NF)", "Non-key attributes should depend directly on the key, the whole key, and nothing but the key."));
            }
        } else if (matchesTopicWord(topic, "operating system", "operating systems", "os", "deadlock", "deadlocks", "scheduling", "paging", "virtual memory", "semaphore")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which non-preemptive CPU scheduler dispatches processes strictly in order of arrival?", new String[]{"First-Come First-Served (FCFS)", "Round Robin", "Shortest Remaining Time First", "Multilevel Feedback Queue"}, 0, "CPU Scheduling", "FCFS executes ready tasks strictly in arrival order."));
                out.add(new QuestionTemplate("Which OS mechanism saves the current Process Control Block (PCB) state and loads the next process onto the CPU?", new String[]{"Context Switch", "DNS Resolution", "Sector Formatting", "Static Linking"}, 0, "Process Management", "Context switching swaps register/stack state between processes."));
                out.add(new QuestionTemplate("How many Coffman conditions must hold simultaneously for a resource deadlock to arise?", new String[]{"All 4 (Mutual Exclusion; Hold & Wait; No Preemption; Circular Wait)", "Only 1 condition", "Exactly 2 conditions", "None; deadlocks happen without waits"}, 0, "Deadlocks", "Preventing any one of the four Coffman conditions eliminates deadlock."));
                out.add(new QuestionTemplate("Which memory architecture lets programs exceed physical RAM capacity via page backing on disk?", new String[]{"Virtual Memory (Demand Paging)", "Real-Mode Segmentation", "DMA Polling", "ROM Shadowing"}, 0, "Virtual Memory", "Virtual memory maps active pages to RAM frames dynamically."));
                out.add(new QuestionTemplate("What trap occurs when a process references a virtual page marked invalid/not present in RAM?", new String[]{"Page Fault", "Branch Hit", "System Call Return", "Clock Overflow"}, 0, "Demand Paging", "A page fault invokes the OS handler to load the missing page from disk."));
                out.add(new QuestionTemplate("What is a Zombie process in UNIX/Linux process lifecycles?", new String[]{"A terminated child whose exit status has not yet been collected via wait() by its parent", "An uninterruptible kernel thread looping forever", "A daemon consuming 100% network bandwidth", "A thread without a virtual address space"}, 0, "Process States", "Exit codes remain in the process table until the parent calls wait()."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("What drives Virtual Memory Thrashing and how does a Working-Set scheduler stabilize throughput?", new String[]{"Processes page-fault continuously when aggregate working sets exceed physical frames; resolved by suspending excess processes", "CPU frequency stalls on TLB hits; resolved by flushing registers", "Interrupt handlers spin without stacks; fixed by FCFS", "Swap partitions shrink RAM size; fixed by disabling paging"}, 0, "Memory Thrashing", "Thrashing happens when total resident frame demand exceeds physical RAM."));
                out.add(new QuestionTemplate("How does Priority Inheritance mitigate Priority Inversion in real-time operating systems?", new String[]{"Temporarily boosts a low-priority lock holder to the blocked waiter's priority so medium tasks cannot preempt it", "Preempts all kernel interrupts permanently", "Assigns FIFO paging to CPU caches", "Replaces mutex locks with busy-wait sleep(0)"}, 0, "Real-Time Scheduling", "Boosting the lock owner lets it exit the critical section promptly."));
                out.add(new QuestionTemplate("Why is a hardware Translation Lookaside Buffer (TLB) indispensable in 4-level/5-level 64-bit page tables?", new String[]{"Without TLB caching; every virtual memory access would incur 4+ sequential RAM walks", "TLB replaces physical DRAM sticks completely", "Page tables exceed 64-bit pointers otherwise", "TLB encrypts user-space heap allocations"}, 0, "MMU & TLB", "TLB caches recent virtual-to-physical frame translations at register speed."));
                out.add(new QuestionTemplate("Which page replacement algorithm can suffer MORE page faults when allocated MORE physical frames (Belady's Anomaly)?", new String[]{"FIFO (First-In First-Out)", "LRU (Least Recently Used)", "Optimal (Belady's MIN)", "LFU stack-ordered variants"}, 0, "Page Replacement", "FIFO lacks the stack property so extra frames can worsen fault counts."));
                out.add(new QuestionTemplate("Why does POSIX fork() avoid copying megabytes of parent RAM immediately in modern kernels?", new String[]{"Copy-on-Write (CoW) shares read-only physical frames until either parent or child modifies a page", "fork() reuses the parent's exact same PID and PCB", "Child processes execute directly without page tables", "The kernel serializes parent heap pages onto SSD"}, 0, "Copy-on-Write", "CoW duplicates individual physical frames lazily only on write faults."));
                out.add(new QuestionTemplate("What fundamental defect does Peterson's software lock solution face on modern multi-core out-of-order CPUs without memory barriers?", new String[]{"Hardware store buffers/reordering can let both cores miss each other's flag updates and enter critically together", "It allocates unbounded kernel heap memory", "It works only on single-threaded batch OSes", "It forces page faults on every spin loop"}, 0, "Synchronization Hardware", "Sequential consistency assumptions break under store-load reordering without barriers."));
            } else {
                out.add(new QuestionTemplate("What happens in Round Robin scheduling when the time quantum q is tuned far smaller than typical context-switch cost?", new String[]{"Frequent context switching consumes CPU time and degrades effective throughput", "Waiting time drops linearly to zero", "It degenerates identically into Shortest Job First", "I/O-bound jobs starve permanently"}, 0, "Round Robin Tuning", "Overly small quanta waste cycles in frequent PCB saves/restores."));
                out.add(new QuestionTemplate("How does Internal Fragmentation differ from External Fragmentation in memory allocation?", new String[]{"Internal wastes unused bytes inside fixed allocated blocks; external leaves uncontiguous small free holes between blocks", "Internal affects only SSD storage while external affects CPU registers", "External occurs only in fixed equal-size page frames", "Both describe identical pointer bugs"}, 0, "Memory Allocation", "Fixed paging yields internal waste; variable contiguous allocation creates external gaps."));
                out.add(new QuestionTemplate("How does a Binary Mutex differ semantically from a Counting Semaphore?", new String[]{"A mutex enforces strict owning-thread release semantics; a semaphore signals permit counts across threads", "A mutex permits unlimited concurrent owners", "Semaphores work only inside single-threaded scripts", "Mutexes run inside network switches"}, 0, "Synchronization Primitives", "Mutexes track ownership; counting semaphores coordinate resource permits or signals."));
                out.add(new QuestionTemplate("When does Banker's Algorithm approve an incoming resource request?", new String[]{"Only when simulating the grant still preserves a safe execution sequence for all processes", "Whenever at least 1 resource instance remains idle", "Strictly for the oldest PID regardless of max claim", "After aborting lower-priority processes"}, 0, "Deadlock Avoidance", "Banker's refuses transitions that could lead to an unsafe state."));
                out.add(new QuestionTemplate("Why is switching between threads of the SAME process significantly faster than switching between independent processes?", new String[]{"Threads share virtual address space/page tables and open files so TLB flush overhead is avoided", "Threads do not require CPU registers", "Process switches require formatting disk swap", "Threads cannot encounter synchronization waits"}, 0, "Threads vs Processes", "Shared address maps eliminate full CR3/TLB invalidation."));
                out.add(new QuestionTemplate("Why can Shortest Job First (SJF) suffer from starvation unless paired with aging?", new String[]{"A steady stream of short jobs can indefinitely delay long-running CPU bursts", "SJF schedules longest jobs ahead of interactive tasks", "Round-robin timers cancel long jobs automatically", "FCFS queues overwrite PCB priorities"}, 0, "Starvation & Aging", "Aging gradually boosts waiting processes to guarantee eventual progress."));
            }
        } else if (matchesTopicWord(topic, "computer network", "computer networks", "cn", "networking", "tcp", "udp", "ip", "routing", "http", "dns", "osi")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which OSI layer is responsible for logical IP addressing and packet routing across heterogeneous networks?", new String[]{"Network Layer (Layer 3)", "Physical Layer (Layer 1)", "Data Link Layer (Layer 2)", "Presentation Layer (Layer 6)"}, 0, "OSI Model", "Layer 3 handles IP addressing and end-to-end routing."));
                out.add(new QuestionTemplate("Which Transport Layer protocol provides reliable, ordered, connection-oriented byte streams?", new String[]{"TCP", "UDP", "ICMP", "ARP"}, 0, "Transport Protocols", "TCP provides acknowledgments, retransmissions, and congestion control."));
                out.add(new QuestionTemplate("What network service translates human-readable domain names into IP addresses?", new String[]{"DNS", "DHCP", "NAT", "SMTP"}, 0, "Application Protocols", "DNS resolves hostnames to IPv4/IPv6 records."));
                out.add(new QuestionTemplate("At which OSI layer do Ethernet switches inspect MAC addresses to forward frames within a LAN?", new String[]{"Data Link Layer (Layer 2)", "Network Layer (Layer 3)", "Session Layer (Layer 5)", "Application Layer (Layer 7)"}, 0, "LAN Switching", "Switches forward Layer-2 frames using MAC address tables."));
                out.add(new QuestionTemplate("What does ARP (Address Resolution Protocol) map within a local subnet?", new String[]{"A known IPv4 address to its corresponding Layer-2 MAC address", "A domain URL to a TLS certificate", "A TCP port to a process ID", "An AS number to BGP hops"}, 0, "ARP", "ARP resolves local next-hop IP addresses into Ethernet MAC addresses."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("In TCP congestion control, how does Fast Recovery differ from an RTO timeout drop in cwnd?", new String[]{"3 duplicate ACKs cut cwnd roughly in half (to ssthresh) without dropping all the way to 1 MSS like timeout", "Fast Recovery zeroes cwnd and closes the socket", "Timeout triggers AIMD doubling instead of slow start", "Duplicate ACKs bypass sequence numbers permanently"}, 0, "TCP Congestion Control", "3 dup-ACKs signal mild congestion (packet still arriving), whereas RTO signals severe path blackout."));
                out.add(new QuestionTemplate("Why can BGP routing policies prefer a longer AS-Path over a shorter one on the Internet?", new String[]{"BGP enforces business/economic local-preference policies (customer routes over transit peers) rather than shortest hop count", "BGP lacks loop prevention metrics", "Short AS-paths force UDP fragmentation", "BGP runs strictly inside single LAN switches"}, 0, "BGP Policy Routing", "Inter-domain routing prioritizes economic relationships via LocalPref before AS-Path length."));
                out.add(new QuestionTemplate("How does HTTP/2 solve head-of-line blocking at the application layer, yet still remain vulnerable at TCP?", new String[]{"Multiplexes independent streams over one TCP connection; any single lost TCP packet still stalls all streams in kernel", "Splits each asset across 50 separate UDP ports", "Eliminates TLS encryption headers", "Replaces TCP sequence numbers with DNS TXT queries"}, 0, "HTTP/2 & QUIC", "Application multiplexing cannot bypass TCP's strict in-order byte delivery (addressed by QUIC/HTTP3)."));
                out.add(new QuestionTemplate("Why does TCP require a TIME_WAIT state lasting 2*MSL after closing an active connection?", new String[]{"Ensures delayed duplicate segments from the old connection expire and lets a retransmitted final ACK arrive", "Forces routers to flush ARP caches", "Compresses HTTP payloads asynchronously", "Blocks SYN-ACK flooding permanently"}, 0, "TCP State Machine", "2*MSL protects new 4-tuple connections from stray old packets."));
                out.add(new QuestionTemplate("What causes TCP Silly Window Syndrome and how do Nagle + Clark algorithms prevent it?", new String[]{"Tiny 1-byte segments waste 40-byte headers; solved by coalescing small sends and delaying tiny window updates", "Buffer sizes exceed 100GB on switches", "DNS TTL expires mid-handshake", "ARP broadcasts collide with ICMP pings"}, 0, "TCP Efficiency", "Delaying trivial segments avoids disproportionate header-to-payload overhead."));
            } else {
                out.add(new QuestionTemplate("How does TCP's 3-way handshake establish initial sequence synchronization cleanly?", new String[]{"Client sends SYN -> Server replies SYN-ACK -> Client sends ACK before data transfer", "Client broadcasts UDP -> Router responds -> HTTP starts", "Server sends FIN -> Client responds SYN -> TLS closes", "Only 1 packet without ACK starts bidirectional streams"}, 0, "TCP Handshake", "SYN / SYN-ACK / ACK synchronizes sequence numbers in both directions."));
                out.add(new QuestionTemplate("How does Distance-Vector routing (RIP/Bellman-Ford) differ from Link-State routing (OSPF/Dijkstra)?", new String[]{"Distance-Vector shares neighbor distance tables incrementally; Link-State floods full link topology for local SPF calculation", "OSPF forbids loop detection", "RIP scales better for massive multi-area backbones", "Link-State never uses hello packets"}, 0, "Routing Algorithms", "OSPF computes shortest paths over a complete Link-State Database for faster convergence."));
                out.add(new QuestionTemplate("What is the purpose of a Subnet Mask (CIDR prefix) such as /26 in IPv4?", new String[]{"Separates the network prefix bits from host address bits inside an IPv4 address", "Encrypts payload packets end-to-end", "Selects TCP port numbers dynamically", "Compresses MAC frames by 26%"}, 0, "Subnetting & CIDR", "CIDR masks determine network boundaries and usable host capacity."));
                out.add(new QuestionTemplate("Why is UDP preferred over TCP for live real-time VoIP audio or DNS single-packet lookups?", new String[]{"Lower latency and minimal overhead by avoiding handshake setup and retransmission stalls", "UDP guarantees 100% lossless in-order delivery", "UDP automatically scales bandwidth via slow-start", "TCP cannot carry binary bytes"}, 0, "TCP vs UDP", "Real-time apps tolerate slight packet loss rather than head-of-line retransmission delays."));
                out.add(new QuestionTemplate("How does NAPT (Port-based NAT) let hundreds of private LAN hosts share one public IPv4 address?", new String[]{"Rewrites source IP plus source port per flow inside an active translation table", "Assigns identical MAC addresses to all hosts", "Converts IPv4 packets directly into Ethernet VLAN tags", "Routes private 192.168.x.x directly across BGP"}, 0, "NAT & Ports", "Mapping unique ephemeral ports multiplexing flows onto one public IP."));
            }
        } else if (matchesTopicWord(topic, "cloud computing", "cloud", "cc", "aws", "azure", "gcp", "docker", "kubernetes", "virtualization", "serverless")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which cloud service model provides raw compute, storage, and virtual networks while the customer manages the OS?", new String[]{"Infrastructure as a Service (IaaS)", "Software as a Service (SaaS)", "Database Indexing Engine", "Content Delivery Router"}, 0, "Cloud Service Models", "IaaS rents virtualized infrastructure such as VMs, disks, and VPCs."));
                out.add(new QuestionTemplate("What software component sits between physical hardware and guest VMs to multiplex CPU and memory?", new String[]{"Hypervisor (VMM)", "REST Controller", "CSS Preprocessor", "DHCP Forwarder"}, 0, "Virtualization", "Hypervisors schedule and isolate multiple virtual machines per physical host."));
                out.add(new QuestionTemplate("Which cloud deployment model combines on-premises private infrastructure with public cloud bursting?", new String[]{"Hybrid Cloud", "Air-Gapped Monolith", "Bare-Metal Simplex", "Static Edge Cache"}, 0, "Deployment Models", "Hybrid cloud integrates private data centers with public cloud capacity."));
                out.add(new QuestionTemplate("How do Containers (e.g., Docker) share host resources differently from full Virtual Machines?", new String[]{"Containers share the host OS kernel via namespaces/cgroups rather than booting separate guest kernels", "Containers require nested BIOS hypervisors", "VMs cannot run Linux user space", "Containers forbid filesystem layering"}, 0, "Containers vs VMs", "Shared host kernels make containers lightweight and fast to start."));
                out.add(new QuestionTemplate("Which key NIST characteristic describes scaling cloud compute up or down automatically with workload?", new String[]{"Rapid Elasticity", "Manual Provisioning", "Static Pinning", "Physical Colocation"}, 0, "Cloud Characteristics", "Elasticity allocates and releases resources seamlessly with demand."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("In Serverless FaaS architectures, why do 'Cold Starts' spike tail latency and how do teams mitigate them?", new String[]{"Container provisioning + runtime initialization run on idle invocations; mitigated via provisioned concurrency and slim runtimes", "DNS fails permanently on HTTPS", "Object storage deletes IAM roles on invocation", "Serverless functions run without CPU caches"}, 0, "Serverless Trade-offs", "First-time sandbox boot delays are mitigated by warm concurrency pools."));
                out.add(new QuestionTemplate("How do Kubernetes Readiness Probes differ critically from Liveness Probes during traffic spikes?", new String[]{"Readiness removes the pod temporarily from Service endpoints without restarting; Liveness restarts stuck containers", "Readiness kills the entire worker node immediately", "Liveness disables pod horizontal autoscaling", "Both always terminate containers identically"}, 0, "Kubernetes Resilience", "Distinguishing transient overload (Readiness) from deadlock (Liveness) prevents cascading restart storms."));
                out.add(new QuestionTemplate("Under the CAP theorem during a network partition between cloud availability zones, what trade-off must a distributed store choose?", new String[]{"Choose either strict Consistency (reject writes on minority) or Availability (risk stale/divergent state)", "Guarantee both zero latency and unbounded disk speed without tradeoffs", "Force ACID joins across disconnected zones synchronously", "Disable replication completely"}, 0, "Distributed Cloud Systems", "When partitions happen, systems trade Consistency (CP) against Availability (AP)."));
                out.add(new QuestionTemplate("Why is stateless compute design essential for Horizontal Auto-Scaling behind cloud load balancers?", new String[]{"Any healthy instance can handle any request seamlessly when session state lives in external stores like Redis/DB", "Stateless services never use network sockets", "Load balancers forbid HTTPS encryption on stateful apps", "Horizontal scaling doubles CPU clock frequency per node"}, 0, "Cloud-Native Architecture", "Externalizing state allows seamless instance scale-in/scale-out."));
                out.add(new QuestionTemplate("How does multi-AZ Active-Active replication differ from Single-AZ backups regarding RPO and RTO?", new String[]{"Multi-AZ synchronous/near-sync replication achieves near-zero RPO/RTO across datacenter faults; backups restore with lag", "Single-AZ backups survive complete region outages automatically", "Active-Active drops availability during routine maintenance", "Backups eliminate network egress forever"}, 0, "High Availability & DR", "Cross-AZ replication protects uptime continuously beyond point-in-time snapshots."));
            } else {
                out.add(new QuestionTemplate("Compare PaaS (Platform as a Service) and IaaS regarding operational responsibility.", new String[]{"PaaS abstracts OS patching and runtime scaling so teams deploy code directly; IaaS requires managing the OS", "IaaS blocks SSH access to virtual machines", "PaaS manages end-user physical laptops", "Neither model supports web apps"}, 0, "PaaS vs IaaS", "PaaS shifts OS and runtime operations to the cloud vendor."));
                out.add(new QuestionTemplate("What security model assigns Cloud Vendors responsibility 'OF the cloud' and Customers responsibility 'IN the cloud'?", new String[]{"Shared Responsibility Model", "Zero-Validation Principle", "Flat Perimeter Trust", "Plaintext Mesh"}, 0, "Cloud Security", "Providers secure physical hosts/hypervisors; customers secure IAM, OS config, and data."));
                out.add(new QuestionTemplate("Why do cloud workloads place static assets in Object Storage + CDN instead of app server local disks?", new String[]{"High durability; unlimited scale; edge caching latency; and decoupling from ephemeral compute instances", "App servers cannot serve binary image bytes", "CDNs execute relational SQL migrations", "Object storage forbids HTTP downloads"}, 0, "Cloud Storage & CDN", "Ephemeral VM disks lose state on scaling; object storage + CDN optimize durability and global latency."));
                out.add(new QuestionTemplate("What Linux kernel features isolate a container's filesystem/network view and enforce CPU/RAM limits?", new String[]{"Namespaces (isolation) and cgroups (resource limits)", "BIOS virtualization and swap partitions", "DNS AAAA records and ARP proxies", "JVM bytecode verifiers"}, 0, "Container Internals", "Namespaces isolate views while cgroups throttle resource consumption."));
                out.add(new QuestionTemplate("How does Vertical Scaling differ from Horizontal Scaling in cloud capacity planning?", new String[]{"Vertical upgrades CPU/RAM of one machine (up to hardware limits); Horizontal adds more nodes behind a balancer", "Horizontal requires replacing every motherboard", "Vertical gives infinite single-node fault tolerance", "Both mean adding more monitors"}, 0, "Scaling Strategies", "Horizontal scaling removes single-machine ceilings and single points of failure."));
            }
        } else if (matchesTopicWord(topic, "full stack", "fsd", "web development", "react", "javascript", "node", "rest", "html", "css", "frontend", "backend")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which HTTP method is idempotent and used to replace or update an existing REST resource?", new String[]{"PUT", "POST", "CONNECT", "TRACE"}, 0, "REST & HTTP", "PUT replaces target state idempotently whereas POST typically creates new resources."));
                out.add(new QuestionTemplate("What browser mechanism restricts web scripts from calling APIs on a different origin unless explicitly permitted?", new String[]{"CORS (Cross-Origin Resource Sharing)", "CSS Flexbox", "Local Storage", "SQL Joins"}, 0, "Web Security & CORS", "Same-Origin Policy relies on CORS headers from the target API."));
                out.add(new QuestionTemplate("Which HTTP status code indicates the client failed authentication (missing or invalid credentials)?", new String[]{"401 Unauthorized", "200 OK", "301 Moved Permanently", "502 Bad Gateway"}, 0, "HTTP Status Codes", "401 signals unauthenticated access; 403 indicates forbidden permissions."));
                out.add(new QuestionTemplate("In React components, what distinguishes immutable 'props' from component 'state'?", new String[]{"Props are passed down from a parent component; state is managed internally by the component", "Props trigger database SQL commits automatically", "State cannot change after initial render", "React forbids props inside functional components"}, 0, "React Basics", "Props flow top-down read-only; state captures mutable local UI data."));
                out.add(new QuestionTemplate("Which browser API stores small key-value strings persistently in the browser across tab restarts?", new String[]{"localStorage", "volatileStack", "UDP Socket", "JDBC Pool"}, 0, "Browser Storage", "localStorage persists origin-scoped strings across browser restarts."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why can storing JWT tokens inside browser localStorage expose applications to XSS risks, and how do HttpOnly cookies help?", new String[]{"XSS JavaScript can read localStorage directly; HttpOnly cookies block document.cookie script access when paired with CSRF defense", "localStorage deletes tokens every 5 milliseconds", "HttpOnly cookies bypass HTTPS encryption", "JWT payloads cannot fit inside JSON headers"}, 0, "Auth Security (XSS/CSRF)", "HttpOnly cookies shield tokens from JS injection, requiring CSRF protections."));
                out.add(new QuestionTemplate("What triggers an unnecessary cascade of React child re-renders despite identical prop values, and how do memo + useCallback help?", new String[]{"Inline callbacks recreate fresh function references each parent render; memo + useCallback preserve referential equality", "DOM nodes vanish after setState()", "CSS selectors block state hooks", "React hooks execute inside a SQL transaction"}, 0, "React Performance", "Stable references avoid invalidating shallow prop comparisons."));
                out.add(new QuestionTemplate("Why does the Node.js Event Loop stall for ALL concurrent HTTP users if synchronous CPU-heavy work runs on the main thread?", new String[]{"Single-threaded JavaScript execution blocks polling the I/O event queue until the synchronous computation ends", "Node opens one physical OS process per CSS rule", "Event emitters flush TCP sockets to swap every tick", "Async/await disables worker threads permanently"}, 0, "Event Loop Architecture", "Blocking the single JS thread delays all queued callbacks and requests."));
                out.add(new QuestionTemplate("How do Optimistic UI updates paired with rollback preserve responsiveness without corrupting backend truth?", new String[]{"Update UI state immediately for zero perceived lag and revert cleanly with an error toast if the server rejects", "Write database commits from browser JS directly", "Ignore server HTTP 500 responses permanently", "Disable form validation completely"}, 0, "Full Stack UX Patterns", "Optimistic updates improve latency feel while maintaining server authority on failures."));
                out.add(new QuestionTemplate("Why do N+1 query bottlenecks happen in REST ORMs (like Hibernate/JPA) when serializing parent entities with LAZY collections?", new String[]{"Fetching N parent rows triggers N separate child SELECT queries during JSON serialization", "JOIN FETCH drops the primary key column", "SQL refuses returning more than 1 column", "ORM caches store only integer IDs"}, 0, "ORM Performance (N+1)", "JOIN FETCH or EntityGraph loads associations in one batched query."));
            } else {
                out.add(new QuestionTemplate("How do JWTs (JSON Web Tokens) enable stateless backend authentication across horizontal API servers?", new String[]{"Each server verifies the cryptographic signature locally without shared session memory lookup", "Servers synchronize browser RAM every millisecond", "JWTs encrypt passwords in plaintext CSS", "Clients sign tokens with the server's private key"}, 0, "Stateless Auth (JWT)", "Digitally signed JWT claims let any server validate identity independently."));
                out.add(new QuestionTemplate("Why does React use a Virtual DOM diffing reconciliation step instead of rebuilding real DOM trees blindly?", new String[]{"Computing minimal DOM mutations batches expensive browser layout reflows and repaints", "Real browsers forbid JavaScript from modifying HTML", "Virtual DOM compiles HTML into Java bytecode", "CSS styles cannot load without Virtual DOM"}, 0, "Virtual DOM", "Minimal diffs avoid costly full-page browser layout recalculations."));
                out.add(new QuestionTemplate("How does debouncing search input differ from throttling scroll events in frontend apps?", new String[]{"Debouncing waits until typing pauses for N ms; throttling limits execution to at most once per N ms interval", "Debouncing fires twice on every click", "Throttling blocks API fetch completely", "Both disable browser event listeners"}, 0, "Frontend Event Control", "Debounce groups bursty input; throttle caps steady-stream callback rate."));
                out.add(new QuestionTemplate("Why should passwords NEVER be encrypted reversibly or stored raw, instead using slow salted hashes like BCrypt?", new String[]{"Salted adaptive hashing makes rainbow tables and brute-force GPU cracking infeasible even after a DB leak", "BCrypt lets admins read users' plaintext passwords", "Salts compress password strings to 2 bytes", "Fast MD5 hashes prevent timing attacks better"}, 0, "Credential Hashing", "Per-user salts and high work factors resist offline brute-force attacks."));
                out.add(new QuestionTemplate("When calling an async API endpoint in JavaScript, what advantage does Promise.all() provide over sequential awaits?", new String[]{"Executes independent requests concurrently; reducing total wait time from sum to max latency", "Executes promises inside a background SQL trigger", "Automatically retries failed 404 responses 100 times", "Converts JSON payloads into synchronous blocking loops"}, 0, "Async Concurrency", "Parallel dispatch minimizes total round-trip wait when requests are independent."));
            }
        } else if (matchesTopicWord(topic, "ai", "ml", "machine learning", "deep learning", "aiml", "neural", "nlp", "data science")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("What distinguishes Supervised Learning from Unsupervised Learning?", new String[]{"Supervised learning trains on labeled input-output pairs; unsupervised discovers patterns in unlabeled data", "Unsupervised requires explicit ground-truth labels on every sample", "Supervised never computes error loss", "Both train exclusively via reinforcement rewards"}, 0, "ML Paradigms", "Labels guide supervised prediction whereas unsupervised finds structure/clusters."));
                out.add(new QuestionTemplate("What happens when a machine learning model suffers from Overfitting?", new String[]{"It memorizes training noise and gets high training accuracy but generalizes poorly to unseen test data", "It ignores training features completely", "It executes inference in O(1) time without weights", "Test accuracy exceeds 100%"}, 0, "Generalization & Overfitting", "Overfitted models capture training variance rather than underlying signal."));
                out.add(new QuestionTemplate("Which metric measures the proportion of predicted positives that are truly positive?", new String[]{"Precision", "Mean Squared Error", "Euclidean Norm", "Entropy"}, 0, "Classification Metrics", "Precision = TP / (TP + FP); Recall = TP / (TP + FN)."));
                out.add(new QuestionTemplate("What role does an Activation Function (e.g., ReLU) play in a neural network?", new String[]{"Introduces non-linearity so stacked layers can learn complex decision boundaries", "Compresses weights into SQL columns", "Deletes bias parameters after epoch 1", "Replaces training data labels"}, 0, "Neural Networks", "Without non-linear activations, deep layers collapse into one linear transformation."));
                out.add(new QuestionTemplate("Which clustering algorithm partitions unlabeled points around k iteratively updated centroids?", new String[]{"K-Means Clustering", "Logistic Regression", "Decision Tree ID3", "Naive Bayes"}, 0, "Clustering", "K-Means assigns points to nearest centroids and recalculates means until convergence."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why is Accuracy misleading on a 99:1 imbalanced fraud dataset, and which metrics should guide selection?", new String[]{"Predicting the majority class hits 99% accuracy with zero fraud detection; Precision-Recall AUC / F1 expose true minority performance", "Accuracy fails only when classes are evenly 50/50", "F1 increases bias on balanced datasets exclusively", "Mean Squared Error replaces classification probabilities"}, 0, "Imbalanced Evaluation", "PR-AUC and F1 measure minority-class detection rather than majority dominance."));
                out.add(new QuestionTemplate("How do Residual Skip Connections (ResNet) resolve vanishing gradients in very deep neural networks?", new String[]{"Identity shortcut paths allow gradients to flow backward directly across layers without exponential shrinkage", "Skip connections double learning rate per batch", "Residuals drop all activation functions completely", "They train networks without backpropagation"}, 0, "Deep Architectures", "Skip connections preserve gradient magnitude through deep backpropagation chains."));
                out.add(new QuestionTemplate("What causes Data Leakage during cross-validation when scaling features BEFORE splitting train/test folds?", new String[]{"Test distribution statistics (mean/variance) contaminate training preprocessing and inflate validation scores artificially", "StandardScaler overflows 64-bit floats", "Splitting first deletes all categorical columns", "Gradient descent refuses normalized inputs"}, 0, "Data Leakage", "Fit scalers/imputers strictly on training folds and transform validation folds using those fitted parameters."));
                out.add(new QuestionTemplate("How does Self-Attention in Transformers solve the sequential bottleneck of RNNs/LSTMs?", new String[]{"Computes pairwise token interactions across the entire sequence in parallel with O(1) path length between distant words", "Processes tokens strictly one word per clock tick", "Replaces embeddings with random decision trees", "Drops positional information permanently"}, 0, "Transformers & Attention", "Parallel matrix attention connects arbitrary positions directly without recurrent steps."));
                out.add(new QuestionTemplate("When balancing the Bias-Variance trade-off, why does increasing L2 (Ridge) regularization reduce variance?", new String[]{"Penalizing large squared weight magnitudes shrinks parameter sensitivity to noisy training samples", "L2 sets all weights to infinite values", "Regularization increases polynomial degree automatically", "It duplicates minority rows infinitely"}, 0, "Bias-Variance & Regularization", "Weight decay constrains model capacity to avoid fitting noise."));
            } else {
                out.add(new QuestionTemplate("Why do practitioners split datasets into Train, Validation, and Test sets rather than just Train and Test?", new String[]{"Validation tunes hyperparameters and model selection while keeping the final Test set strictly unseen for unbiased scoring", "Test sets cannot hold numeric columns", "Validation doubles physical GPU cores", "Training algorithms require three copies of identical rows"}, 0, "Model Validation", "Separating tuning (validation) from final evaluation (test) prevents hyperparameter overfitting."));
                out.add(new QuestionTemplate("How does Random Forest improve stability over a single unpruned Decision Tree?", new String[]{"Bagging bootstrap samples plus random feature subsets decorrelates trees and averages down variance", "Random Forest ignores labels during training", "A single tree always underfits all noisy features", "Random Forests eliminate weights from linear models"}, 0, "Ensemble Methods", "Averaging diverse decorrelated trees dramatically lowers prediction variance."));
                out.add(new QuestionTemplate("How does Gradient Descent update model parameters when minimizing a differentiable loss function?", new String[]{"Steps iteratively opposite the gradient direction scaled by the learning rate", "Jumps strictly toward maximum gradient values", "Randomly permutes labels every epoch", "Freezes weights after the first batch"}, 0, "Optimization", "Moving against the loss gradient reduces prediction error iteratively."));
                out.add(new QuestionTemplate("Why must Categorical variables like 'Department = CSE/ECE/IT' typically be One-Hot Encoded rather than integer-coded 1/2/3 for linear models?", new String[]{"Ordinal integers imply false numeric magnitude/order (IT > ECE > CSE) that distorts linear weights", "Integers fail compilation inside Python scripts", "One-Hot doubles floating-point precision automatically", "Linear models only accept null categories"}, 0, "Feature Engineering", "One-hot vectors prevent spurious ordinal assumptions across nominal classes."));
                out.add(new QuestionTemplate("What trade-off governs choosing the learning rate hyperparameter during neural network training?", new String[]{"Too high causes divergence/overshooting; too low stalls convergence in slow steps or local plateaus", "Higher learning rates shrink training batch size", "Zero learning rate learns fastest", "Learning rate only applies after deployment"}, 0, "Hyperparameter Tuning", "Step size balances convergence speed against training stability."));
            }
        } else if (matchesTopicWord(topic, "software engineering", "se", "sdlc", "agile", "scrum", "testing", "devops", "ci/cd")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Which SDLC model delivers software incrementally in short iterative sprints with continuous stakeholder feedback?", new String[]{"Agile / Scrum", "Big-Bang Waterfall", "Ad-Hoc Patching", "Sequential Lockstep"}, 0, "SDLC Models", "Agile sprints prioritize iterative delivery and adaptability."));
                out.add(new QuestionTemplate("What level of automated testing verifies an individual function or class isolated from external databases/networks?", new String[]{"Unit Testing", "Penetration Auditing", "Disaster Failover", "UAT"}, 0, "Software Testing", "Unit tests validate small cohesive logic units in isolation."));
                out.add(new QuestionTemplate("In Git workflows, what does creating a feature branch allow a team to do safely?", new String[]{"Develop and test changes independently before merging reviewed code into main", "Delete production databases automatically", "Bypass code reviews and CI checks permanently", "Run Java bytecode without a JDK"}, 0, "Version Control", "Feature branching isolates incomplete work from stable main."));
                out.add(new QuestionTemplate("What does CI (Continuous Integration) verify on every code commit pushed to a repository?", new String[]{"Automated builds and test suites pass cleanly so integration breaks surface immediately", "Physical servers reboot every midnight", "Customer invoices print automatically", "HTML pages skip CSS loading"}, 0, "CI/CD Pipelines", "CI detects build/test regressions immediately after commits."));
                out.add(new QuestionTemplate("Which testing approach evaluates software behavior purely from inputs/outputs without inspecting internal source lines?", new String[]{"Black-Box Testing", "White-Box Statement Coverage", "Static Bytecode Auditing", "Memory Profiling"}, 0, "Testing Techniques", "Black-box tests verify functional specs independent of internal implementation."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why is 'High Cohesion and Low Coupling' a foundational goal when architecting modular software?", new String[]{"Each module encapsulates one focused responsibility with minimal inter-module dependencies, localizing change impact", "Low coupling prevents interfaces from sharing any contracts", "High cohesion packs UI, SQL, and auth into one function", "Tightly coupled modules compile 10x faster"}, 0, "Modular Architecture", "Cohesive decoupled boundaries minimize ripple effects during maintenance."));
                out.add(new QuestionTemplate("In Blue-Green Deployment, how does release cutover minimize production downtime and rollback risk?", new String[]{"New version deploys/verifies on an idle Green stack before load balancer switches traffic cleanly with instant Blue fallback", "Code edits apply live over FTP without testing", "Databases drop old tables before launching Green", "Traffic duplicates randomly to broken pods"}, 0, "Deployment Strategies", "Dual environments give zero-downtime switching and instant rollback."));
                out.add(new QuestionTemplate("What distinguishes Mutation Testing from simple Line Coverage when assessing unit test quality?", new String[]{"Mutation testing injects subtle faults into code to verify tests actually fail when logic changes rather than merely executing lines", "Line coverage executes production traffic automatically", "Mutation testing deletes failing assertions", "Both measure only file size in bytes"}, 0, "Test Effectiveness", "High line coverage without strong assertions still passes broken mutants."));
                out.add(new QuestionTemplate("Why does Dependency Inversion (DIP) let domain business rules stay independent of specific databases or UI frameworks?", new String[]{"High-level policies depend on abstract interfaces implemented by low-level adapters rather than concrete DB drivers", "DIP deletes all abstract interfaces from code", "Databases invoke UI controllers directly", "Framework annotations compile into assembly"}, 0, "SOLID Architecture", "Depending on abstractions decouples core domain logic from infrastructure details."));
                out.add(new QuestionTemplate("Why is idempotency crucial for message consumers in event-driven microservices?", new String[]{"At-least-once delivery may redeliver messages after timeouts; idempotent handlers prevent duplicate side effects", "Brokers delete messages before sending once", "Non-idempotent consumers run faster on SQL inserts", "HTTP GET requests never cross network switches"}, 0, "Distributed Reliability", "At-least-once retries demand safe duplicate handling."));
            } else {
                out.add(new QuestionTemplate("How does Integration Testing complement Unit Testing in a CI pipeline?", new String[]{"Verifies real interactions across modules, repositories, and APIs that unit mocks alone abstract away", "Replaces all unit checks completely", "Tests solely CSS border colors", "Runs only after customer bug reports"}, 0, "Testing Pyramid", "Integration tests catch contract mismatches and query/serialization bugs between layers."));
                out.add(new QuestionTemplate("What principle does the Open-Closed Principle (OCP) promote for evolving software?", new String[]{"Modules should extend cleanly with new variants without editing stable tested core code", "Source files must be locked read-only forever", "All classes must remain concrete with zero interfaces", "Every function must edit global variables"}, 0, "SOLID Principles", "Extension via abstractions lowers regression risk on existing features."));
                out.add(new QuestionTemplate("How does Regression Testing protect product stability across feature sprints?", new String[]{"Re-runs existing automated tests after changes to confirm prior functionality did not silently break", "Tests only brand-new UI colors manually", "Skips test execution on Friday deployments", "Removes old API endpoints every sprint"}, 0, "Regression Safety", "Automated regression suites ensure new changes preserve existing behavior."));
                out.add(new QuestionTemplate("Why are small, frequent Pull Requests faster and safer to review than massive month-long merges?", new String[]{"Smaller diffs make defects easier to spot, avoid gnarly merge conflicts, and shorten CI feedback loops", "Large PRs disable compiler syntax checking", "Small PRs bypass Git commit history", "Reviewers only read line 1 of every file"}, 0, "Engineering Workflow", "Incremental PRs accelerate review quality and reduce merge risk."));
                out.add(new QuestionTemplate("What risk does Technical Debt introduce when teams repeatedly skip refactoring duplicated logic?", new String[]{"Bug fixes must be replicated everywhere and future feature velocity slows sharply", "Technical debt compiles programs faster at runtime", "Codebases automatically delete unused tests", "CPU clock speed decreases physically"}, 0, "Maintainability", "Accumulated structural friction raises modification cost and bug rate."));
            }
        } else if (matchesTopicWord(topic, "probability", "statistics", "ps", "ps-t", "discrete math", "discrete mathematics", "dm", "bayes")) {
            if ("Easy".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("For two mutually exclusive events A and B, what is P(A ∪ B)?", new String[]{"P(A) + P(B)", "P(A) * P(B)", "1 - P(A)", "P(A) / P(B)"}, 0, "Probability Axioms", "Mutually exclusive events have P(A ∩ B) = 0 so probabilities sum directly."));
                out.add(new QuestionTemplate("If a fair 6-sided die is tossed once, what is the expected value E[X] of the face rolled?", new String[]{"3.5", "3.0", "4.0", "6.0"}, 0, "Expectation", "(1+2+3+4+5+6)/6 = 21/6 = 3.5."));
                out.add(new QuestionTemplate("Which measure of central tendency resists extreme outlier skew best in skewed income data?", new String[]{"Median", "Arithmetic Mean", "Range", "Variance"}, 0, "Descriptive Statistics", "The median splits the middle rank regardless of extreme tail magnitudes."));
                out.add(new QuestionTemplate("What condition defines two events A and B as statistically independent?", new String[]{"P(A ∩ B) = P(A) * P(B)", "P(A ∩ B) = 0", "P(A) + P(B) = 1", "A is a subset of B"}, 0, "Independence", "Independence means knowing B does not alter the probability of A."));
                out.add(new QuestionTemplate("What is the sum of all probability masses in a valid discrete probability distribution?", new String[]{"1", "0", "n", "Infinity"}, 0, "Probability Distributions", "Total sample-space probability always equals 1."));
            } else if ("Hard".equalsIgnoreCase(difficulty)) {
                out.add(new QuestionTemplate("Why can a medical test with 99% sensitivity and 99% specificity still yield low Positive Predictive Value on rare 0.1% diseases?", new String[]{"False positives among the 99.9% healthy population outnumber true positives unless Bayes' prior base rate is accounted for", "Sensitivity exceeds specificity mathematically", "Independent trials violate the sum rule", "Standard deviation equals zero"}, 0, "Bayes' Theorem & Base Rate", "Bayes' theorem weights likelihoods by the low prior prevalence."));
                out.add(new QuestionTemplate("What does the Central Limit Theorem guarantee for sample means of i.i.d. random variables with finite variance as n grows?", new String[]{"Normalized sample means converge in distribution toward a Normal distribution regardless of original skew", "Every single raw observation becomes uniform", "Sample variance drops to negative values", "Correlation implies causation automatically"}, 0, "Central Limit Theorem", "Sampling averages become approximately Normal as sample size n increases."));
                out.add(new QuestionTemplate("Under Type I (α) vs Type II (β) hypothesis testing errors, what happens to β if you lower α strictly without changing sample size n?", new String[]{"False negative rate β increases because requiring stricter evidence rejects fewer borderline true effects", "Power (1 - β) rises automatically to 100%", "Both α and β drop identically to zero", "p-values become negative"}, 0, "Hypothesis Testing Trade-off", "At fixed n, tightening α raises the risk β of missing true alternatives."));
                out.add(new QuestionTemplate("Why does Var(X + Y) NOT equal Var(X) + Var(Y) when X and Y are correlated?", new String[]{"Linear combinations include 2 * Cov(X; Y); modifying total variance positively or negatively", "Expectation is non-linear for sums", "Variance swaps units with median", "Independent variables cannot share distributions"}, 0, "Covariance & Variance", "Var(X + Y) = Var(X) + Var(Y) + 2*Cov(X, Y)."));
                out.add(new QuestionTemplate("Why does checking 20 independent hypotheses at α = 0.05 inflate false discoveries without Bonferroni/FDR correction?", new String[]{"Expected probability of at least one false positive rises to 1 - 0.95^20 ≈ 64%", "p-values cancel each other to zero", "Sample sizes double automatically", "Chi-square tests ignore degrees of freedom"}, 0, "Multiple Testing Problem", "Multiple comparisons raise family-wise error rate without alpha adjustment."));
            } else {
                out.add(new QuestionTemplate("What does a Poisson distribution naturally model?", new String[]{"Count of rare independent events occurring in a fixed time or space interval at constant average rate λ", "Continuous heights around a symmetric bell curve", "Binary outcome of a single coin toss", "Uniformly random angles on a circle"}, 0, "Poisson Distribution", "Poisson captures discrete arrival counts per interval given rate λ."));
                out.add(new QuestionTemplate("How does Conditional Probability P(A|B) change the effective sample space?", new String[]{"Restricts outcomes exclusively to B and rescales P(A ∩ B) by P(B)", "Sets P(B) equal to zero", "Squares P(A) regardless of B", "Computes P(A) + P(B)"}, 0, "Conditional Probability", "P(A|B) = P(A ∩ B) / P(B) when P(B) > 0."));
                out.add(new QuestionTemplate("What does the Standard Deviation measure compared to the Mean?", new String[]{"Typical spread or dispersion of observations around the distribution's mean in original units", "The most frequent category mode", "Total count of rows in the dataset", "Maximum minus minimum value only"}, 0, "Dispersion Metrics", "Standard deviation quantifies spread as the square root of variance."));
                out.add(new QuestionTemplate("How do Permutations differ from Combinations in counting discrete arrangements?", new String[]{"Permutations distinguish selection order whereas Combinations treat order as irrelevant", "Combinations always exceed Permutations when r > 1", "Permutations forbid choosing from distinct sets", "Both evaluate n! in every case"}, 0, "Combinatorics", "Order matters for nPr; order does not matter for nCr."));
                out.add(new QuestionTemplate("If correlation r = +0.92 holds between two variables X and Y, what can you validly conclude?", new String[]{"X and Y exhibit strong positive linear co-movement; though causation is not proven without controlled study", "X definitely causes Y directly", "Y must be twice X on every row", "Zero outliers exist anywhere"}, 0, "Correlation vs Causation", "Strong Pearson correlation shows linear association, not causal proof."));
            }
        }
        return out;
    }

    private List<QuestionTemplate> getGeneralDifficultyTemplates(String topic, String difficulty) {
        List<QuestionTemplate> list = new ArrayList<>();
        if ("Easy".equalsIgnoreCase(difficulty)) {
            list.add(new QuestionTemplate("Which statement BEST defines the core objective of " + topic + "?", new String[]{
                    topic + " provides structured principles and models to solve domain problems accurately",
                    topic + " exists solely for decorative color styling",
                    topic + " eliminates the need for validating problem inputs",
                    topic + " runs exclusively inside printer boot firmware"
            }, 0, "Core Definition", "Foundational mastery starts with knowing the purpose and boundaries of " + topic + "."));
            list.add(new QuestionTemplate("What primary engineering advantage comes from applying " + topic + " systematically?", new String[]{
                    "Predictable; verifiable; and maintainable behavior across valid inputs",
                    "Random unrepeatable outcomes on every execution",
                    "Elimination of all system memory usage",
                    "Silent suppression of runtime errors"
            }, 0, "Core Benefits", topic + " prioritizes correctness and maintainability."));
            list.add(new QuestionTemplate("Before implementing a solution in " + topic + ", which foundational element must be clarified first?", new String[]{
                    "Exact input formats; key terminology; and expected outputs",
                    "Hardcoding arbitrary constants without specifications",
                    "Disabling all debugging visibility",
                    "Copying unreviewed code across unrelated modules"
            }, 0, "Foundational Clarity", "Clear inputs, terminology, and outputs anchor introductory problem solving."));
            list.add(new QuestionTemplate("Why is modular decomposition encouraged when structuring workflows in " + topic + "?", new String[]{
                    "Splits complex tasks into smaller; independently testable responsibilities",
                    "Increases hidden coupling between unrelated components",
                    "Prevents reusing proven helpers",
                    "Forces all behavior into one monolithic routine"
            }, 0, "Modularity", "Decomposition reduces complexity and eases verification."));
            list.add(new QuestionTemplate("Which habit helps learners avoid common beginner mistakes in " + topic + "?", new String[]{
                    "Checking edge inputs (empty; null; min/max) against the specification",
                    "Ignoring compiler or runtime diagnostic messages",
                    "Testing strictly with empty inputs only",
                    "Storing every temporary variable in global mutable state"
            }, 0, "Verification Basics", "Validating boundary inputs catches early defects."));
            list.add(new QuestionTemplate("How is introductory mastery of " + topic + " typically confirmed?", new String[]{
                    "Tracing step-by-step worked examples and small unit checks",
                    "Deploying blindly without verification",
                    "Removing assertion checks from test suites",
                    "Guessing average runtime empirically"
            }, 0, "Worked Verification", "Step-by-step traces verify conceptual understanding."));
        } else if ("Hard".equalsIgnoreCase(difficulty)) {
            list.add(new QuestionTemplate("Under extreme scale or skewed inputs in " + topic + ", which failure pattern is MOST critical to prevent?", new String[]{
                    "Bottleneck amplification; unhandled boundary states; and cascading retry storms",
                    "Descriptive naming conventions in public APIs",
                    "Keeping interface contracts alongside modules",
                    "Separating configuration values from logic"
            }, 0, "Edge-Case Resilience", "Senior design anticipates systemic failure amplification under load."));
            list.add(new QuestionTemplate("When selecting between competing architectures in " + topic + ", what governs optimal decision-making?", new String[]{
                    "Balancing throughput/latency against memory footprint; consistency; and failure recovery",
                    "Maximizing boilerplate line count",
                    "Disabling telemetry and logging",
                    "Assuming infinite CPU and zero latency"
            }, 0, "Architectural Trade-offs", "Optimal architectures weigh latency, footprint, consistency, and fault semantics together."));
            list.add(new QuestionTemplate("If a system built with " + topic + " passes basic checks yet fails intermittently in production, what cause is MOST likely?", new String[]{
                    "Concurrency races; timing skew; partial timeouts; or skewed real-world data distributions",
                    "Excessive inline documentation comments",
                    "Standard UTF-8 text encoding",
                    "Pinning deterministic dependency versions"
            }, 0, "Production Diagnosis", "Intermittent defects typically trace to concurrency, skew, or partial failures."));
            list.add(new QuestionTemplate("Why must performance optimizations in " + topic + " never violate core system invariants?", new String[]{
                    "Fast execution becomes harmful when subtle state corruption compromises correctness guarantees",
                    "Invariants forbid all caching structures",
                    "Invariants automatically double Big-O complexity",
                    "Invariants prohibit clean module boundaries"
            }, 0, "Safety Invariants", "Correctness invariants remain non-negotiable during optimization."));
            list.add(new QuestionTemplate("Which verification approach uncovers rare multi-step state bugs in complex " + topic + " modules?", new String[]{
                    "Property-based fuzzing; fault injection; and adversarial boundary tests",
                    "Manually inspecting one happy-path example",
                    "Testing strictly with empty sets",
                    "Skipping error-path assertions"
            }, 0, "Adversarial Testing", "Property tests and fault injection surface non-obvious state transitions."));
            list.add(new QuestionTemplate("When migrating a tightly coupled legacy component in " + topic + " safely, which strategy minimizes outage risk?", new String[]{
                    "Define strict interface contracts; run shadow verification; and cut over incrementally",
                    "Rewrite all subsystems simultaneously without version control",
                    "Delete existing exception handlers before testing",
                    "Bypass integration suites under tight deadlines"
            }, 0, "Safe Migration", "Contract checks and incremental cutover prevent live regressions."));
        } else {
            list.add(new QuestionTemplate("When applying " + topic + " to a realistic multi-step task, how do practitioners choose the right technique?", new String[]{
                    "Match constraints against trade-offs and trace a medium-scale example before coding",
                    "Copy arbitrary snippets blindly without examining complexity",
                    "Hardcode outputs for a single fixed dataset size",
                    "Remove exception handling around I/O paths"
            }, 0, "Applied Selection", "Evaluating constraints against concrete traces guides reliable design."));
            list.add(new QuestionTemplate("How do you decide whether a specialized optimization in " + topic + " is warranted over a clean baseline?", new String[]{
                    "Profile real workload bottlenecks against data scale before introducing added complexity",
                    "Always pick the most intricate structure regardless of size",
                    "Never measure latency or heap allocations",
                    "Run both approaches randomly on every call"
            }, 0, "Empirical Profiling", "Measurement prevents premature complexity."));
            list.add(new QuestionTemplate("When a " + topic + " implementation returns correct outputs on random inputs yet fails on sorted or reversed sets, what should you inspect?", new String[]{
                    "Branching predicates; initialization; and loop termination boundary conditions",
                    "Screen brightness calibration",
                    "README markdown spacing",
                    "Desktop icon order"
            }, 0, "Boundary Debugging", "Order-dependent failures point directly to loop bounds and pivot/branch logic."));
            list.add(new QuestionTemplate("Why do cohesive interface boundaries accelerate team collaboration on " + topic + " modules?", new String[]{
                    "Callers rely on stable contracts while internals evolve safely behind encapsulation",
                    "Callers mutate private internal fields directly",
                    "Compile-time checks are disabled globally",
                    "Database DDL mixes inside UI event handlers"
            }, 0, "Interface Contracts", "Stable abstractions decouple independent parallel changes."));
            list.add(new QuestionTemplate("Why does tracing failed counterexamples strengthen practical competence in " + topic + "?", new String[]{
                    "Pinpoints the exact precondition violated and deepens mechanical understanding",
                    "Encourages blind memorization of answers",
                    "Hides edge assumptions behind generic messages",
                    "Avoids comparing alternative solutions"
            }, 0, "Diagnostic Reasoning", "Analyzing counterexamples clarifies exact validity conditions."));
            list.add(new QuestionTemplate("Which signal during peer review marks high-quality applied engineering in " + topic + "?", new String[]{
                    "Explicit empty/null guards; clear single-purpose helpers; and shallow control flow",
                    "Deeply nested conditionals duplicated across handlers",
                    "Swallowing exceptions in empty catch blocks",
                    "Unexplained magic numbers scattered throughout"
            }, 0, "Code Craftsmanship", "Clean edge handling and shallow modularity reflect applied skill."));
        }
        return list;
    }

    private List<QuestionTemplate> buildDiverseAnalyticalTemplates(String topic, String difficulty) {
        List<QuestionTemplate> list = new ArrayList<>();
        String[][] specs = {
                {"Boundary Conditions", "What occurs if an implementation in " + topic + " ignores minimum/maximum input limits?", "Silent truncation, overflow, or invalid state leaks propagate downstream", "Boundary validation automatically triples hardware speed", "Empty inputs produce compile-time formatting errors only", "Minimum bounds apply only during UI animation"},
                {"Memory Footprint", "Why is tracking peak memory allocation important when scaling " + topic + " modules?", "Unbounded intermediate allocations trigger GC pauses or OutOfMemory crashes under load", "Higher memory allocation speeds up L1 CPU caches automatically", "Disk fragmentation vanishes when RAM fills completely", "Garbage collectors ignore heap objects"},
                {"Execution Latency", "In latency-sensitive workflows for " + topic + ", what reduces tail (p99) response spikes effectively?", "Eliminating blocking synchronous stalls and optimizing worst-case hot paths", "Adding arbitrary sleep delays between iterations", "Evaluating every configuration file on each call", "Replacing indexed lookups with full linear scans"},
                {"Fault Isolation", "How does strict fault isolation protect reliability in multi-component " + topic + " systems?", "Contains failures inside bounded modules so one failing dependency cannot topple healthy paths", "Shares one mutable global error flag across all threads", "Forces complete server restarts on minor validation warnings", "Silently drops audit logs whenever timeouts occur"},
                {"Scalability Limits", "Which architectural bottleneck typically halts vertical scaling first in " + topic + " workloads?", "Shared lock contention, single-node I/O saturation, and hardware limits", "Too many descriptive helper names", "Keeping documentation updated in version control", "Using parameterized helper functions"},
                {"Interface Contracts", "What benefit do explicit pre/post-conditions provide at API boundaries in " + topic + "?", "Invalid arguments fail fast with actionable diagnostics instead of corrupting downstream state", "Interfaces remove all runtime type checks automatically", "Contracts force synchronous polling over UDP", "Callers bypass authentication headers safely"},
                {"Concurrency Safety", "When multiple workers mutate shared state in " + topic + ", what prevents lost updates cleanly?", "Atomic updates, explicit synchronization, or lock-free compare-and-swap primitives", "Storing mutable counters in unguarded global variables", "Disabling exception handling around shared buffers", "Printing debug timestamps before reading state"},
                {"Invariant Preservation", "Why should structural invariants be asserted after complex mutations in " + topic + "?", "Ensures every state transition leaves the structure internally consistent and valid", "Asserting invariants eliminates unit tests permanently", "Mutations execute faster when invariants break silently", "Invariants apply strictly to static HTML files"},
                {"Cache Locality", "Why can contiguous memory access outperform pointer-chasing structures in " + topic + "?", "Spatial locality exploits CPU cache lines and hardware prefetching cleanly", "Pointer chasing bypasses RAM latency altogether", "Contiguous structures prevent binary search completely", "CPU caches reject sequentially ordered blocks"},
                {"Error Recovery", "What distinguishes graceful degradation from silent failure during external dependencies failing in " + topic + "?", "Returns safe fallback states or clear retries with alerts rather than corrupting state silently", "Swallows exceptions and returns fake success statuses", "Infinite tight retry loops without backoff", "Deletes persisted records automatically"},
                {"Modular Coupling", "How does reducing tight coupling improve testability in " + topic + "?", "Components can be verified cleanly with lightweight test doubles against narrow interfaces", "Tightly coupled monoliths require zero integration checks", "Mocks work only when everything lives in one class", "High coupling deletes cyclic dependency warnings"},
                {"Verification Strategy", "Why combine fast deterministic unit checks with realistic integration verification for " + topic + "?", "Unit checks isolate logic swiftly while integration verifies real wiring and boundary contracts", "Integration suites replace syntax compilation", "Unit checks prove network routing latency empirically", "Manual clicking alone catches race conditions reliably"}
        };
        for (String[] sp : specs) {
            list.add(new QuestionTemplate(
                    sp[1],
                    new String[]{sp[2], sp[3], sp[4], sp[5]},
                    0,
                    sp[0],
                    "Evaluates " + sp[0].toLowerCase(Locale.ROOT) + " in " + topic + ".",
                    difficulty
            ));
        }
        return list;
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
        // Exclude recent persisted quiz questions on matching topic/section so saved quizzes don't repeat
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
                    boolean sameTopic = !topicLow.isEmpty() && (qTopic.contains(topicLow) || topicLow.contains(qTopic)
                            || qConcept.contains(topicLow));
                    if (sameSec || sameTopic) {
                        index.seedExisting(pq.getQuestionText(), pq.getTopicConcept(), pq.getCorrectAnswer());
                    }
                }
            } catch (Exception ignored) {
                // Unit test mocks without full JPA graph can safely skip DB lookback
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
                    while (queue.size() > 120) {
                        queue.removeFirst();
                    }
                }
            }
        }
    }

    private String bucketKey(String topic, String difficulty) {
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
        if (c.isEmpty() || a.length() < 4) return "";
        return c + "|" + a;
    }

    private String normalizeDifficulty(String raw) {
        if (raw == null) return "Medium";
        String d = raw.trim().toLowerCase(Locale.ROOT);
        if (d.startsWith("mix") || d.startsWith("bal") || d.equals("all")) return "Mixed";
        if (d.startsWith("easy") || d.startsWith("beg")) return "Easy";
        if (d.startsWith("hard") || d.startsWith("adv") || d.startsWith("exp")) return "Hard";
        return "Medium";
    }

    private String normalizeConcreteDifficulty(String raw) {
        String n = normalizeDifficulty(raw);
        return "Mixed".equals(n) ? "Medium" : n;
    }

    private String mixedDifficultyForIndex(int idx) {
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
        if (p.contains("BUILT") || p.contains("LOCAL") || p.contains("SMART")) return "BUILT_IN";
        return "AUTO";
    }

    private List<String> resolveProviderChain(String provider) {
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

    private List<String> buildModelList(String customModel, String... defaults) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (customModel != null && !customModel.trim().isEmpty()) set.add(customModel.trim());
        for (String d : defaults) set.add(d);
        return new ArrayList<>(set);
    }

    private String stripCodeFences(String rawText) {
        String s = rawText == null ? "" : rawText.trim();
        if (s.startsWith("```json")) s = s.substring(7);
        else if (s.startsWith("```")) s = s.substring(3);
        if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        return s.trim();
    }

    private int difficultyMarks(String difficulty) {
        if ("Hard".equalsIgnoreCase(difficulty)) return 15;
        if ("Easy".equalsIgnoreCase(difficulty)) return 5;
        return 10;
    }
}
