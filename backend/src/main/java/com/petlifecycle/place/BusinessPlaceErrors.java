package com.petlifecycle.place;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** 업체 홈에서 운영 정보를 잘못 넣었을 때 이유(예: "월요일 휴게시간이 운영시간 밖에 있어요.")를 {"message": "..."}로 돌려준다. */
@RestControllerAdvice(assignableTypes = BusinessPlaceController.class)
class BusinessPlaceErrors {

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var reason = exception.getStatusCode() == HttpStatus.BAD_REQUEST ? exception.getReason() : null;
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", reason == null ? "" : reason));
    }
}
