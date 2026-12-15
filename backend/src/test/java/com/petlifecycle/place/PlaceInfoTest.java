package com.petlifecycle.place;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 지금 영업 중 계산과 입력값 검사. 2026-12-14는 월요일이다. */
class PlaceInfoTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);

    private static PlaceInfo.Hours hours(int day, String opens, String closes) {
        return new PlaceInfo.Hours(day, LocalTime.parse(opens), LocalTime.parse(closes), null, null);
    }

    private static boolean openAt(List<PlaceInfo.Hours> hours, LocalDate date, String time) {
        return PlaceInfo.isOpen(false, hours, LocalDateTime.of(date, LocalTime.parse(time)));
    }

    @Test
    void opensAndClosesOnTheHour() {
        var weekday = List.of(hours(1, "09:00", "19:00"));
        assertFalse(openAt(weekday, MONDAY, "08:59"));
        assertTrue(openAt(weekday, MONDAY, "09:00"));
        assertTrue(openAt(weekday, MONDAY, "18:59"));
        assertFalse(openAt(weekday, MONDAY, "19:00"));
        assertFalse(openAt(weekday, MONDAY.plusDays(1), "12:00"), "화요일은 시간이 없어서 휴무");
    }

    @Test
    void closesDuringTheBreak() {
        var lunch = List.of(new PlaceInfo.Hours(1, LocalTime.of(9, 0), LocalTime.of(19, 0),
                LocalTime.of(13, 0), LocalTime.of(14, 0)));
        assertTrue(openAt(lunch, MONDAY, "12:59"));
        assertFalse(openAt(lunch, MONDAY, "13:30"));
        assertTrue(openAt(lunch, MONDAY, "14:00"));
    }

    @Test
    void staysOpenPastMidnight() {
        var night = List.of(hours(1, "18:00", "02:00"));
        assertTrue(openAt(night, MONDAY, "23:30"));
        assertTrue(openAt(night, MONDAY.plusDays(1), "01:30"), "월요일 밤 영업이 화요일 새벽까지 이어진다");
        assertFalse(openAt(night, MONDAY.plusDays(1), "02:00"));
        assertFalse(openAt(night, MONDAY, "01:30"), "월요일 새벽은 일요일 영업이 없어서 닫혀 있다");
        var sundayNight = List.of(hours(7, "20:00", "03:00"));
        assertTrue(openAt(sundayNight, MONDAY, "02:00"), "일요일 밤 영업이 월요일 새벽까지 이어진다");
    }

    @Test
    void alwaysOpenAllDay() {
        assertTrue(PlaceInfo.isOpen(true, List.of(), LocalDateTime.of(MONDAY, LocalTime.of(3, 0))));
    }

    @Test
    void rejectsInvalidInput() {
        var ok = new PlaceInfoInput(false, false, true, "  공휴일 휴진  ", List.of(hours(2, "09:00", "18:00"),
                hours(1, "09:00", "18:00")), MONDAY);
        var cleaned = ok.validated(MONDAY);
        assertEquals("공휴일 휴진", cleaned.note());
        assertEquals(List.of(1, 2), cleaned.hours().stream().map(PlaceInfo.Hours::day).toList());

        assertThrows(ResponseStatusException.class, () -> new PlaceInfoInput(false, false, false, null,
                List.of(), MONDAY).validated(MONDAY), "운영 요일이 없다");
        assertThrows(ResponseStatusException.class, () -> new PlaceInfoInput(true, false, false, null,
                List.of(hours(1, "09:00", "18:00")), MONDAY).validated(MONDAY), "24시간인데 요일별 시간이 있다");
        assertThrows(ResponseStatusException.class, () -> new PlaceInfoInput(false, false, false, null,
                List.of(hours(1, "09:00", "18:00"), hours(1, "10:00", "18:00")), MONDAY).validated(MONDAY),
                "같은 요일이 두 번");
        assertThrows(ResponseStatusException.class, () -> new PlaceInfoInput(false, false, false, null,
                List.of(new PlaceInfo.Hours(1, LocalTime.of(9, 0), LocalTime.of(18, 0), LocalTime.of(19, 0),
                        LocalTime.of(20, 0))), MONDAY).validated(MONDAY), "휴게시간이 운영시간 밖");
        assertThrows(ResponseStatusException.class, () -> new PlaceInfoInput(true, false, false, null,
                List.of(), MONDAY.plusDays(1)).validated(MONDAY), "확인일이 미래");
    }
}
