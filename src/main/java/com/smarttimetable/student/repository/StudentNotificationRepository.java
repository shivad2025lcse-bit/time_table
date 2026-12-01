package com.smarttimetable.student.repository;

import com.smarttimetable.student.entity.StudentNotificationRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StudentNotificationRepository extends JpaRepository<StudentNotificationRegistration, Long> {
    List<StudentNotificationRegistration> findBySectionId(Long sectionId);
    List<StudentNotificationRegistration> findByEmail(String email);
}
