package com.petlifecycle.reservation;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** 예약 API의 입력 오류·충돌 이유를 화면에 보여 줄 수 있게 {"message": "..."}로 돌려준다. */
@RestControllerAdvice(basePackageClasses = ReservationErrors.class)
class ReservationErrors {

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var status = exception.getStatusCode();
        var reason = status == HttpStatus.BAD_REQUEST || status == HttpStatus.CONFLICT || status == HttpStatus.NOT_FOUND
                ? exception.getReason() : null;
        return ResponseEntity.status(status).body(Map.of("message", reason == null ? "" : reason));
    }
}
