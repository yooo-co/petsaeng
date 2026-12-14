package com.petlifecycle.pet;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class Inputs {

    private Inputs() {}

    static String required(String value, int maxLength) {
        if (value == null || value.isBlank() || value.strip().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value.strip();
    }

    static String registrationNumber(String value) {
        var number = value == null ? "" : value.replaceAll("[\\s-]", "");
        if (!number.matches("[0-9]{15}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return number;
    }
}
