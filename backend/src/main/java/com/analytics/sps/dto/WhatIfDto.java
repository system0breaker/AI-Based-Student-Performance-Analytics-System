package com.analytics.sps.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * "What if this student's attendance went up to 85%?" - the request names the
 * features to change, the response is the risk the model gives for that
 * imagined student. Nothing is saved.
 */
public final class WhatIfDto {

    private WhatIfDto() {
    }

    /** Keys are feature names from FeatureBuilderService.FEATURE_ORDER. Empty = current values. */
    public record Request(Map<String, Double> changes) {
    }

    /** features echoes the full vector that was scored, so the UI can show the starting values. */
    public record Result(
            String riskLevel,
            BigDecimal probability,
            List<RiskFactor> topFactors,
            String source,
            Map<String, Double> features) {
    }
}
