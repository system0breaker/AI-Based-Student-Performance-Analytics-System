package com.analytics.sps.dto;

/**
 * One reason behind a risk score. Positive contribution pushes towards
 * "at risk", negative pushes away. For model predictions it's
 * coefficient x scaled feature value; for fallback predictions it's +1 for
 * each rule that fired.
 */
public record RiskFactor(String feature, double contribution) {
}
