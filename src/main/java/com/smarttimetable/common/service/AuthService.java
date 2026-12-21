package com.smarttimetable.common.service;

import com.smarttimetable.common.dto.LoginRequest;
import com.smarttimetable.common.dto.LoginResponse;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.common.security.JwtUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Locale;

@Service
public class AuthService {

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private JwtUtil jwtUtil;

    @jakarta.annotation.PostConstruct
    public void restoreTestUsers() {
        boolean hasSeededTeachers = teacherRepository != null && teacherRepository.count() > 0;
        String[] tests = {
            "shiva25012007", "studenta", "studentb", "studentc", "studentd", "25cs315", "25cs316"
        };
        for(String t : tests) {
            if(userRepository.findByUsername(t).isEmpty()
                    && userRepository.findAllByUsernameIgnoreCase(t).isEmpty()) {
                com.smarttimetable.common.entity.User u = new com.smarttimetable.common.entity.User();
                u.setUsername(t);
                u.setEmail(t + "@example.com");
                u.setPassword(passwordEncoder.encode("password123"));
                u.setRawPassword("password123");
                if (t.equals("shiva25012007")) {
                    u.setRole(com.smarttimetable.common.entity.Role.ROLE_ADMIN);
                } else {
                    u.setRole(com.smarttimetable.common.entity.Role.ROLE_STUDENT);
                }
                u.setActive(true);
                userRepository.save(u);
            }
        }
        if (!hasSeededTeachers && userRepository.findByUsername("smithp012345").isEmpty()
                && userRepository.findAllByUsernameIgnoreCase("smithp012345").isEmpty()) {
            com.smarttimetable.common.entity.User u = new com.smarttimetable.common.entity.User();
            u.setUsername("smithp012345");
            u.setEmail("smithp012345@example.com");
            u.setPassword(passwordEncoder.encode("password123"));
            u.setRawPassword("password123");
            u.setRole(com.smarttimetable.common.entity.Role.ROLE_FACULTY);
            u.setActive(true);
            userRepository.save(u);
        }
    }

    @Autowired
    private UserDetailsService userDetailsService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired(required = false)
    private com.smarttimetable.faculty.service.TeacherService teacherService;

    @Autowired(required = false)
    private com.smarttimetable.student.service.StudentService studentService;

    @Autowired(required = false)
    private com.smarttimetable.student.repository.EmailSubscriptionRepository emailSubscriptionRepository;

    @Autowired(required = false)
    private com.smarttimetable.student.repository.EmailNotificationLogRepository emailNotificationLogRepository;

    private User findUserByUsernameFlexible(String rawUsername) {
        String lookup = rawUsername != null ? rawUsername.trim() : "";
        if (lookup.isEmpty()) return null;
        return userRepository.findByUsername(lookup)
                .orElseGet(() -> userRepository.findAllByUsernameIgnoreCase(lookup).stream().findFirst().orElse(null));
    }

    public LoginResponse login(LoginRequest loginRequest) {
        if (loginRequest == null || loginRequest.getUsername() == null || loginRequest.getPassword() == null) {
            throw new org.springframework.security.authentication.BadCredentialsException("Invalid username or password.");
        }
        User user = findUserByUsernameFlexible(loginRequest.getUsername());
        if (user == null) {
            throw new org.springframework.security.authentication.BadCredentialsException("Invalid username or password.");
        }

        org.springframework.security.core.Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(user.getUsername(), loginRequest.getPassword())
        );

        UserDetails userDetails = (auth != null && auth.getPrincipal() instanceof UserDetails principal)
                ? principal
                : userDetailsService.loadUserByUsername(user.getUsername());

        String token = jwtUtil.generateToken(userDetails, user.getRole().name());

        String name = user.getUsername();
        if ("ROLE_FACULTY".equals(user.getRole().name())) {
            Optional<Teacher> t = teacherRepository.findByUserId(user.getId());
            if (t.isPresent()) name = t.get().getName();
        } else if ("ROLE_STUDENT".equals(user.getRole().name())) {
            Optional<Student> s = studentRepository.findByUserId(user.getId());
            if (s.isPresent()) name = s.get().getName();
        } else {
            name = "System Administrator";
        }

