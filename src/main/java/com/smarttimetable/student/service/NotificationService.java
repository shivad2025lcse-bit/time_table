package com.smarttimetable.student.service;

import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.student.entity.StudentNotificationRegistration;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.student.repository.StudentNotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    @Autowired
    private StudentNotificationRepository notificationRepository;

    @Autowired
    private SectionRepository sectionRepository;

    public StudentNotificationRegistration registerEmailOrPhone(String name, String email, String phone, String role, Long sectionId) {
        String cleanEmail = email != null ? email.trim() : "";
        String cleanPhone = phone != null ? phone.trim() : "";
        Section section = sectionId != null ? sectionRepository.findById(sectionId).orElse(null) : null;

        List<StudentNotificationRegistration> existing = sectionId != null
                ? notificationRepository.findBySectionId(sectionId)
                : notificationRepository.findAll();
        for (StudentNotificationRegistration reg : existing) {
            boolean emailMatch = !cleanEmail.isEmpty() && reg.getEmail() != null && cleanEmail.equalsIgnoreCase(reg.getEmail().trim());
            boolean phoneMatch = !cleanPhone.isEmpty() && reg.getPhone() != null && cleanPhone.equalsIgnoreCase(reg.getPhone().trim());
            if (emailMatch || phoneMatch) {
                reg.setStudentName(name != null ? name.trim() : reg.getStudentName());
                if (!cleanEmail.isEmpty()) reg.setEmail(cleanEmail);
                if (!cleanPhone.isEmpty()) reg.setPhone(cleanPhone);
                if (role != null && !role.isBlank()) reg.setUserRole(role.trim());
                reg.setActive(true);
                return notificationRepository.save(reg);
            }
        }

        StudentNotificationRegistration registration = new StudentNotificationRegistration(
                name != null ? name.trim() : "Member", cleanEmail, cleanPhone, role, section, true);
        return notificationRepository.save(registration);
    }

    public List<StudentNotificationRegistration> getRegistrationsBySection(Long sectionId) {
        return notificationRepository.findBySectionId(sectionId).stream()
                .filter(StudentNotificationRegistration::isActive)
                .toList();
    }

    public Map<String, Object> sendSmsNotification(Long sectionId, String subjectName, String day, String timeSlotLabel, String message) {
        List<StudentNotificationRegistration> rawSubs = sectionId != null
                ? notificationRepository.findBySectionId(sectionId)
                : notificationRepository.findAll();
        List<StudentNotificationRegistration> subscribers = rawSubs.stream()
                .filter(StudentNotificationRegistration::isActive)
                .toList();

        long phoneCount = subscribers.stream()
                .filter(s -> s.getPhone() != null && !s.getPhone().isBlank())
                .count();

        Section section = sectionId != null ? sectionRepository.findById(sectionId).orElse(null) : null;

        Map<String, Object> result = new HashMap<>();
        result.put("sectionName", section != null ? section.getSectionName() : "All Sections");
        result.put("subjectName", subjectName);
        result.put("day", day);
        result.put("timeSlot", timeSlotLabel);
        result.put("totalSmsRecipients", phoneCount);
        result.put("totalActiveSubscribers", subscribers.size());
        result.put("message", message);
        result.put("status", "SUCCESS");

        if (log.isInfoEnabled()) {
            log.info("==================================================");
            log.info("SMS PERIOD NOTIFICATION BROADCAST (SRI ESHWAR COLLEGE)");
            log.info("Section: {}", section != null ? section.getSectionName() : "All Sections");
            log.info("Subject/Period: {} | {} ({})", subjectName, day, timeSlotLabel);
            log.info("SMS Message: {}", message);
            log.info("Phone Recipients ({}):", subscribers.size());
            for (StudentNotificationRegistration s : subscribers) {
                if (s.getPhone() != null && !s.getPhone().isEmpty()) {
                    log.info("  - Sending SMS to Phone: {} ({} - {})", s.getPhone(), s.getStudentName(), s.getUserRole());
                } else {
                    log.info("  - Sending Email to: {} ({})", s.getEmail(), s.getStudentName());
                }
            }
            log.info("==================================================");
        }

        return result;
    }
}
