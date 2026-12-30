package com.petlifecycle.common;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

/** API 오류를 화면이 읽는 {"message": "..."}로 바꾼다. */
public final class ErrorMessages {

    private ErrorMessages() {}

    /** @param shown 이유를 화면에 알려도 되는 상태. 나머지는 message를 비워 보낸다 */
    public static ResponseEntity<Map<String, String>> of(ResponseStatusException exception, HttpStatus... shown) {
        var status = exception.getStatusCode();
        var reason = List.of(shown).contains(status) ? exception.getReason() : null;
        return ResponseEntity.status(status).body(Map.of("message", reason == null ? "" : reason));
    }
}
