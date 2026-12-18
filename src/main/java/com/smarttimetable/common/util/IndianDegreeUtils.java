package com.smarttimetable.common.util;

import com.smarttimetable.admin.entity.Course;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.student.repository.StudentRepository;

import java.util.*;

/**
 * Authoritative Indian UG Engineering degree classification (B.E. vs B.Tech.)
 * aligned with Anna University / AICTE / Sri Eshwar College of Engineering programmes.
 */
public final class IndianDegreeUtils {

    private static final Set<String> BTECH_BRANCHES = Set.of(
            "IT", "AIDS", "CSBS", "BT", "BIOTECH", "FT", "FOODTECH",
            "CHEMICAL", "CHEM", "TEXTILE", "AGRI", "AGRICULTURAL"
    );

    private static final Map<String, String> CANONICAL_COURSE_NAMES = Map.ofEntries(
            Map.entry("BE-CSE", "B.E. Computer Science and Engineering"),
            Map.entry("BE-ECE", "B.E. Electronics and Communication Engineering"),
            Map.entry("BE-EEE", "B.E. Electrical and Electronics Engineering"),
            Map.entry("BE-MECH", "B.E. Mechanical Engineering"),
            Map.entry("BE-CIVIL", "B.E. Civil Engineering"),
            Map.entry("BE-AIML", "B.E. CSE (Artificial Intelligence & Machine Learning)"),
            Map.entry("BE-CYBER", "B.E. CSE (Cyber Security)"),
            Map.entry("BE-CCE", "B.E. Computer and Communication Engineering"),
            Map.entry("BE-VLSI", "B.E. Electronics Engineering (VLSI Design & Technology)"),
            Map.entry("BTECH-IT", "B.Tech. Information Technology"),
            Map.entry("BTECH-AIDS", "B.Tech. Artificial Intelligence & Data Science"),
            Map.entry("BTECH-CSBS", "B.Tech. Computer Science & Business Systems")
    );

    private IndianDegreeUtils() {}

    /**
     * Normalizes department codes/names into a canonical uppercase branch token (e.g. "AI & DS" -> "AIDS", "Mechanical" -> "MECH").
     */
    public static String canonicalBranchToken(String rawDept) {
        if (rawDept == null) return "CSE";
        String upper = rawDept.trim().toUpperCase(Locale.ROOT)
                .replace("&", " AND ");
        String compact = upper.replaceAll("[^A-Z0-9]", "");
        if (compact.isEmpty()) return "CSE";
        if (compact.equals("AIANDDS") || compact.equals("AIDS") || compact.contains("ARTIFICIALINTELLIGENCEANDDATASCIENCE")) {
            return "AIDS";
        }
        if (compact.equals("AIANDML") || compact.equals("AIML") || compact.contains("MACHINELEARNING")) {
            return "AIML";
        }
        if (compact.contains("MECHANICAL") || compact.equals("MECH")) return "MECH";
        if (compact.contains("CIVIL")) return "CIVIL";
        if (compact.contains("ELECTRICALANDELECTRONICS") || compact.equals("EEE")) return "EEE";
        if (compact.contains("ELECTRONICSANDCOMMUNICATION") || compact.equals("ECE")) return "ECE";
        if (compact.contains("INFORMATIONTECHNOLOGY") || compact.equals("IT")) return "IT";
        if (compact.contains("COMPUTERSCIENCEANDBUSINESS") || compact.equals("CSBS")) return "CSBS";
        if (compact.contains("CYBERSECURITY") || compact.equals("CYBER")) return "CYBER";
        if (compact.contains("COMPUTERANDCOMMUNICATION") || compact.equals("CCE")) return "CCE";
        if (compact.contains("VLSI")) return "VLSI";
        if (compact.contains("COMPUTERSCIENCEANDENGINEERING") || compact.equals("CSE")) return "CSE";
        if (compact.contains("BIOTECH")) return "BIOTECH";
        return compact;
    }

    /**
     * Returns true for Indian B.Tech. engineering streams (IT, AI&DS, CSBS, Biotech, etc.)
     * and false for Indian B.E. engineering streams (CSE, ECE, EEE, Mechanical, Civil, AI&ML, CCE, Cyber Security, etc.).
     */
    public static boolean isBTechBranch(String rawBranchOrDept) {
        String token = canonicalBranchToken(rawBranchOrDept);
        return BTECH_BRANCHES.contains(token);
    }

    public static String resolveCourseCode(String rawDept) {
        String token = canonicalBranchToken(rawDept);
        return (isBTechBranch(token) ? "BTECH-" : "BE-") + token;
    }

    public static String resolveCourseName(String rawDept, String fallbackDeptName) {
        String code = resolveCourseCode(rawDept);
        String known = CANONICAL_COURSE_NAMES.get(code);
        if (known != null) return known;
        String cleanDept = (fallbackDeptName != null && !fallbackDeptName.isBlank())
                ? fallbackDeptName.trim()
                : canonicalBranchToken(rawDept);
        return (isBTechBranch(rawDept) ? "B.Tech. " : "B.E. ") + cleanDept;
    }

