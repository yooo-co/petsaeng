package com.petlifecycle.place;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 대한민국 공휴일 조회(업체 진료 일정 달력에 표시한다). */
@RestController
class HolidayController {

    private final Holidays holidays;

    HolidayController(Holidays holidays) {
        this.holidays = holidays;
    }

    record Holiday(LocalDate date, String name) {}

    /** from~to(둘 다 포함, 최대 62일) 사이의 공휴일, 날짜순 */
    @GetMapping("/api/holidays")
    List<Holiday> between(@RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(62))) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "기간을 확인해 주세요.");
        }
        return holidays.between(from, to).entrySet().stream().map(entry -> new Holiday(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(Holiday::date)).toList();
    }
}
