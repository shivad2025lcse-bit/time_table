package com.smarttimetable.advisor.controller;

import com.smarttimetable.student.entity.StudentNotificationRegistration;
import com.smarttimetable.student.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@CrossOrigin(origins = "*")
public class NotificationController {

    @Autowired
    private NotificationService notificationService;

    @PostMapping("/register")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> registerEmailOrPhone(
            @RequestParam String name,
            @RequestParam(required = false, defaultValue = "") String email,
            @RequestParam(required = false, defaultValue = "") String phone,
            @RequestParam(required = false, defaultValue = "STUDENT") String role,
            @RequestParam(required = false) Long sectionId
    ) {
        if ((email == null || email.isBlank()) && (phone == null || phone.isBlank())) {
            return ResponseEntity.badRequest().body(Map.of("error", "At least one of email or phone is required."));
        }
        return ResponseEntity.ok(notificationService.registerEmailOrPhone(name, email, phone, role, sectionId));
    }

    @GetMapping("/section/{sectionId}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<List<StudentNotificationRegistration>> getRegistrations(@PathVariable Long sectionId) {
        return ResponseEntity.ok(notificationService.getRegistrationsBySection(sectionId));
    }

    @PostMapping("/send-sms-alert")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FACULTY')")
    public ResponseEntity<Map<String, Object>> sendSmsNotification(
            @RequestParam(required = false) Long sectionId,
            @RequestParam String subjectName,
            @RequestParam String day,
            @RequestParam String timeSlotLabel,
            @RequestParam(defaultValue = "Reminder: Please attend your upcoming scheduled class period at Sri Eshwar College.") String message
    ) {
        return ResponseEntity.ok(notificationService.sendSmsNotification(sectionId, subjectName, day, timeSlotLabel, message));
    }
}
