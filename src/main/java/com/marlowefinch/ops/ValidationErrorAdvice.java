package com.marlowefinch.ops;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps invalid query parameters to {@code 400 Bad Request} with {@code {"errors": [...]}}. */
@RestControllerAdvice
public class ValidationErrorAdvice {

    @ExceptionHandler(RequestValidator.InvalidRequestException.class)
    public ResponseEntity<Map<String, List<String>>> invalidRequest(RequestValidator.InvalidRequestException ex) {
        return ResponseEntity.badRequest().body(Map.of("errors", ex.errors()));
    }
}