    /**
     * Normalizes an explicit course input such as "BTECH-CSE" -> "BE-CSE", "BE-IT" -> "BTECH-IT",
     * while preserving PG courses ("ME-CSE", "M.E.", "MTECH-*").
     */
    public static String normalizeCourseCode(String rawCourseCode, String fallbackDept) {
        String clean = rawCourseCode == null ? "" : rawCourseCode.trim().toUpperCase(Locale.ROOT);
        if (clean.isEmpty()) {
            return resolveCourseCode(fallbackDept);
        }
        String compact = clean.replaceAll("[\\s._]+", "-").replaceAll("-+", "-");
        if (compact.startsWith("ME-") || compact.startsWith("M-E-") || compact.startsWith("MTECH")) {
            return compact;
        }
        if (compact.startsWith("BTECH-") || compact.startsWith("B-TECH-")) {
            String branch = compact.replaceFirst("^B-?TECH-", "");
            return resolveCourseCode(branch);
        }
        if (compact.startsWith("BE-") || compact.startsWith("B-E-")) {
            String branch = compact.replaceFirst("^B-?E-", "");
            return resolveCourseCode(branch);
        }
        if (fallbackDept != null && !fallbackDept.isBlank()) {
            return resolveCourseCode(fallbackDept);
        }
        return resolveCourseCode(clean);
    }

    public static Course resolveOrCreateCourse(
            CourseRepository courseRepo,
            Department dept,
            String explicitCourseInput) {
        if (courseRepo == null || dept == null) return null;
        String deptKey = (dept.getCode() != null && !dept.getCode().isBlank()) ? dept.getCode() : dept.getName();
        String targetCode = normalizeCourseCode(explicitCourseInput, deptKey);
        String targetName = CANONICAL_COURSE_NAMES.getOrDefault(
                targetCode,
                resolveCourseName(deptKey, dept.getName())
        );

        Optional<Course> exact = courseRepo.findByCode(targetCode)
                .or(() -> courseRepo.findByName(targetName));
        if (exact.isPresent()) {
            Course existing = exact.get();
            if (!targetName.equals(existing.getName()) && !targetCode.startsWith("ME-")) {
                existing.setName(targetName);
                return courseRepo.save(existing);
            }
            return existing;
        }

        // Migrate any legacy wrong-degree row (e.g. BTECH-CSE -> BE-CSE) before creating a new row
        String legacyCode = targetCode.startsWith("BE-")
                ? "BTECH-" + targetCode.substring(3)
                : (targetCode.startsWith("BTECH-") ? "BE-" + targetCode.substring(6) : "");
        if (!legacyCode.isEmpty()) {
            Optional<Course> legacyOpt = courseRepo.findByCode(legacyCode);
            if (legacyOpt.isPresent()) {
                Course legacy = legacyOpt.get();
                legacy.setCode(targetCode);
                legacy.setName(targetName);
                return courseRepo.save(legacy);
            }
        }

        Course c = new Course();
        c.setCode(targetCode);
        c.setName(targetName);
        c.setDepartment(dept);
        return courseRepo.save(c);
    }

    /**
     * Migrates any legacy incorrect BTECH-/BE- course records on startup while preserving section/student FKs.
     */
    public static void migrateLegacyCourses(
            CourseRepository courseRepo,
            SectionRepository sectionRepo,
            StudentRepository studentRepo) {
        if (courseRepo == null) return;
        List<Course> allCourses = new ArrayList<>(courseRepo.findAll());
        for (Course c : allCourses) {
            String rawCode = c.getCode() != null ? c.getCode().trim() : "";
            if (rawCode.isEmpty()) continue;
            String upper = rawCode.toUpperCase(Locale.ROOT);
            if (upper.startsWith("ME-") || upper.startsWith("MTECH") || upper.startsWith("MBA") || upper.startsWith("MCA")) {
                continue;
            }
            if (!upper.startsWith("BTECH-") && !upper.startsWith("BE-") && !upper.startsWith("B.E") && !upper.startsWith("B.TECH")) {
                continue;
            }
            String deptKey = (c.getDepartment() != null && c.getDepartment().getCode() != null && !c.getDepartment().getCode().isBlank())
                    ? c.getDepartment().getCode()
                    : rawCode.replaceFirst("(?i)^B\\.?TECH-?|^B\\.?E\\.?-?", "");
            String targetCode = normalizeCourseCode(rawCode, deptKey);
            String targetName = resolveCourseName(deptKey, c.getDepartment() != null ? c.getDepartment().getName() : deptKey);
            if (targetCode.equals(c.getCode()) && targetName.equals(c.getName())) {
                continue;
            }

            Course duplicateTarget = courseRepo.findAll().stream()
                    .filter(other -> !Objects.equals(other.getId(), c.getId()) && targetCode.equalsIgnoreCase(other.getCode()))
                    .findFirst().orElse(null);

            if (duplicateTarget != null) {
                if (sectionRepo != null) {
                    for (Section sec : sectionRepo.findByCourseId(c.getId())) {
                        sec.setCourse(duplicateTarget);
                        sectionRepo.save(sec);
                    }
                }
                if (studentRepo != null) {
                    for (Student stu : studentRepo.findAll()) {
                        if (stu.getCourse() != null && Objects.equals(stu.getCourse().getId(), c.getId())) {
                            stu.setCourse(duplicateTarget);
                            studentRepo.save(stu);
                        }
                    }
                }
                courseRepo.delete(c);
            } else {
                c.setCode(targetCode);
                c.setName(targetName);
                courseRepo.save(c);
            }
        }
    }
}
