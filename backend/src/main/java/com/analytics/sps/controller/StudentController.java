package com.analytics.sps.controller;

import com.analytics.sps.dto.PageDto;
import com.analytics.sps.dto.StudentDetailDto;
import com.analytics.sps.dto.StudentDetailDto.PredictionRow;
import com.analytics.sps.dto.StudentDto;
import com.analytics.sps.dto.WhatIfDto;
import com.analytics.sps.repository.UserRepository;
import com.analytics.sps.service.PredictionService;
import com.analytics.sps.service.StudentService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/students")
public class StudentController {

    private static final int MAX_PAGE_SIZE = 200;

    private final StudentService studentService;
    private final PredictionService predictionService;
    private final UserRepository userRepository;

    public StudentController(StudentService studentService, PredictionService predictionService,
                             UserRepository userRepository) {
        this.studentService = studentService;
        this.predictionService = predictionService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public PageDto<StudentDto> list(@RequestParam(required = false) Integer semester,
                                    @RequestParam(required = false) String branch,
                                    @RequestParam(required = false) String riskLevel,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    Authentication auth) {
        page = Math.max(page, 0);
        size = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        // Students only ever see themselves.
        if (isStudent(auth)) {
            List<StudentDto> own = ownStudentId(auth)
                    .map(id -> List.of(studentService.detail(id).student()))
                    .orElse(List.of());
            return PageDto.of(own, 0, size);
        }
        return studentService.list(semester, branch, riskLevel, page, size);
    }

    @GetMapping("/{id}")
    public StudentDetailDto detail(@PathVariable Long id, Authentication auth) {
        checkCanSee(id, auth);
        return studentService.detail(id);
    }

    @GetMapping("/{id}/prediction-history")
    public List<PredictionRow> predictionHistory(@PathVariable Long id, Authentication auth) {
        checkCanSee(id, auth);
        return studentService.predictionHistory(id);
    }

    /** Not saved anywhere - see PredictionService.whatIf. */
    @PostMapping("/{id}/what-if")
    public WhatIfDto.Result whatIf(@PathVariable Long id, @RequestBody WhatIfDto.Request request, Authentication auth) {
        checkCanSee(id, auth);
        return predictionService.whatIf(id, request.changes());
    }

    private void checkCanSee(Long studentId, Authentication auth) {
        if (isStudent(auth) && !ownStudentId(auth).map(studentId::equals).orElse(false)) {
            throw new AccessDeniedException("Students can only view their own record");
        }
    }

    private static boolean isStudent(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"));
    }

    private Optional<Long> ownStudentId(Authentication auth) {
        return userRepository.findByEmail(auth.getName())
                .flatMap(user -> studentService.studentIdForUser(user.getId()));
    }
}
