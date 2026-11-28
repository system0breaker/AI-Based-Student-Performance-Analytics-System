package com.analytics.sps.service;

import com.analytics.sps.dto.RiskFactor;
import com.analytics.sps.entity.Prediction.RiskLevel;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;

/**
 * Simple rules used only when the ML service can't be reached, so faculty
 * still get a usable risk list instead of an error page.
 *
 *   HIGH   attendance < 75%  or  average internal < 40%  or  2+ backlogs
 *   MEDIUM attendance < 85%  or  average internal < 55%  or  1 backlog
 *   LOW    otherwise
 *
 * The "probability" is a coarse stand-in (0.80 / 0.50 / 0.20) so the column
 * is never empty. The source column on the prediction says FALLBACK, so
 * nobody mistakes it for a model score.
 */
@Service
public class FallbackRiskService {

    public record Result(RiskLevel riskLevel, BigDecimal probability, List<RiskFactor> topFactors) {
    }

    // Indexes into the feature vector - see FeatureBuilderService.FEATURE_ORDER.
    private static final int ATTENDANCE = 0;
    private static final int INTERNAL1 = 1;
    private static final int INTERNAL2 = 2;
    private static final int INTERNAL3 = 3;
    private static final int BACKLOGS = 7;

    public Result assess(double[] features) {
        double attendance = features[ATTENDANCE];
        double internalPercent = averageInternalPercent(features);
        int backlogs = (int) features[BACKLOGS];

        List<RiskFactor> high = new ArrayList<>();
        if (attendance < 75) high.add(fired("attendance_percent"));
        if (internalPercent < 40) high.add(fired("internal_avg"));
        if (backlogs >= 2) high.add(fired("backlogs"));
        if (!high.isEmpty()) {
            return new Result(RiskLevel.HIGH, new BigDecimal("0.8000"), high);
        }

        List<RiskFactor> medium = new ArrayList<>();
        if (attendance < 85) medium.add(fired("attendance_percent"));
        if (internalPercent < 55) medium.add(fired("internal_avg"));
        if (backlogs == 1) medium.add(fired("backlogs"));
        if (!medium.isEmpty()) {
            return new Result(RiskLevel.MEDIUM, new BigDecimal("0.5000"), medium);
        }

        return new Result(RiskLevel.LOW, new BigDecimal("0.2000"), List.of());
    }

    /**
     * Average of the internals held so far, as a percentage of 20.
     *
     * An internal average of exactly 0 is how the feature vector says "not
     * held yet", so those are left out. Otherwise a student scoring 16/20 in
     * the two internals held so far would be averaged with a phantom zero and
     * come out at 53%. If no internal has been held at all, there's nothing to
     * judge, so this rule can't fire.
     */
    static double averageInternalPercent(double[] features) {
        return DoubleStream.of(features[INTERNAL1], features[INTERNAL2], features[INTERNAL3])
                .filter(v -> v > 0)
                .map(v -> v / 20 * 100)
                .average()
                .orElse(100);
    }

    private static RiskFactor fired(String feature) {
        return new RiskFactor(feature, 1.0);
    }
}
