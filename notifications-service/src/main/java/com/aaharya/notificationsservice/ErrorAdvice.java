package com.aaharya.notificationsservice;

import com.aaharya.security.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;

@RestControllerAdvice
public class ErrorAdvice {
    @ExceptionHandler(ApiError.class)
    ResponseEntity<?> api(ApiError error, HttpServletRequest request) {
        return response(error.status(), error.error(), error.getMessage(), request);
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> validation(MethodArgumentNotValidException error, HttpServletRequest request) {
        var messages = error.getBindingResult().getFieldErrors().stream()
            .map(e -> e.getField() + " " + e.getDefaultMessage()).toList();
        return response(400, "Bad Request", messages, request);
    }
    private ResponseEntity<?> response(int status, String error, Object message, HttpServletRequest request) {
        var body = new LinkedHashMap<String,Object>();
        body.put("statusCode", status);
        body.put("timestamp", Instant.now().toString());
        body.put("path", request.getRequestURI() + (request.getQueryString() == null ? "" : "?" + request.getQueryString()));
        body.put("error", error);
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }
}
