package com.analytics.sps.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.List;

/** Either {"semester": 5} or {"studentIds": [1, 2, 3]}. */
public record PredictionRequestDto(
        @Min(1) @Max(8) Integer semester,
        List<Long> studentIds) {

    @AssertTrue(message = "send either a semester or a non-empty list of studentIds")
    public boolean isTargetGiven() {
        return semester != null || (studentIds != null && !studentIds.isEmpty());
    }
}
