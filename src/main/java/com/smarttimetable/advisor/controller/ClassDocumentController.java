package com.smarttimetable.advisor.controller;

import com.smarttimetable.advisor.entity.ClassDocument;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.advisor.repository.ClassDocumentRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.common.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Locale;

@RestController
@RequestMapping("/api/class-documents")
@CrossOrigin(origins = "*")
public class ClassDocumentController {

    @Autowired
    private ClassDocumentRepository classDocumentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    private static final String ALL_CLASSES_SECTION = "ALL CLASSES";

    private static boolean hasAuthority(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }

    @PostMapping("/publish")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> publishDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sectionName", required = false, defaultValue = "") String sectionName,
            @RequestParam(value = "publishAllClasses", required = false, defaultValue = "false") boolean publishAllClasses,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "note", required = false) String note,
            @RequestParam(value = "publishedBy", required = false) String publishedBy,
            Authentication authentication) {
        try {
            if (file == null || file.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Please select a PDF or image file."));
            }
            String cleanSection = sectionName != null ? sectionName.trim().replaceAll("\\s+", " ") : "";
            boolean isBroadcast = publishAllClasses
                    || ALL_CLASSES_SECTION.equalsIgnoreCase(cleanSection)
                    || "ALL".equalsIgnoreCase(cleanSection);

            if (isBroadcast) {
                if (!hasAuthority(authentication, "ROLE_ADMIN")) {
                    return ResponseEntity.status(403).body(Map.of("error", "Only Admin can publish files to All Classes."));
                }
                cleanSection = ALL_CLASSES_SECTION;
            } else if (cleanSection.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Target class section is required."));
            }

            String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
            String lowerName = originalName.toLowerCase(Locale.ROOT);
            String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";

            boolean isPdf = contentType.contains("pdf") || lowerName.endsWith(".pdf");
            boolean isImage = contentType.startsWith("image/")
                    || lowerName.endsWith(".png") || lowerName.endsWith(".jpg")
                    || lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp") || lowerName.endsWith(".gif");

            if (!isPdf && !isImage) {
                return ResponseEntity.badRequest().body(Map.of("error", "Only PDF and image files (.pdf, .png, .jpg, .webp) are supported."));
            }

            String effectiveContentType;
            if (isPdf) {
                effectiveContentType = "application/pdf";
            } else if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) {
                effectiveContentType = "image/jpeg";
            } else if (lowerName.endsWith(".webp")) {
                effectiveContentType = "image/webp";
            } else if (lowerName.endsWith(".gif")) {
                effectiveContentType = "image/gif";
            } else if (contentType.equals("image/jpeg") || contentType.equals("image/png")
                    || contentType.equals("image/webp") || contentType.equals("image/gif")) {
                effectiveContentType = contentType;
            } else {
                effectiveContentType = "image/png";
            }

            boolean isAdminActor = hasAuthority(authentication, "ROLE_ADMIN");
            String resolvedSender = isAdminActor && publishedBy != null ? publishedBy.trim() : "";
            if (resolvedSender.isEmpty() && authentication != null) {
                User actorUser = userRepository.findByUsernameIgnoreCase(authentication.getName()).orElse(null);
                Teacher teacher = actorUser != null ? teacherRepository.findByUserId(actorUser.getId()).orElse(null) : null;
                if (teacher != null) {
                    String baseName = (teacher.getDisplayName() != null && !teacher.getDisplayName().isBlank())
                            ? teacher.getDisplayName().trim() : teacher.getName().trim();
                    String subj = teacher.getSubjectHandling() != null ? teacher.getSubjectHandling().trim() : "";
                    resolvedSender = subj.isEmpty() ? baseName : (baseName + " (" + subj + ")");
                } else {
                    resolvedSender = authentication.getName();
                }
            }
            if (resolvedSender.isEmpty()) resolvedSender = "Faculty";

            String cleanTitle = (title != null && !title.trim().isEmpty()) ? title.trim() : originalName;
            String cleanNote = note != null ? note.trim() : "";
            if (cleanTitle.length() > 180) cleanTitle = cleanTitle.substring(0, 180);
            if (cleanNote.length() > 400) cleanNote = cleanNote.substring(0, 400);
            if (originalName.length() > 255) originalName = originalName.substring(0, 255);
            if (resolvedSender.length() > 120) resolvedSender = resolvedSender.substring(0, 120);

            ClassDocument doc = new ClassDocument();
            doc.setSectionName(cleanSection);
            doc.setTitle(cleanTitle);
            doc.setNote(cleanNote);
            doc.setFileName(originalName);
            doc.setContentType(effectiveContentType);
            doc.setFileData(file.getBytes());
            doc.setPublishedBy(resolvedSender);
            doc.setCreatedAt(LocalDateTime.now());

            ClassDocument saved = classDocumentRepository.save(doc);
            return ResponseEntity.ok(saved);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Failed to publish file."));
        }
    }

    @GetMapping
    public ResponseEntity<List<ClassDocument>> listDocuments(
            @RequestParam(value = "section", required = false) String section,
            @RequestParam(value = "all", required = false, defaultValue = "false") boolean all,
            Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).build();
        }
        boolean isStudent = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"));

        if (isStudent) {
            User user = userRepository.findByUsername(authentication.getName())
                    .or(() -> userRepository.findAllByUsernameIgnoreCase(authentication.getName()).stream().findFirst())
                    .orElse(null);
            if (user == null) return ResponseEntity.ok(Collections.emptyList());
            Student student = studentRepository.findByUserId(user.getId()).orElse(null);
            if (student == null || student.getSection() == null || student.getSection().getSectionName() == null) {
                return ResponseEntity.ok(classDocumentRepository.findBySectionNameIgnoreCaseOrderByCreatedAtDesc(ALL_CLASSES_SECTION));
            }
            String studentSection = student.getSection().getSectionName().trim().replaceAll("\\s+", " ");
            return ResponseEntity.ok(classDocumentRepository.findBySectionNameIgnoreCaseOrSectionNameIgnoreCaseOrderByCreatedAtDesc(
                    studentSection, ALL_CLASSES_SECTION));
        }

        if (all || section == null || section.trim().isEmpty() || "ALL".equalsIgnoreCase(section.trim())) {
            return ResponseEntity.ok(classDocumentRepository.findAllByOrderByCreatedAtDesc());
        }
        String cleanSection = section.trim().replaceAll("\\s+", " ");
        return ResponseEntity.ok(classDocumentRepository.findBySectionNameIgnoreCaseOrderByCreatedAtDesc(cleanSection));
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> viewDocumentFile(@PathVariable Long id, Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(401).build();
        }
        ClassDocument doc = classDocumentRepository.findById(id).orElse(null);
        if (doc == null) {
            return ResponseEntity.notFound().build();
        }

        boolean isStudent = hasAuthority(authentication, "ROLE_STUDENT");
        if (isStudent && !ALL_CLASSES_SECTION.equalsIgnoreCase(doc.getSectionName())) {
            User user = userRepository.findByUsername(authentication.getName())
                    .or(() -> userRepository.findAllByUsernameIgnoreCase(authentication.getName()).stream().findFirst())
                    .orElse(null);
            Student student = (user != null) ? studentRepository.findByUserId(user.getId()).orElse(null) : null;
            String studentSec = (student != null && student.getSection() != null && student.getSection().getSectionName() != null)
                    ? student.getSection().getSectionName().trim().replaceAll("\\s+", " ")
                    : "";
            if (!studentSec.equalsIgnoreCase(doc.getSectionName())) {
                return ResponseEntity.status(403).build();
            }
        }

        HttpHeaders headers = new HttpHeaders();
        MediaType parsedType = MediaType.APPLICATION_OCTET_STREAM;
        try {
            if (doc.getContentType() != null && !doc.getContentType().isBlank()) {
                parsedType = MediaType.parseMediaType(doc.getContentType());
            }
        } catch (Exception ignored) { /* ignored */ }
        if (doc.getFileData() == null || doc.getFileData().length == 0) {
            return ResponseEntity.notFound().build();
        }
        headers.setContentType(parsedType);
        String safeName = (doc.getFileName() != null && !doc.getFileName().isBlank()) ? doc.getFileName() : ("document-" + id);
        headers.setContentDisposition(ContentDisposition.inline().filename(safeName, java.nio.charset.StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(doc.getFileData());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<?> deleteDocument(@PathVariable Long id, Authentication authentication) {
        ClassDocument doc = classDocumentRepository.findById(id).orElse(null);
        if (doc == null) {
            return ResponseEntity.notFound().build();
        }
        if (ALL_CLASSES_SECTION.equalsIgnoreCase(doc.getSectionName()) && !hasAuthority(authentication, "ROLE_ADMIN")) {
            return ResponseEntity.status(403).body(Map.of("error", "Only Admin can delete All Classes files."));
        }
        classDocumentRepository.deleteById(id);
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    @DeleteMapping("/section")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> deleteDocumentsBySection(
            @RequestParam("sectionName") String sectionName,
            Authentication authentication) {
        String clean = sectionName != null ? sectionName.trim().replaceAll("\\s+", " ") : "";
        if ("ALL".equalsIgnoreCase(clean)) {
            clean = ALL_CLASSES_SECTION;
        }
        if (clean.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "sectionName is required."));
        }
        if (ALL_CLASSES_SECTION.equalsIgnoreCase(clean) && !hasAuthority(authentication, "ROLE_ADMIN")) {
            return ResponseEntity.status(403).body(Map.of("error", "Only Admin can delete All Classes files."));
        }
        List<ClassDocument> existing = classDocumentRepository.findBySectionNameIgnoreCaseOrderByCreatedAtDesc(clean);
        int count = existing.size();
        if (count > 0) {
            classDocumentRepository.deleteAll(existing);
        }
        return ResponseEntity.ok(Map.of("deletedCount", count, "sectionName", clean));
    }
}
