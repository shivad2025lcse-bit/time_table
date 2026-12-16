package com.smarttimetable.student.repository;

import com.smarttimetable.student.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByRegisterNumber(String registerNumber);
    List<Student> findByRegisterNumberIgnoreCase(String registerNumber);
    Optional<Student> findByUserId(Long userId);
    List<Student> findBySectionId(Long sectionId);
    long countBySectionId(Long sectionId);
    @Query("SELECT s.section.id, COUNT(s) FROM Student s WHERE s.section IS NOT NULL GROUP BY s.section.id")
    List<Object[]> countStudentsGroupedBySectionId();
    List<Student> findByDepartmentId(Long departmentId);
}
