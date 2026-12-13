package com.smarttimetable.advisor.repository;

import com.smarttimetable.advisor.entity.SectionSemesterTimetable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SectionSemesterTimetableRepository extends JpaRepository<SectionSemesterTimetable, Long> {
    Optional<SectionSemesterTimetable> findFirstBySectionIdAndSemesterAndAcademicYearOrderByLastUploadedAtDesc(
            Long sectionId, Integer semester, String academicYear);

    List<SectionSemesterTimetable> findBySectionIdOrderByLastUploadedAtDesc(Long sectionId);

    List<SectionSemesterTimetable> findBySectionIdAndSemesterOrderByLastUploadedAtDesc(Long sectionId, Integer semester);

    List<SectionSemesterTimetable> findAllByOrderByLastUploadedAtDesc();

    void deleteBySectionId(Long sectionId);
}
