package com.smarttimetable.admin.repository;

import com.smarttimetable.admin.entity.AcademicCalendar;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AcademicCalendarRepository extends JpaRepository<AcademicCalendar, Long> {
    Optional<AcademicCalendar> findFirstByActiveTrueOrderByUpdatedAtDesc();
    List<AcademicCalendar> findAllByOrderByActiveDescUpdatedAtDesc();
}
