package com.analytics.sps.controller;

import com.analytics.sps.dto.PredictionRequestDto;
import com.analytics.sps.dto.PredictionResponseDto;
import com.analytics.sps.service.PredictionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** FACULTY / ADMIN only - enforced in SecurityConfig. */
@RestController
@RequestMapping("/api/predictions")
public class PredictionController {

    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    /**
     * Returns 200 even when the ML service is down - those students are scored
     * with the fallback rules, and each result says which source it came from.
     */
    @PostMapping("/run")
    public PredictionResponseDto run(@Valid @RequestBody PredictionRequestDto request) {
        return predictionService.run(request);
    }
}
