package com.smarttimetable.admin.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches official Indian Public Holidays from Google's public iCalendar API
 * (and curated Tamil Nadu / national fallbacks) to validate and repair noisy OCR
 * academic calendar holiday labels by date and phonetic/token similarity.
 */
@Service
public class HolidayReferenceApiClient {

    private static final Logger log = LoggerFactory.getLogger(HolidayReferenceApiClient.class);

    static final String GOOGLE_INDIA_HOLIDAYS_ICS_URL =
            "https://calendar.google.com/calendar/ical/en.indian%23holiday%40group.v.calendar.google.com/public/basic.ics";

    private static final long CACHE_TTL_MILLIS = 6L * 3600_000L;
    private static final DateTimeFormatter ICS_DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Pattern VEVENT_PATTERN = Pattern.compile("BEGIN:VEVENT(.*?)END:VEVENT", Pattern.DOTALL);
    private static final Pattern DTSTART_PATTERN = Pattern.compile("DTSTART(?:;[^:]+)?:([0-9]{8})");
    private static final Pattern SUMMARY_PATTERN = Pattern.compile("SUMMARY(?:;[^:]+)?:([^\r\n]+)");

    private static final Set<String> KNOWN_CLEAN_TOKENS = Set.of(
            "academic", "activity", "all", "ambedkar", "and", "annual", "ayudha",
            "bakrid", "bhogi", "birthday", "bogi",
            "calendar", "celebration", "chaturthi", "christmas", "college", "commencement", "compensated",
            "day", "declared", "deepavali", "diwali", "dussehra",
            "easter", "eid", "eve", "event", "extended",
            "festival", "for", "founders", "friday", "from",
            "gandhi", "ganesh", "good", "govt", "government", "guru",
            "holi", "holiday", "holidays",
            "independence", "institution", "institutional", "islamic",
            "janmashtami", "jayanti", "jayanthi",
            "karthigai", "krishna",
            "labour", "leave", "local",
            "maha", "mahaveer", "mahavir", "makar", "may", "meeting", "milad", "muharram",
            "nanak", "national", "navami", "new",
            "onam", "opening",
            "parents", "pongal", "pooja", "poosam", "pradesh", "public",
            "ramzan", "republic", "restricted", "reopening",
            "sankranti", "saraswathi", "sat", "saturday", "semester", "shivaratri", "sri",
            "staff", "staffs", "student", "students", "study", "summer", "sunday",
            "tamil", "telugu", "thai", "thirunal", "thiruvalluvar", "tiruvalluvar",
            "ugadi", "ugathi", "uzhavar",
            "vacation", "vijayadashami", "vinayagar",
            "winter", "working", "year", "years", "yr", "yrs"
    );

    private static final Set<String> MAJOR_HOLIDAY_STUBS = Set.of(
            "new year", "pongal", "bogi", "bhogi", "makar sankranti",
            "republic day", "ramzan", "good friday", "ugadi", "telugu new year",
            "tamil new year", "ambedkar jayanti", "mahavir jayanti", "mahaveer jayanthi",
            "may day", "bakrid", "muharram", "milad", "independence day", "gandhi jayanti",
            "janmashtami", "krishna jayanthi", "ganesh chaturthi", "vinayagar chaturthi",
            "maha navami", "ayudha pooja", "dussehra", "vijayadashami",
            "diwali", "deepavali", "christmas", "onam",
            "maha shivaratri", "holi", "thai poosam", "guru nanak"
    );

    private static final Set<String> LUNAR_SHIFT_STUBS = Set.of(
            "muharram", "ramzan", "bakrid", "milad", "eid",
            "thai poosam", "ugadi", "deepavali", "diwali",
            "janmashtami", "krishna", "ganesh chaturthi", "vinayagar",
            "maha navami", "ayudha pooja", "dussehra", "vijayadashami",
            "onam", "holi", "maha shivaratri", "mahavir jayanti", "mahaveer jayanthi"
    );

