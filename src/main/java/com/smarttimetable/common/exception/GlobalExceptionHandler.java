package com.smarttimetable.common.exception;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.util.Locale;
import java.util.Map;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        String causeMsg = ex.getMostSpecificCause() != null && ex.getMostSpecificCause().getMessage() != null
                ? ex.getMostSpecificCause().getMessage().toLowerCase(Locale.ROOT)
                : "";
        String msg;
        if (causeMsg.contains("unique") || causeMsg.contains("duplicate") || causeMsg.contains("primary key")) {
            msg = "A record with this unique identifier already exists.";
        } else if (causeMsg.contains("null not allowed") || causeMsg.contains("not-null") || causeMsg.contains("cannot be null")) {
            msg = "A required field is missing or null.";
        } else {
            msg = "Cannot complete this operation because this record is referenced by other data (e.g., timetable entries, students, or availability).";
        }
        return ResponseEntity.badRequest().body(Map.of("error", msg, "message", msg));
    }
}
