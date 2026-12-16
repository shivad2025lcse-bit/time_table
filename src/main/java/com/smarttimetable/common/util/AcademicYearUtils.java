package com.smarttimetable.common.util;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.entity.SectionSemesterTimetable;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Canonical helper for normalizing and resolving academic years, semester numbers,
 * and per-semester section layouts across student, faculty, and admin flows.
 */
public final class AcademicYearUtils {

    public static final String DEFAULT_ACADEMIC_YEAR = "2026-2027";

    private AcademicYearUtils() {}

    public static String normalizeAcademicYear(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim()
                .replaceAll("[\\u2013\\u2014]", "-")
                .replaceAll("\\s*-\\s*", "-")
                .replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) return "";
        java.util.regex.Matcher range = java.util.regex.Pattern
                .compile("^(\\d{4})[-/](\\d{2,4})$")
                .matcher(cleaned);
        if (range.matches()) {
            String y1 = range.group(1);
            String y2 = range.group(2);
            if (y2.length() == 2) y2 = y1.substring(0, 2) + y2;
            return y1 + "-" + y2;
        }
        return cleaned;
    }

    public static boolean academicYearMatches(String a, String b) {
        String na = normalizeAcademicYear(a);
        String nb = normalizeAcademicYear(b);
        if (na.isEmpty() || nb.isEmpty()) return true;
        if (na.equalsIgnoreCase(nb)) return true;
        if (na.matches("^\\d{4}$") && nb.startsWith(na + "-")) return true;
        return nb.matches("^\\d{4}$") && na.startsWith(nb + "-");
    }

    public static Integer parseYearToInt(String y) {
        if (y == null || y.isBlank()) return null;
        String u = y.trim().toUpperCase(Locale.ROOT);
        if (u.matches("^\\d{4}.*")) return null;
        if (u.matches("^(?:IV|4)(?:\\b|\\s|$).*")) return 4;
        if (u.matches("^(?:III|3)(?:\\b|\\s|$).*")) return 3;
        if (u.matches("^(?:II|2)(?:\\b|\\s|$).*")) return 2;
        if (u.matches("^(?:I|1)(?:\\b|\\s|$).*")) return 1;
        return null;
    }

    public static int yearOfStudyForSemester(Integer semester, Section section) {
        if (semester != null && semester >= 1 && semester <= 8) {
            return (semester + 1) / 2;
        }
        if (section != null) {
            if (section.getYear() != null && section.getYear() >= 1 && section.getYear() <= 4) {
                return section.getYear();
            }
            Integer parsed = parseYearToInt(section.getSectionName());
            if (parsed != null) return parsed;
            if (section.getSemester() != null && section.getSemester() >= 1 && section.getSemester() <= 8) {
                return (section.getSemester() + 1) / 2;
            }
        }
        return 1;
    }

    /**
     * Computes the academic year for a cohort batchStartYear and semester.
     * Example: batchStartYear=2026 -> Sem 1/2: 2026-2027, Sem 3/4: 2027-2028, Sem 5/6: 2028-2029, Sem 7/8: 2029-2030.
     */
    public static String academicYearForBatchAndSemester(Integer batchStartYear, Integer semester) {
        if (batchStartYear == null || batchStartYear < 2000) return "";
        int yearOfStudy = yearOfStudyForSemester(semester, null);
        int ayStart = batchStartYear + Math.max(0, yearOfStudy - 1);
        return ayStart + "-" + (ayStart + 1);
    }

    public static Integer batchStartYearFromAcademicYearAndSemester(String academicYear, Integer semester) {
        String norm = normalizeAcademicYear(academicYear);
        if (norm.length() < 4 || !norm.substring(0, 4).matches("\\d{4}")) return null;
        int ayStart = Integer.parseInt(norm.substring(0, 4));
        int yearOfStudy = yearOfStudyForSemester(semester, null);
        return ayStart - Math.max(0, yearOfStudy - 1);
    }

    public static int deriveBatchStartYear(java.time.LocalDate enrollmentDate, int joinedYearOfStudy) {
        java.time.LocalDate refDate = enrollmentDate != null
                ? enrollmentDate
                : java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        int clampedYr = Math.max(1, Math.min(4, joinedYearOfStudy));
        return refDate.getYear() - (clampedYr - 1);
    }

    public static boolean isLateralEntry(String rawEntryType) {
        if (rawEntryType == null) return false;
        String u = rawEntryType.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return u.contains("LATERAL") || u.equals("DIRECT_2ND_YEAR") || u.equals("DIRECT_SECOND_YEAR");
    }

    public record ResolvedSectionTarget(Integer semester, String academicYear, String layoutJson) {}

    /**
     * Resolves the effective (semester, academicYear, layoutJson) for a student's allocated semester
     * without letting another semester's upload overwrite this semester's schedule or layout.
     */
    public static ResolvedSectionTarget resolveForSectionAndSemester(
            Section section,
            Integer targetSemester,
            String preferredAcademicYear,
            SectionSemesterTimetableRepository semRepo) {
        if (section == null) {
            return new ResolvedSectionTarget(targetSemester, normalizeAcademicYear(preferredAcademicYear), null);
        }
        Integer sem = targetSemester != null ? targetSemester : section.getSemester();
        String prefAy = normalizeAcademicYear(preferredAcademicYear);

        if (semRepo != null && section.getId() != null) {
            List<SectionSemesterTimetable> candidates = (sem != null)
                    ? semRepo.findBySectionIdAndSemesterOrderByLastUploadedAtDesc(section.getId(), sem)
                    : semRepo.findBySectionIdOrderByLastUploadedAtDesc(section.getId());

            if (!candidates.isEmpty()) {
                SectionSemesterTimetable picked = null;
                if (!prefAy.isEmpty()) {
                    picked = candidates.stream()
                            .filter(c -> academicYearMatches(c.getAcademicYear(), prefAy))
                            .findFirst()
                            .orElse(null);
                }
                if (picked == null && prefAy.isEmpty()) {
                    picked = candidates.get(0);
                }
                if (picked != null) {
                    return new ResolvedSectionTarget(
                            picked.getSemester(),
                            normalizeAcademicYear(picked.getAcademicYear()),
                            picked.getTimetableLayoutJson()
                    );
                }
            }
        }

        String fallbackAy = !prefAy.isEmpty() ? prefAy : "";
        // Sem 1&2, 3&4, 5&6, 7&8 belong to the same study year and share the same Academic Year.
        if (fallbackAy.isEmpty() && sem != null && sem >= 1 && sem <= 8 && semRepo != null && section.getId() != null) {
            int partnerSem = (sem % 2 == 1) ? (sem + 1) : (sem - 1);
            List<SectionSemesterTimetable> partnerRows = semRepo
                    .findBySectionIdAndSemesterOrderByLastUploadedAtDesc(section.getId(), partnerSem);
            for (SectionSemesterTimetable pr : partnerRows) {
                String pAy = normalizeAcademicYear(pr.getAcademicYear());
                if (!pAy.isEmpty()) {
                    fallbackAy = pAy;
                    break;
                }
            }
        }
        if (fallbackAy.isEmpty()) {
            fallbackAy = normalizeAcademicYear(section.getActiveAcademicYear());
        }
        boolean sameAy = prefAy.isEmpty() || academicYearMatches(section.getActiveAcademicYear(), prefAy);
        String fallbackLayout = ((sem == null || Objects.equals(section.getSemester(), sem)) && sameAy)
                ? section.getTimetableLayoutJson()
                : null;
        return new ResolvedSectionTarget(sem, fallbackAy, fallbackLayout);
    }

    /**
     * Resolves the latest uploaded (semester, academicYear, layoutJson) for a section,
     * used for Faculty view so faculty always see the latest uploaded student timetable.
     */
    public static ResolvedSectionTarget resolveLatestForSection(
            Section section,
            SectionSemesterTimetableRepository semRepo) {
        if (section == null) {
            return new ResolvedSectionTarget(null, "", null);
        }
        if (semRepo != null && section.getId() != null) {
            List<SectionSemesterTimetable> list = semRepo.findBySectionIdOrderByLastUploadedAtDesc(section.getId());
            if (!list.isEmpty()) {
                SectionSemesterTimetable latest = list.get(0);
                return new ResolvedSectionTarget(
                        latest.getSemester(),
                        normalizeAcademicYear(latest.getAcademicYear()),
                        latest.getTimetableLayoutJson()
                );
            }
        }
        return new ResolvedSectionTarget(
                section.getSemester(),
                normalizeAcademicYear(section.getActiveAcademicYear()),
                section.getTimetableLayoutJson()
        );
    }
}
