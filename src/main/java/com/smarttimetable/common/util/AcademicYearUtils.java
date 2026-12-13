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

        String fallbackAy = !prefAy.isEmpty()
                ? prefAy
                : normalizeAcademicYear(section.getActiveAcademicYear());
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
