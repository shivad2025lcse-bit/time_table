package com.smarttimetable.advisor.repository;

import com.smarttimetable.advisor.entity.ClassDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClassDocumentRepository extends JpaRepository<ClassDocument, Long> {
    List<ClassDocument> findBySectionNameIgnoreCaseOrderByCreatedAtDesc(String sectionName);
    List<ClassDocument> findBySectionNameIgnoreCaseOrSectionNameIgnoreCaseOrderByCreatedAtDesc(
            String sectionName, String broadcastSectionName);
    List<ClassDocument> findAllByOrderByCreatedAtDesc();
}
