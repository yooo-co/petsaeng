package com.petlifecycle.operator;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** 운영자 API의 입력 오류는 이유를 화면에 보여 줄 수 있게 {"message": "..."}로 돌려준다. */
@RestControllerAdvice(basePackageClasses = OperatorErrors.class)
class OperatorErrors {

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var reason = exception.getStatusCode() == HttpStatus.BAD_REQUEST || exception.getStatusCode() == HttpStatus.CONFLICT
                ? exception.getReason() : null;
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", reason == null ? "" : reason));
    }
}