    private static final Map<MonthDay, String> FIXED_INDIAN_TN_HOLIDAYS = Map.ofEntries(
            Map.entry(MonthDay.of(1, 1), "New Year Holiday"),
            Map.entry(MonthDay.of(1, 14), "Bogi Holiday"),
            Map.entry(MonthDay.of(1, 15), "Pongal Holiday"),
            Map.entry(MonthDay.of(1, 16), "Thiruvalluvar Day Holiday"),
            Map.entry(MonthDay.of(1, 17), "Uzhavar Thirunal Holiday"),
            Map.entry(MonthDay.of(1, 26), "Republic Day Holiday"),
            Map.entry(MonthDay.of(4, 14), "Tamil New Year Holiday"),
            Map.entry(MonthDay.of(5, 1), "May Day Holiday"),
            Map.entry(MonthDay.of(8, 15), "Independence Day Holiday"),
            Map.entry(MonthDay.of(10, 2), "Gandhi Jayanti Holiday"),
            Map.entry(MonthDay.of(12, 25), "Christmas Holiday")
    );

    private static final HolidayReferenceApiClient DEFAULT_INSTANCE = new HolidayReferenceApiClient();

    @Value("${academic.calendar.reference-api.enabled:true}")
    private boolean referenceApiEnabled = true;

    private volatile Map<LocalDate, List<String>> cachedCalendar = Collections.emptyMap();
    private volatile long cacheExpiresAtMillis = 0L;

    public static HolidayReferenceApiClient getDefault() {
        return DEFAULT_INSTANCE;
    }

    public Map<LocalDate, List<String>> getReferenceCalendar() {
        long now = System.currentTimeMillis();
        Map<LocalDate, List<String>> snapshot = cachedCalendar;
        if (!snapshot.isEmpty() && now < cacheExpiresAtMillis) {
            return snapshot;
        }
        synchronized (this) {
            now = System.currentTimeMillis();
            if (!cachedCalendar.isEmpty() && now < cacheExpiresAtMillis) {
                return cachedCalendar;
            }
            Map<LocalDate, List<String>> fetched = referenceApiEnabled ? fetchGoogleIndianHolidaysIcs() : Collections.emptyMap();
            if (!fetched.isEmpty()) {
                cachedCalendar = fetched;
                cacheExpiresAtMillis = now + CACHE_TTL_MILLIS;
                return cachedCalendar;
            }
            // Retry sooner if offline/failed, keeping any previous snapshot if present
            cacheExpiresAtMillis = now + 120_000L;
            return cachedCalendar;
        }
    }

    public String resolveVerifiedHolidayLabel(String ocrLabel, LocalDate date) {
        return reconcileWithReferenceMap(ocrLabel, date, getReferenceCalendar());
    }

