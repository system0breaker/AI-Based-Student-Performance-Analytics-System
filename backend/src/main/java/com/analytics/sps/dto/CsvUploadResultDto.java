package com.analytics.sps.dto;

import java.util.List;

public record CsvUploadResultDto(
        int rowsProcessed,
        int rowsInserted,
        int rowsUpdated,
        int rowsFailed,
        List<RowError> errors) {

    /** rowNumber is the line number in the file as a spreadsheet would show it (header = 1). */
    public record RowError(long rowNumber, String reason) {
    }
}
