package com.resolveai.incident.api;

import com.resolveai.identity.service.UserNotFoundException;
import com.resolveai.incident.detection.IncidentQueries;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(assignableTypes = IncidentController.class)
public class IncidentErrors {
    private ResponseEntity<Map<String, String>> error(int status, String code) {
        return ResponseEntity.status(status).body(Map.of("error", code));
    }

    @ExceptionHandler(IncidentController.InvalidInput.class)
    ResponseEntity<?> input() { return error(400, "INVALID_REQUEST"); }

    @ExceptionHandler({AccessDeniedException.class, UserNotFoundException.class})
    ResponseEntity<?> denied() { return error(403, "FORBIDDEN"); }

    @ExceptionHandler(IncidentQueries.NotVisible.class)
    ResponseEntity<?> hidden() { return error(404, "INCIDENT_NOT_FOUND"); }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<?> unavailable() { return error(500, "INCIDENT_READ_FAILED"); }
}
