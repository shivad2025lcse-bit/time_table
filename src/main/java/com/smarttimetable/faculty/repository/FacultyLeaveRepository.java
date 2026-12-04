package com.smarttimetable.faculty.repository;

import com.smarttimetable.faculty.entity.FacultyLeave;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface FacultyLeaveRepository extends JpaRepository<FacultyLeave, Long> {
    List<FacultyLeave> findByDate(LocalDate date);
    Optional<FacultyLeave> findByDateAndTeacherId(LocalDate date, Long teacherId);
    List<FacultyLeave> findByTeacherIdOrderByDateAsc(Long teacherId);
    List<FacultyLeave> findByDateBetweenOrderByDateAsc(LocalDate fromDate, LocalDate toDate);
    List<FacultyLeave> findByTeacherIdAndDateBetweenOrderByDateAsc(Long teacherId, LocalDate fromDate, LocalDate toDate);
}
