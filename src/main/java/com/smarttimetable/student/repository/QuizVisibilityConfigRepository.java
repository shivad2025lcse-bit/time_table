package com.smarttimetable.student.repository;

import com.smarttimetable.student.entity.QuizVisibilityConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface QuizVisibilityConfigRepository extends JpaRepository<QuizVisibilityConfig, Long> {
    Optional<QuizVisibilityConfig> findTopByOrderByIdAsc();
}
