package com.petlifecycle.operator;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.place.OperatorPlaceController;

/**
 * 운영자 API의 입력·권한 오류는 이유를 화면에 보여 줄 수 있게 {"message": "..."}로 돌려준다.
 * 운영자 계정(operator 패키지)과 업체 운영 정보(OperatorPlaceController)에 적용한다.
 */
@RestControllerAdvice(basePackageClasses = OperatorErrors.class, assignableTypes = OperatorPlaceController.class)
class OperatorErrors {

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var status = exception.getStatusCode();
        var reason = status == HttpStatus.BAD_REQUEST || status == HttpStatus.CONFLICT || status == HttpStatus.FORBIDDEN
                ? exception.getReason() : null;
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", reason == null ? "" : reason));
    }
}