    public static String reconcileWithReferenceMap(String ocrLabel, LocalDate date, Map<LocalDate, List<String>> apiCalendar) {
        String s = ocrLabel == null ? "" : ocrLabel.trim().replaceAll("\\.$", "").trim();
        if (date == null) {
            return s.isEmpty() ? "Declared Holiday" : s;
        }

        String low = s.toLowerCase(Locale.ROOT);
        boolean isSat = date.getDayOfWeek() == DayOfWeek.SATURDAY;
        int weekOfMonth = ((date.getDayOfMonth() - 1) / 7) + 1;

        boolean mentionsFestival = containsWordStub(low, MAJOR_HOLIDAY_STUBS);
        if (isSat && !mentionsFestival && ("saturday".equals(low) || "sat".equals(low)
                || low.matches("^(?:saturday|sat),?\\s+holiday(?:\\s*\\([^)]*\\))?$")
                || low.matches("^[a-z]{5,10}y,?\\s+(?:holiday|holly|lolidiy|flotitay|hatiuiy)(?:\\s*\\([^)]*\\))?$"))) {
            return low.contains("student") ? "Saturday Holiday (for students)" : "Saturday Holiday";
        }
        if (low.matches(".*\\bmay\\s+day+\\b.*\\bsat\\b.*") || low.matches(".*\\bsat\\b.*\\bmay\\s+day+\\b.*")) {
            return "May Day / Sat Holiday";
        }
        if (s.matches("(?i)^new\\s+y(?:[aeu]{1,2}r|er)\\s+flotitay$")) return "New Year Holiday";
        if (s.matches("(?i)^(?:[1il]\\s+)?halt\\s*l?$")) return "Holiday";
        if (low.contains("vacation") && (low.contains("winter") || low.contains("summer") || low.contains("students"))) {
            return s;
        }

        boolean garbledOrUnknown = s.isEmpty() || hasUnrecognizedWord(s);
        if (!garbledOrUnknown) {
            return s;
        }

        List<ApiCandidate> candidates = collectCandidates(date, apiCalendar);
        if (!candidates.isEmpty()) {
            ApiCandidate best = null;
            double bestScore = -1.0;
            for (ApiCandidate cand : candidates) {
                double score = scoreCandidateMatch(s, cand, isSat, weekOfMonth);
                if (score > bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }
            if (best != null && bestScore >= 0.35) {
                String canonical = canonicalizeHolidaySummary(best.rawSummary, s);
                if (isSat && canonical.equalsIgnoreCase("May Day Holiday") && low.contains("sat")) {
                    return "May Day / Sat Holiday";
                }
                return canonical;
            }
        }

        if (isSat && (weekOfMonth == 1 || weekOfMonth == 3)) {
            return low.contains("student") ? "Saturday Holiday (for students)" : "Saturday Holiday";
        }

        if (hasZeroRecognizedTokens(s) || (low.contains("holiday") && hasOnlyNoisePrefixBeforeHoliday(s))) {
            return "Holiday";
        }
        return s.isEmpty() ? "Declared Holiday" : s;
    }

    private static boolean hasZeroRecognizedTokens(String s) {
        if (s == null || s.isBlank()) return true;
        for (String tok : s.trim().split("\\s+")) {
            String clean = tok.replaceAll("[^A-Za-z]", "").toLowerCase(Locale.ROOT);
            if (clean.length() >= 3 && KNOWN_CLEAN_TOKENS.contains(clean)) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasOnlyNoisePrefixBeforeHoliday(String s) {
        String[] parts = s.trim().split("\\s+");
        return parts.length <= 3 && parts[parts.length - 1].equalsIgnoreCase("holiday");
    }

    static boolean hasUnrecognizedWord(String text) {
        if (text == null || text.isBlank()) return true;
        String[] tokens = text.trim().split("\\s+");
        boolean sawAlpha = false;
        for (String tok : tokens) {
            String clean = tok.replaceAll("[^A-Za-z]", "").toLowerCase(Locale.ROOT);
            if (clean.isEmpty()) continue;
            sawAlpha = true;
            if (clean.length() == 1) {
                // Single-letter artifacts like 'F', 'n', 'u', 'i', 'l' inside OCR holiday text
                if (!clean.equals("i")) return true;
                continue;
            }
            if (clean.equals("i") || clean.equals("ii") || clean.equals("iii") || clean.equals("iv")) {
                continue;
            }
            if (!KNOWN_CLEAN_TOKENS.contains(clean)) {
                return true;
            }
        }
        return !sawAlpha;
    }

    private static final class ApiCandidate {
        final String rawSummary;
        final int dayOffset;
        final boolean major;
        final boolean lunar;

        ApiCandidate(String rawSummary, int dayOffset) {
            this.rawSummary = rawSummary;
            this.dayOffset = dayOffset;
            String low = rawSummary.toLowerCase(Locale.ROOT);
            this.major = containsWordStub(low, MAJOR_HOLIDAY_STUBS);
            this.lunar = containsWordStub(low, LUNAR_SHIFT_STUBS);
        }
    }

    private static boolean containsWordStub(String lowerText, Set<String> stubs) {
        if (lowerText == null || lowerText.isEmpty()) return false;
        for (String stub : stubs) {
            if (Pattern.compile("\\b" + Pattern.quote(stub) + "\\b").matcher(lowerText).find()) {
                return true;
            }
        }
        return false;
    }

    private static List<ApiCandidate> collectCandidates(LocalDate date, Map<LocalDate, List<String>> apiCalendar) {
        List<ApiCandidate> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String fixedExact = FIXED_INDIAN_TN_HOLIDAYS.get(MonthDay.from(date));
        if (fixedExact != null && seen.add("0:" + fixedExact)) {
            out.add(new ApiCandidate(fixedExact, 0));
        }

        if (apiCalendar != null) {
            for (int offset : new int[]{0, -1, 1}) {
                LocalDate target = date.plusDays(offset);
                List<String> list = apiCalendar.get(target);
                if (list == null) continue;
                for (String sum : list) {
                    if (sum == null || sum.isBlank()) continue;
                    ApiCandidate c = new ApiCandidate(sum, offset);
                    if (offset != 0 && !c.lunar) continue;
                    if (seen.add(offset + ":" + sum)) {
                        out.add(c);
                    }
                }
            }
        }
        return out;
    }

    private static double scoreCandidateMatch(String ocrText, ApiCandidate cand, boolean isSat, int weekOfMonth) {
        String ocrClean = stripHolidayWord(ocrText).toLowerCase(Locale.ROOT);
        String candClean = stripHolidayWord(canonicalizeHolidaySummary(cand.rawSummary, ocrText)).toLowerCase(Locale.ROOT);

        // If 1st or 3rd Saturday has non-festival short text (like "Bh NHtu Rny" for "Saturday"), do not steal another festival
        if (isSat && (weekOfMonth == 1 || weekOfMonth == 3) && cand.dayOffset != 0) {
            return 0.0;
        }

        double sim = tokenOrCharSimilarity(ocrClean, candClean);
        if (sim < 0.25 && !cand.rawSummary.equalsIgnoreCase(candClean)) {
            sim = Math.max(sim, tokenOrCharSimilarity(ocrClean, stripHolidayWord(cand.rawSummary).toLowerCase(Locale.ROOT)));
        }

        if (cand.dayOffset == 0) {
            if (cand.major) {
                return Math.max(sim + 0.35, 0.55);
            }
            return sim >= 0.45 ? (sim + 0.2) : 0.0;
        }

        // ±1 day lunar/regional shift (e.g. Muharram 2027-06-15 vs Google 2027-06-16)
        if (cand.lunar && cand.major) {
            if (!ocrClean.isEmpty() && !"holiday".equals(ocrClean) && !ocrClean.startsWith("trafl")) {
                return Math.max(sim + 0.25, 0.45);
            }
        }
        return 0.0;
    }

    private static String stripHolidayWord(String s) {
        if (s == null) return "";
        return s.replaceAll("(?i)\\b(holidays?|day|tentative)\\b", " ")
                .replaceAll("[^A-Za-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static double tokenOrCharSimilarity(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) return 0.0;
        String ca = a.replaceAll("[^a-z]", "");
        String cb = b.replaceAll("[^a-z]", "");
        if (ca.isEmpty() || cb.isEmpty()) return 0.0;
        if (ca.contains(cb) || cb.contains(ca)) return 0.9;
        int maxLen = Math.max(ca.length(), cb.length());
        int dist = editDistance(ca, cb);
        double levSim = Math.max(0.0, 1.0 - ((double) dist / maxLen));

        Set<Character> setA = new HashSet<>();
        for (char c : ca.toCharArray()) setA.add(c);
        int common = 0;
        for (char c : cb.toCharArray()) {
            if (setA.contains(c)) common++;
        }
        double charOverlap = (double) common / cb.length();
        return Math.max(levSim, charOverlap * 0.6);
    }

    private static int editDistance(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= b.length(); j++) dp[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
            }
        }
        return dp[a.length()][b.length()];
    }

    static String canonicalizeHolidaySummary(String summary, String ocrContext) {
        if (summary == null || summary.isBlank()) return "Declared Holiday";
        String ctxLow = ocrContext != null ? ocrContext.toLowerCase(Locale.ROOT) : "";
        String clean = summary.replace("\\,", ",").replaceAll("\\s*\\(tentative\\)\\s*", " ").replaceAll("\\s+", " ").trim();
        String low = clean.toLowerCase(Locale.ROOT);

        if (low.contains("new year's day") || low.equals("new year")) return "New Year Holiday";
        if (low.contains("makar sankranti") || low.contains("bhogi") || low.contains("bogi")) return "Bogi Holiday";
        if (low.contains("pongal")) return "Pongal Holiday";
        if (low.contains("thiruvalluvar") || low.contains("tiruvalluvar")) return "Thiruvalluvar Day Holiday";
        if (low.contains("uzhavar")) return "Uzhavar Thirunal Holiday";
        if (low.contains("thai poosam")) return "Thai Poosam Holiday";
        if (low.contains("republic day")) return "Republic Day Holiday";
        if (low.contains("ramzan") || low.contains("eid-ul-fitr") || low.contains("id-ul-fitr")) return "Ramzan Holiday";
        if (low.contains("good friday")) return "Good Friday Holiday";
        if (low.contains("ugadi") || low.contains("gudi padwa") || low.contains("chaitra sukhladi")) return "Telugu New Year Holiday";
        if (low.contains("ambedkar") || low.contains("vishu") || low.contains("vaisakhi") || low.contains("tamil new year")) {
            return ctxLow.contains("ambedkar") ? "Ambedkar Jayanti Holiday" : "Tamil New Year Holiday";
        }
        if (low.contains("mahavir") || low.contains("mahaveer")) return "Mahaveer Jayanthi Holiday";
        if (low.contains("may day") || low.contains("labour day")) {
            return ctxLow.contains("sat") ? "May Day / Sat Holiday" : "May Day Holiday";
        }
        if (low.contains("bakrid") || low.contains("id-ul-adha") || low.contains("eid-ul-adha")) return "Bakrid Holiday";
        if (low.contains("muharram") || low.contains("ashura")) return "Muharram Holiday";
        if (low.contains("milad")) return "Milad-un-Nabi Holiday";
        if (low.contains("janmashtami") || low.contains("krishna")) {
            return ctxLow.contains("janm") ? "Janmashtami Holiday" : "Krishna Jayanthi Holiday";
        }
        if (low.contains("ganesh chaturthi") || low.contains("vinayagar")) {
            return ctxLow.contains("ganesh") ? "Ganesh Chaturthi Holiday" : "Vinayagar Chaturthi Holiday";
        }
        if (low.contains("maha navami") || low.contains("ayudha")) return "Ayudha Pooja Holiday";
        if (low.contains("saraswathi")) return "Saraswathi Pooja Holiday";
        if (low.contains("dussehra") || low.contains("vijayadashami")) {
            return ctxLow.contains("dus") ? "Dussehra Holiday" : "Vijayadashami Holiday";
        }
        if (low.contains("onam")) return "Onam Holiday";
        if (low.contains("independence day")) return "Independence Day Holiday";
        if (low.contains("gandhi jayanti")) return "Gandhi Jayanti Holiday";
        if (low.contains("diwali") || low.contains("deepavali")) {
            return ctxLow.contains("diw") ? "Diwali Holiday" : "Deepavali Holiday";
        }
        if (low.contains("maha shivaratri")) return "Maha Shivaratri Holiday";
        if (low.equals("holi")) return "Holi Holiday";
        if (low.equals("christmas")) return "Christmas Holiday";

        return low.endsWith("holiday") || low.endsWith("holidays") ? clean : (clean + " Holiday");
    }

    private static Map<LocalDate, List<String>> fetchGoogleIndianHolidaysIcs() {
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(4000))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(GOOGLE_INDIA_HOLIDAYS_ICS_URL))
                    .timeout(Duration.ofMillis(5000))
                    .header("User-Agent", "SmartTimetableScheduler/1.0")
                    .GET()
                    .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
                return parseIcsEvents(resp.body());
            }
        } catch (Exception ex) {
            log.debug("Google Indian Holidays ICS lookup skipped/fallback: {}", ex.getMessage());
        }
        return Collections.emptyMap();
    }

    public static Map<LocalDate, List<String>> parseIcsEvents(String rawIcs) {
        Map<LocalDate, List<String>> map = new LinkedHashMap<>();
        if (rawIcs == null || rawIcs.isBlank()) return map;
        String unfolded = rawIcs.replaceAll("\r?\n[ \t]", "");
        Matcher evm = VEVENT_PATTERN.matcher(unfolded);
        while (evm.find()) {
            String block = evm.group(1);
            Matcher dm = DTSTART_PATTERN.matcher(block);
            Matcher sm = SUMMARY_PATTERN.matcher(block);
            if (dm.find() && sm.find()) {
                try {
                    LocalDate date = LocalDate.parse(dm.group(1), ICS_DATE_FMT);
                    String summary = sm.group(1).trim();
                    if (!summary.isEmpty()) {
                        List<String> items = map.computeIfAbsent(date, k -> new ArrayList<>());
                        if (!items.contains(summary)) {
                            items.add(summary);
                        }
                    }
                } catch (Exception ignored) {
                    // Skip malformed VEVENT date
                }
            }
        }
        return map;
    }
}
