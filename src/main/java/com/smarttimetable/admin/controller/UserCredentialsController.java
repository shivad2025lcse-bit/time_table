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

        List<Map<String, String>> result = users.stream().map(u -> {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("username", u.getUsername());
            m.put("rawPassword", u.getRawPassword() != null ? u.getRawPassword() : "(encrypted)");
            m.put("role", u.getRole() != null ? u.getRole().name() : "");
            m.put("email", u.getEmail() != null ? u.getEmail() : "");
            m.put("active", String.valueOf(u.isActive()));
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
