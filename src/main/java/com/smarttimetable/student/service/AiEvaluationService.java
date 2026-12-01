package com.smarttimetable.student.service;

import java.util.List;
import com.smarttimetable.student.entity.StudentAnswer;
public interface AiEvaluationService {
    String analyzeWeakness(List<StudentAnswer> incorrectAnswers);
}
