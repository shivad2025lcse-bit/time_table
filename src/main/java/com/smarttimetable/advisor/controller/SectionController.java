package com.smarttimetable.advisor.controller;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.advisor.entity.SectionSemesterTimetable;
import com.smarttimetable.advisor.repository.SectionSemesterTimetableRepository;
import com.smarttimetable.advisor.service.SectionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/sections")
@CrossOrigin(origins = "*")
public class SectionController {

    @Autowired
    private SectionService sectionService;

    @Autowired(required = false)
    private SectionSemesterTimetableRepository sectionSemesterTimetableRepository;

    @GetMapping
    public ResponseEntity<List<Section>> getAllSections() {
        return ResponseEntity.ok(sectionService.getAllSections());
    }

    @GetMapping("/semester-timetables")
    public ResponseEntity<List<Map<String, Object>>> getSemesterTimetableLayouts(
            @RequestParam(required = false) Long sectionId,
            @RequestParam(required = false) Integer semester,
            @RequestParam(required = false) String academicYear) {
        if (sectionSemesterTimetableRepository == null) {
            return ResponseEntity.ok(List.of());
        }
        String normAy = com.smarttimetable.common.util.AcademicYearUtils.normalizeAcademicYear(academicYear);
        List<SectionSemesterTimetable> rows = sectionSemesterTimetableRepository.findAllByOrderByLastUploadedAtDesc();
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (SectionSemesterTimetable r : rows) {
            if (r.getSection() == null) continue;
            if (sectionId != null && !Objects.equals(r.getSection().getId(), sectionId)) continue;
            if (semester != null && !Objects.equals(r.getSemester(), semester)) continue;
            if (!normAy.isEmpty() && !com.smarttimetable.common.util.AcademicYearUtils.academicYearMatches(r.getAcademicYear(), normAy)) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("sectionId", r.getSection().getId());
            m.put("sectionName", r.getSection().getSectionName());
            m.put("semester", r.getSemester());
            m.put("academicYear", r.getAcademicYear());
            m.put("yearLevel", r.getYearLevel());
            m.put("batchStartYear", r.getBatchStartYear());
            m.put("timetableLayoutJson", r.getTimetableLayoutJson());
            m.put("lastUploadedAt", r.getLastUploadedAt() != null ? r.getLastUploadedAt().toString() : null);
            out.add(m);
        }
        return ResponseEntity.ok(out);
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<Section> createSection(@RequestBody Section section) {
        return ResponseEntity.ok(sectionService.saveSection(section));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<Void> deleteSection(@PathVariable Long id) {
        sectionService.deleteSection(id);
        return ResponseEntity.noContent().build();
    }
}
