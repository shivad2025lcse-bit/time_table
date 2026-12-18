package com.smarttimetable.common.controller;

import com.smarttimetable.common.dto.LoginRequest;
import com.smarttimetable.common.dto.LoginResponse;
import com.smarttimetable.common.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "*")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    @Autowired
    private AuthService authService;

    @Autowired
    private com.smarttimetable.common.repository.UserRepository userRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @PostMapping("/restore-tests")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public String restoreTests() {
        String[] tests = {"studenta", "studentb", "studentc", "studentd", "25cs315", "25cs316"};
        for(String t : tests) {
            if(userRepository.findByUsername(t).isEmpty()
                    && userRepository.findAllByUsernameIgnoreCase(t).isEmpty()) {
                com.smarttimetable.common.entity.User u = new com.smarttimetable.common.entity.User();
                u.setUsername(t);
                u.setEmail(t + "@example.com");
                u.setPassword(passwordEncoder.encode("password123"));
                u.setRawPassword("password123");
                u.setRole(com.smarttimetable.common.entity.Role.ROLE_STUDENT);
                u.setActive(true);
                userRepository.save(u);
            }
        }
        return "Done";
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest loginRequest) {
        try {
            LoginResponse response = authService.login(loginRequest);
            return ResponseEntity.ok(response);
        } catch (AuthenticationException ex) {
            String attemptedUser = loginRequest != null && loginRequest.getUsername() != null
                    ? loginRequest.getUsername().trim() : "";
            log.warn("Failed login attempt for username='{}': {}", attemptedUser, ex.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Invalid username or password."));
        }
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, Object>> resetPassword(
            @RequestParam String username,
            @RequestParam String email,
            @RequestParam String newPassword
    ) {
        try {
            return ResponseEntity.ok(authService.resetPassword(username, email, newPassword));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
        }
    }

    @PostMapping("/verify-recovery")
    public ResponseEntity<Map<String, Object>> verifyRecovery(
            @RequestParam String username,
            @RequestParam String accountType,
            @RequestParam(required = false) String mobile,
            @RequestParam(required = false) String email
    ) {
        try {
            return ResponseEntity.ok(authService.verifyRecovery(username, accountType, mobile, email));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
        }
    }

    @PostMapping("/reset-password/mobile")
    public ResponseEntity<Map<String, Object>> resetPasswordWithMobile(
            @RequestParam String username,
            @RequestParam String accountType,
            @RequestParam String mobile,
            @RequestParam String newPassword
    ) {
        try {
            return ResponseEntity.ok(authService.resetPasswordWithMobile(username, accountType, mobile, newPassword));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
        }
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, Object>> changePassword(
            Authentication authentication,
            @RequestParam String currentPassword,
            @RequestParam String newPassword
    ) {
        if (authentication == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Authentication required."));
        }
        try {
            String username = authentication.getName();
            return ResponseEntity.ok(authService.changePassword(username, currentPassword, newPassword));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
        }
    }

    @GetMapping("/me/credentials")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getMyCredentials(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentication required."));
        }
        try {
            return ResponseEntity.ok(authService.getOwnCredentials(authentication.getName()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", ex.getMessage()));
        }
    }

    @DeleteMapping("/user/{username}")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<?> deleteUser(@PathVariable String username, Authentication authentication) {
        if (authentication != null && authentication.getName() != null
                && authentication.getName().trim().equalsIgnoreCase(username != null ? username.trim() : "")) {
            return ResponseEntity.badRequest().body(Map.of("message", "You cannot delete your own active admin account."));
        }
        boolean deleted = authService.deleteUserByUsername(username);
        if (!deleted) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().build();
    }
}
