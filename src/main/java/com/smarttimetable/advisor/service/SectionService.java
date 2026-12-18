package com.smarttimetable.advisor.service;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.student.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class SectionService {

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired(required = false)
    private SectionSemesterTimetableRepository sectionSemesterTimetableRepository;

    @Autowired(required = false)
    private TimetableRepository timetableRepository;

    @Autowired(required = false)
    private StudentRepository studentRepository;

    public List<Section> getAllSections() {
        List<Section> sections = sectionRepository.findAll();
        if (studentRepository != null && !sections.isEmpty()) {
            Map<Long, Integer> counts = new HashMap<>();
            List<Object[]> grouped = studentRepository.countStudentsGroupedBySectionId();
            if (grouped != null) {
                for (Object[] row : grouped) {
                    if (row != null && row.length >= 2 && row[0] instanceof Number && row[1] instanceof Number) {
                        counts.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
                    }
                }
            }
            for (Section s : sections) {
                if (s != null && s.getId() != null) {
                    s.setEnrolledStudentCount(counts.getOrDefault(s.getId(), 0));
                }
            }
        }
        return sections;
    }

    public Optional<Section> getSectionById(Long id) {
        Optional<Section> opt = sectionRepository.findById(id);
        if (opt.isPresent() && studentRepository != null && id != null) {
            opt.get().setEnrolledStudentCount((int) studentRepository.countBySectionId(id));
        }
        return opt;
    }

    @Transactional(rollbackFor = Exception.class)
    public Section saveSection(Section section) {
        if (section == null) {
            throw new IllegalArgumentException("Section payload must not be null.");
        }
        if (section.getSectionName() != null) {
            String normalized = normalizeSectionName(section.getSectionName());
            section.setSectionName(normalized);
            Optional<Section> existing = sectionRepository.findBySectionName(normalized)
                    .or(() -> sectionRepository.findBySectionNameIgnoreCase(normalized));
            if (existing.isPresent() && (section.getId() == null || !existing.get().getId().equals(section.getId()))) {
                Section found = existing.get();
                if (studentRepository != null && found.getId() != null) {
                    found.setEnrolledStudentCount((int) studentRepository.countBySectionId(found.getId()));
                }
                return found;
            }
        }
        Section saved = sectionRepository.save(section);
        if (studentRepository != null && saved.getId() != null) {
            saved.setEnrolledStudentCount((int) studentRepository.countBySectionId(saved.getId()));
        }
        return saved;
    }

    public static String normalizeSectionName(String raw) {
        String clean = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        // Collapse accidental double prefix such as "2 CSE II CSE A" -> "II CSE A"
        java.util.regex.Matcher dupPrefix = java.util.regex.Pattern
                .compile("(?i)^(?:I|II|III|IV|[1-4])\\s+[A-Za-z&.-]+\\s+((?:I|II|III|IV|[1-4])\\s+[A-Za-z&.-]+\\s+[A-Za-z0-9]+)$")
                .matcher(clean);
        if (dupPrefix.matches()) {
            clean = dupPrefix.group(1);
        }
        return clean;
    }

    @Transactional
    public void deleteSection(Long id) {
        if (studentRepository != null && id != null && studentRepository.countBySectionId(id) > 0) {
            throw new IllegalStateException("Cannot delete section while students remain enrolled in it. Reassign or remove students first.");
        }
        if (timetableRepository != null) {
            timetableRepository.deleteBySectionId(id);
        }
        if (sectionSemesterTimetableRepository != null) {
            sectionSemesterTimetableRepository.deleteBySectionId(id);
        }
        sectionRepository.deleteById(id);
    }
}
