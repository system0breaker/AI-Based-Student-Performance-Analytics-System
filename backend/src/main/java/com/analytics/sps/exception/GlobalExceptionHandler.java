package com.analytics.sps.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns exceptions into JSON the frontend can show. Every error body has an
 * "error" field with a message meant for a human; api.js puts it in a toast.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalidBody(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(f -> fields.put(f.getField(), f.getDefaultMessage()));
        e.getBindingResult().getGlobalErrors().forEach(g -> fields.put(g.getObjectName(), g.getDefaultMessage()));
        String summary = fields.values().stream().findFirst().orElse("Invalid request");
        return error(HttpStatus.BAD_REQUEST, summary, "fieldErrors", fields);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class
    })
    ResponseEntity<Map<String, Object>> badRequest(Exception e) {
        String message;
        if (e instanceof HttpMessageNotReadableException) {
            message = "Request body is missing or isn't valid JSON";
        } else if (e instanceof MethodArgumentTypeMismatchException mismatch) {
            message = "'" + mismatch.getValue() + "' isn't a valid value for " + mismatch.getName();
        } else {
            message = e.getMessage();
        }
        return error(HttpStatus.BAD_REQUEST, message, null, null);
    }

    @ExceptionHandler(BadRequestException.class)
    ResponseEntity<Map<String, Object>> rejected(BadRequestException e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage(), null, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, Object>> forbidden(AccessDeniedException e) {
        return error(HttpStatus.FORBIDDEN, "You don't have access to this", null, null);
    }

    @ExceptionHandler({ResourceNotFoundException.class, NoResourceFoundException.class})
    ResponseEntity<Map<String, Object>> notFound(Exception e) {
        String message = e instanceof NoResourceFoundException ? "Not found" : e.getMessage();
        return error(HttpStatus.NOT_FOUND, message, null, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, Object>> wrongMethod(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, e.getMessage(), null, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, Object>> tooLarge(MaxUploadSizeExceededException e) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "File is too large - the limit is 5 MB", null, null);
    }

    @ExceptionHandler(CsvValidationException.class)
    ResponseEntity<Map<String, Object>> badCsv(CsvValidationException e) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage(), "errors", e.getErrors());
    }

    // Anything we didn't plan for. The details go to the log, not to the
    // browser - stack traces in responses leak far more than they help.
    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> unexpected(Exception e) {
        log.error("Unhandled error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side. Please try again.", null, null);
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message,
                                                             String detailsKey, Object details) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("error", message);
        if (detailsKey != null) {
            body.put(detailsKey, details);
        }
        return ResponseEntity.status(status).body(body);
    }
}
