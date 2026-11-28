package com.analytics.sps.controller;

import com.analytics.sps.entity.User;
import com.analytics.sps.repository.UserRepository;
import com.analytics.sps.service.StudentService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** studentId is only set for STUDENT logins, so their pages know which record is theirs. */
    public record Me(Long id, String email, String fullName, String role, Long studentId) {
    }

    private final UserRepository userRepository;
    private final StudentService studentService;

    public AuthController(UserRepository userRepository, StudentService studentService) {
        this.userRepository = userRepository;
        this.studentService = studentService;
    }

    @PostMapping("/me")
    public Me me(Authentication auth) {
        // Security only lets authenticated requests through, so the user exists.
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        Long studentId = studentService.studentIdForUser(user.getId()).orElse(null);
        return new Me(user.getId(), user.getEmail(), user.getFullName(), user.getRole().name(), studentId);
    }
}
