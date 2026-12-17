package com.smarttimetable.student.repository;

import com.smarttimetable.student.entity.QuizRetestRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface QuizRetestRequestRepository extends JpaRepository<QuizRetestRequest, Long> {
    List<QuizRetestRequest> findByQuizIdAndStudentIdOrderByRequestedAtDesc(Long quizId, Long studentId);
    List<QuizRetestRequest> findByTeacherIdOrderByRequestedAtDesc(Long teacherId);
    List<QuizRetestRequest> findByStudentIdOrderByRequestedAtDesc(Long studentId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM quiz_retest_requests WHERE quiz_id = :quizId", nativeQuery = true)
    int deleteByQuizId(@Param("quizId") Long quizId);
}
