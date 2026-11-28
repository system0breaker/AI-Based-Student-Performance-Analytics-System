package com.analytics.sps.controller;

import com.analytics.sps.dto.DashboardStatsDto;
import com.analytics.sps.service.AnalyticsService;
import com.analytics.sps.service.PredictionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final PredictionService predictionService;

    public AnalyticsController(AnalyticsService analyticsService, PredictionService predictionService) {
        this.analyticsService = analyticsService;
        this.predictionService = predictionService;
    }

    @GetMapping("/dashboard")
    public DashboardStatsDto dashboard() {
        return analyticsService.dashboard();
    }

    /** {"status": "UP" | "DEGRADED" | "DOWN", "model_loaded": bool}. Always 200. */
    @GetMapping("/ml-health")
    public Map<String, Object> mlHealth() {
        return predictionService.mlHealth();
    }
}
