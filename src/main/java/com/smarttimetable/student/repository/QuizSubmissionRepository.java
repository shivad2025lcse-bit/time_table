package com.smarttimetable.student.repository;

import com.smarttimetable.student.entity.QuizSubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface QuizSubmissionRepository extends JpaRepository<QuizSubmission, Long> {
    List<QuizSubmission> findByQuizId(Long quizId);
    List<QuizSubmission> findByStudentId(Long studentId);
    List<QuizSubmission> findByQuizIdAndStudentIdOrderBySubmittedAtDesc(Long quizId, Long studentId);
    Optional<QuizSubmission> findByQuizIdAndStudentId(Long quizId, Long studentId);
    
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query(value = "DELETE FROM quiz_submissions WHERE quiz_id = :quizId", nativeQuery = true)
    int deleteByQuizId(@org.springframework.data.repository.query.Param("quizId") Long quizId);
}
