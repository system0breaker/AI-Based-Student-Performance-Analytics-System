package com.analytics.sps.exception;

import com.analytics.sps.dto.CsvUploadResultDto.RowError;

import java.util.List;

/**
 * The uploaded file can't be imported at all - empty, unreadable, or missing
 * required columns. Problems with individual rows don't use this; they're
 * reported in the upload result while the good rows still go in.
 */
public class CsvValidationException extends RuntimeException {

    private final List<RowError> errors;

    public CsvValidationException(String message, List<RowError> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public List<RowError> getErrors() {
        return errors;
    }
}