        return new LoginResponse(token, user.getUsername(), user.getRole().name(), user.getEmail(), user.getId(), name);
    }

    public Map<String, Object> resetPassword(String username, String email, String newPassword) {
        User user = findUserByUsernameFlexible(username);
        if (user == null) {
            throw new IllegalArgumentException("Account details do not match.");
        }
        if (user.getRole() != com.smarttimetable.common.entity.Role.ROLE_ADMIN) {
            throw new IllegalArgumentException("Students and faculty must verify their registered mobile number.");
        }

        if (email == null || user.getEmail() == null || !user.getEmail().equalsIgnoreCase(email.trim())) {
            throw new IllegalArgumentException("Account details do not match.");
        }

        validateRecoveryPassword(newPassword);
        String trimmedNew = newPassword.trim();
        user.setPassword(passwordEncoder.encode(trimmedNew));
        user.setRawPassword(trimmedNew);
        userRepository.save(user);

        return passwordResetResponse(user);
    }

    public Map<String, Object> verifyRecovery(String username, String accountType, String mobile, String email) {
        User user = findUserByUsernameFlexible(username);
        if (user == null || accountType == null) {
            throw new IllegalArgumentException("Account details do not match.");
        }

        String normalizedType = accountType.trim().toUpperCase(Locale.ROOT);
        if ("ADMIN".equals(normalizedType)) {
            if (user.getRole() != com.smarttimetable.common.entity.Role.ROLE_ADMIN
                    || email == null || user.getEmail() == null
                    || !user.getEmail().equalsIgnoreCase(email.trim())) {
                throw new IllegalArgumentException("Account details do not match.");
            }
            return Map.of("status", "SUCCESS", "message", "Account verified. You can set a new password.");
        }

        boolean studentAccount = "STUDENT".equals(normalizedType)
                && user.getRole() == com.smarttimetable.common.entity.Role.ROLE_STUDENT;
        boolean facultyAccount = ("FACULTY".equals(normalizedType) || "CLASS_ADVISOR".equals(normalizedType))
                && user.getRole() == com.smarttimetable.common.entity.Role.ROLE_FACULTY;
        if (!studentAccount && !facultyAccount) {
            throw new IllegalArgumentException("Account details do not match.");
        }

        String enteredPhone = normalizeRecoveryPhone(mobile);
        boolean phoneMatches = false;
        if (studentAccount) {
            phoneMatches = studentRepository.findByUserId(user.getId())
                    .map(student -> phoneMatches(enteredPhone, student.getPhone()))
                    .orElse(false);
        } else {
            Optional<Teacher> teacher = teacherRepository.findByUserId(user.getId());
            if (teacher.isPresent()) {
                Teacher profile = teacher.get();
                boolean advisorTypeMatches = !"CLASS_ADVISOR".equals(normalizedType)
                        || (profile.getClassAdvisorFor() != null && !profile.getClassAdvisorFor().isBlank());
                phoneMatches = advisorTypeMatches
                        && (phoneMatches(enteredPhone, profile.getPhone1())
                        || phoneMatches(enteredPhone, profile.getPhone2()));
            }
        }

        if (!phoneMatches) {
            throw new IllegalArgumentException("The mobile number does not match this account's registered number.");
        }
        return Map.of("status", "SUCCESS", "message", "Mobile number verified. You can set a new password.");
    }

    public Map<String, Object> resetPasswordWithMobile(
            String username, String accountType, String mobile, String newPassword) {
        verifyRecovery(username, accountType, mobile, null);
        User user = findUserByUsernameFlexible(username);
        if (user == null) {
            throw new IllegalArgumentException("Account details do not match.");
        }
        validateRecoveryPassword(newPassword);
        String trimmedNew = newPassword.trim();
        user.setPassword(passwordEncoder.encode(trimmedNew));
        user.setRawPassword(trimmedNew);
        userRepository.save(user);
        return passwordResetResponse(user);
    }

    public Map<String, Object> getOwnCredentials(String username) {
        User user = findUserByUsernameFlexible(username);
        if (user == null) {
            throw new IllegalArgumentException("User account not found.");
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("username", user.getUsername());
        out.put("rawPassword", user.getRawPassword() != null ? user.getRawPassword() : "");
        out.put("role", user.getRole() != null ? user.getRole().name() : "");
        out.put("email", user.getEmail() != null ? user.getEmail() : "");
        return out;
    }

    private static void validateRecoveryPassword(String newPassword) {
        if (newPassword == null || newPassword.isBlank() || newPassword.trim().length() < 4) {
            throw new IllegalArgumentException("Password must contain at least 4 characters.");
        }
    }

    private static boolean phoneMatches(String enteredPhone, String registeredPhone) {
        if (enteredPhone.isEmpty() || registeredPhone == null) {
            return false;
        }
        String registeredDigits = registeredPhone.replaceAll("\\D", "");
        return registeredDigits.length() >= 10
                && enteredPhone.equals(registeredDigits.substring(registeredDigits.length() - 10));
    }

    private static String normalizeRecoveryPhone(String mobile) {
        String digits = mobile == null ? "" : mobile.replaceAll("\\D", "");
        return digits.length() >= 10 ? digits.substring(digits.length() - 10) : "";
    }

    private static Map<String, Object> passwordResetResponse(User user) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", "SUCCESS");
        response.put("message", "Password reset successfully for " + user.getUsername() + "! You can now log in with your new password.");
        return response;
    }
    public Map<String, Object> changePassword(String username, String currentPassword, String newPassword) {
        User user = findUserByUsernameFlexible(username);
        if (user == null) {
            throw new IllegalArgumentException("User not found.");
        }

        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect.");
        }

        if (newPassword == null || newPassword.isBlank() || newPassword.trim().length() < 4) {
            throw new IllegalArgumentException("New password must contain at least 4 non-blank characters.");
        }

        String trimmedNew = newPassword.trim();
        user.setPassword(passwordEncoder.encode(trimmedNew));
        user.setRawPassword(trimmedNew);
        userRepository.save(user);

        Map<String, Object> response = new HashMap<>();
        response.put("status", "SUCCESS");
        response.put("message", "Password changed successfully! Your account is now secured with the new password.");
        return response;
    }

    @org.springframework.transaction.annotation.Transactional
    public boolean deleteUserByUsername(String username) {
        User user = findUserByUsernameFlexible(username);
        if (user == null) {
            return false;
        }
        if (user.getId() != null) {
            if (emailNotificationLogRepository != null) {
                var logs = emailNotificationLogRepository.findByUserId(user.getId());
                if (logs != null && !logs.isEmpty()) {
                    emailNotificationLogRepository.deleteAll(logs);
                }
            }
            if (emailSubscriptionRepository != null) {
                emailSubscriptionRepository.findByUserId(user.getId()).ifPresent(emailSubscriptionRepository::delete);
            }
        }
        if (user.getRole() != null && "ROLE_STUDENT".equals(user.getRole().name())) {
            Optional<com.smarttimetable.student.entity.Student> stuOpt = studentRepository.findByUserId(user.getId());
            if (stuOpt.isPresent()) {
                if (studentService != null) {
                    studentService.deleteStudent(stuOpt.get().getId());
                    return true;
                }
                studentRepository.delete(stuOpt.get());
            }
        } else if (user.getRole() != null && "ROLE_FACULTY".equals(user.getRole().name())) {
            Optional<Teacher> teacherOpt = teacherRepository.findByUserId(user.getId());
            if (teacherOpt.isPresent()) {
                if (teacherService != null) {
                    teacherService.deleteTeacher(teacherOpt.get().getId());
                    return true;
                }
                teacherRepository.delete(teacherOpt.get());
            }
        }
        userRepository.delete(user);
        return true;
    }
}
