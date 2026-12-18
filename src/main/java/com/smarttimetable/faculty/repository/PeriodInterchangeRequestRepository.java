package com.smarttimetable.faculty.repository;

import com.smarttimetable.faculty.entity.PeriodInterchangeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface PeriodInterchangeRequestRepository extends JpaRepository<PeriodInterchangeRequest, Long> {
    List<PeriodInterchangeRequest> findAllByOrderByCreatedAtDescIdDesc();
    List<PeriodInterchangeRequest> findByDateOrderByCreatedAtDescIdDesc(LocalDate date);
}
