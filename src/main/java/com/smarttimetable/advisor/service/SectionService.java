package com.smarttimetable.advisor.service;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.repository.SectionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class SectionService {

    @Autowired
    private SectionRepository sectionRepository;

    public List<Section> getAllSections() {
        return sectionRepository.findAll();
    }

    public Optional<Section> getSectionById(Long id) {
        return sectionRepository.findById(id);
    }

    public Section saveSection(Section section) {
        if (section != null && section.getSectionName() != null) {
            String normalized = normalizeSectionName(section.getSectionName());
            section.setSectionName(normalized);
            Optional<Section> existing = sectionRepository.findBySectionName(normalized);
            if (existing.isPresent() && (section.getId() == null || !existing.get().getId().equals(section.getId()))) {
                return existing.get();
            }
        }
        return sectionRepository.save(section);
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

    public void deleteSection(Long id) {
        sectionRepository.deleteById(id);
    }
}
