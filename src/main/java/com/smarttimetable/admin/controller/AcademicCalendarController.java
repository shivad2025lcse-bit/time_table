package com.smarttimetable.admin.controller;

import com.smarttimetable.admin.entity.AcademicCalendar;
import com.smarttimetable.admin.service.AcademicCalendarService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/academic-calendar")
@CrossOrigin(origins = "*")
public class AcademicCalendarController {

    @Autowired
    private AcademicCalendarService calendarService;

    @GetMapping("/active")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
    public ResponseEntity<?> getActiveCalendar() {
        return calendarService.getActiveCalendar()
                .<ResponseEntity<?>>map(cal -> ResponseEntity.ok(calendarService.toDto(cal)))
                .orElseGet(() -> ResponseEntity.ok(Map.of("active", false)));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
    public ResponseEntity<List<Map<String, Object>>> listCalendars() {
        List<Map<String, Object>> list = calendarService.listCalendars().stream()
                .map(calendarService::toDto)
                .toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/{id}/file")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY', 'ROLE_STUDENT')")
    public ResponseEntity<byte[]> viewCalendarFile(@PathVariable Long id) {
        AcademicCalendar cal = calendarService.getCalendarById(id).orElse(null);
        if (cal == null || cal.getFileData() == null || cal.getFileData().length == 0) {
            return ResponseEntity.notFound().build();
        }
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(cal.getContentType());
        } catch (Exception ignored) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(cal.getFileName() != null ? cal.getFileName() : ("academic-calendar-" + id), StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(cal.getFileData());
    }

    @GetMapping("/{id}/preview-image")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<byte[]> previewCalendarImage(@PathVariable Long id) {
        byte[] png = calendarService.renderPreviewPngById(id);
        if (png == null || png.length == 0) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }

    @PostMapping("/render-preview")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> renderUploadedCalendarPreview(@RequestParam("file") MultipartFile file) {
        try {
            if (file == null || file.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Calendar file is required."));
            }
            byte[] png = AcademicCalendarService.renderPreviewPng(file.getBytes(), file.getContentType());
            if (png == null || png.length == 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Unable to render preview image from uploaded file."));
            }
            return ResponseEntity.ok(Map.of(
                    "imageDataUrl", "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
            ));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Preview render failed."));
        }
    }

    @GetMapping("/{id}/prepare-ocr")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> prepareOcrRegionsById(@PathVariable Long id) {
        Map<String, Object> regions = calendarService.prepareOcrRegionsById(id);
        return ResponseEntity.ok(regions);
    }

    @PostMapping("/prepare-ocr")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> prepareOcrRegionsUpload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "academicYear", required = false) String academicYear,
            @RequestParam(value = "semesterType", required = false) String semesterType,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate) {
        try {
            if (file == null || file.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Calendar file is required."));
            }
            return ResponseEntity.ok(AcademicCalendarService.prepareOcrRegions(
                    file.getBytes(), file.getContentType(), startDate, academicYear, semesterType));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "OCR cell preparation failed."));
        }
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> uploadCalendar(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "academicYear", required = false) String academicYear,
            @RequestParam(value = "semesterType", required = false) String semesterType,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(value = "firstThirdSatHoliday", required = false, defaultValue = "true") boolean firstThirdSatHoliday,
            @RequestParam(value = "allSaturdaysHoliday", required = false, defaultValue = "false") boolean allSaturdaysHoliday,
            @RequestParam(value = "sundayHoliday", required = false, defaultValue = "true") boolean sundayHoliday,
            @RequestParam(value = "holidaysJson", required = false) String holidaysJson,
            @RequestParam(value = "extractedText", required = false) String extractedText,
            @RequestParam(value = "cellAnnotationsJson", required = false) String cellAnnotationsJson,
            Authentication authentication) {
        try {
            String uploadedBy = authentication != null ? authentication.getName() : "admin";
            AcademicCalendar saved = calendarService.createOrUploadCalendar(
                    file, title, academicYear, semesterType,
                    startDate, endDate, firstThirdSatHoliday, allSaturdaysHoliday, sundayHoliday,
                    holidaysJson, extractedText, cellAnnotationsJson, uploadedBy);
            return ResponseEntity.ok(calendarService.toDto(saved));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Failed to save academic calendar."));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> updateCalendar(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        try {
            return calendarService.updateCalendar(id, body)
                    .<ResponseEntity<?>>map(cal -> ResponseEntity.ok(calendarService.toDto(cal)))
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Failed to update academic calendar."));
        }
    }

    @PostMapping("/plan-change")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> applyPlanChange(@RequestBody Map<String, Object> body, Authentication authentication) {
        try {
            String adminUsername = authentication != null ? authentication.getName() : "admin";
            AcademicCalendar saved = calendarService.applyPlanChange(body, adminUsername);
            return ResponseEntity.ok(calendarService.toDto(saved));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Failed to apply Academic Calendar plan change."));
        }
    }

    @PostMapping("/{id}/reextract")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> reextractCalendar(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        try {
            String extractedText = body != null && body.get("extractedText") != null
                    ? String.valueOf(body.get("extractedText"))
                    : null;
            String cellAnnotationsJson = body != null && body.get("cellAnnotationsJson") != null
                    ? String.valueOf(body.get("cellAnnotationsJson"))
                    : null;
            return calendarService.reextractFromStoredFile(id, extractedText, cellAnnotationsJson)
                    .<ResponseEntity<?>>map(cal -> ResponseEntity.ok(calendarService.toDto(cal)))
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Failed to re-extract holidays."));
        }
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> activateCalendar(@PathVariable Long id) {
        return calendarService.activateCalendar(id)
                .<ResponseEntity<?>>map(cal -> ResponseEntity.ok(calendarService.toDto(cal)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> deleteCalendar(@PathVariable Long id) {
        if (!calendarService.deleteCalendar(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }
}
