package com.smarttimetable.admin.controller;

import com.smarttimetable.common.entity.Role;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.common.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin/credentials")
@CrossOrigin(origins = "*")
public class UserCredentialsController {

    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Autowired(required = false)
    private com.smarttimetable.student.repository.StudentRepository studentRepository;

    /**
     * Returns username + rawPassword for all users, grouped by role.
     * Restricted to ADMIN only.
     */
    @GetMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<List<Map<String, String>>> getAllCredentials(
            @RequestParam(required = false) String role) {

        List<User> users;
        if (role != null && !role.isBlank()) {
            try {
                String normRole = role.trim().toUpperCase(Locale.ROOT);
                if (!normRole.startsWith("ROLE_")) {
                    normRole = "ROLE_" + normRole;
                }
                Role r = Role.valueOf(normRole);
                users = userRepository.findAll().stream()
                        .filter(u -> u.getRole() == r)
                        .collect(Collectors.toList());
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Collections.emptyList());
            }
        } else {
            users = userRepository.findAll();
        }

        final Map<Long, com.smarttimetable.student.entity.Student> studentByUserId = new LinkedHashMap<>();
        if (studentRepository != null) {
            for (com.smarttimetable.student.entity.Student st : studentRepository.findAll()) {
                if (st.getUser() != null && st.getUser().getId() != null) {
                    studentByUserId.put(st.getUser().getId(), st);
                }
            }
        }

        List<Map<String, String>> result = users.stream().map(u -> {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("username", u.getUsername());
            m.put("rawPassword", u.getRawPassword() != null ? u.getRawPassword() : "(encrypted)");
            m.put("role", u.getRole() != null ? u.getRole().name() : "");
            m.put("email", u.getEmail() != null ? u.getEmail() : "");
            m.put("active", String.valueOf(u.isActive()));
            com.smarttimetable.student.entity.Student st = studentByUserId.get(u.getId());
            if (st != null) {
                if (st.getSection() != null && st.getSection().getSectionName() != null) {
                    m.put("sectionName", st.getSection().getSectionName());
                }
                if (st.getSemester() != null) m.put("semester", String.valueOf(st.getSemester()));
                if (st.getBatchStartYear() != null) {
                    m.put("batch", st.getBatchStartYear() + "-" + (st.getBatchStartYear() + 4));
                }
                if (st.getAcademicYear() != null && !st.getAcademicYear().isBlank()) {
                    m.put("academicYear", st.getAcademicYear());
                }
                if (st.getEntryType() != null) m.put("entryType", st.getEntryType());
                if (st.getEnrollmentDate() != null) m.put("enrollmentDate", st.getEnrollmentDate().toString());
            }
            return m;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }
    
    @PostMapping("/reset")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Map<String, String>> adminResetPassword(
            @RequestBody Map<String, String> payload) {
        
        String username = payload.get("username");
        String newPassword = payload.get("newPassword");
        
        if (username == null || newPassword == null || username.isBlank() || newPassword.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Username and new password are required"));
        }
        
        String cleanUser = username.trim();
        User user = userRepository.findByUsername(cleanUser)
                .orElseGet(() -> userRepository.findAllByUsernameIgnoreCase(cleanUser).stream().findFirst().orElse(null));
        if (user == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "User not found"));
        }
        
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setRawPassword(newPassword);
        userRepository.save(user);
        
        return ResponseEntity.ok(Map.of("message", "Password reset successfully for " + username));
    }
}
