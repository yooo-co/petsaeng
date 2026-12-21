package com.petlifecycle.place;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 운영 정보 입력값. 운영자 화면(나중에는 가입 업체)에서 보낸다.
 *
 * @param hours 문을 여는 요일만 보낸다. 24시간 운영이면 비워도 된다.
 * @param holidayMode 공휴일 운영: open(평소대로), closed(휴진), hours(holidayOpens~holidayCloses만). 없으면 open
 */
record PlaceInfoInput(boolean open24Hours, boolean nightCare, boolean emergency, String note,
        List<PlaceInfo.Hours> hours, LocalDate verifiedOn, String holidayMode, java.time.LocalTime holidayOpens,
        java.time.LocalTime holidayCloses) {

    /** 공휴일은 평소대로 */
    PlaceInfoInput(boolean open24Hours, boolean nightCare, boolean emergency, String note,
            List<PlaceInfo.Hours> hours, LocalDate verifiedOn) {
        this(open24Hours, nightCare, emergency, note, hours, verifiedOn, "open", null, null);
    }

    /** 잘못된 값이면 400. 메모는 앞뒤 공백을 지운다. */
    PlaceInfoInput validated(LocalDate today) {
        if (verifiedOn == null || verifiedOn.isAfter(today) || verifiedOn.isBefore(today.minusYears(5))) {
            throw invalid("확인일이 올바르지 않아요.");
        }
        var cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (cleanNote != null && cleanNote.length() > 500) throw invalid("메모는 500자까지 쓸 수 있어요.");
        var days = hours == null ? List.<PlaceInfo.Hours>of() : hours;
        if (open24Hours && !days.isEmpty()) throw invalid("24시간 운영이면 요일별 시간은 비워 주세요.");
        var seen = new HashSet<Integer>();
        for (var day : days) {
            if (day == null || day.day() < 1 || day.day() > 7 || !seen.add(day.day())) {
                throw invalid("요일이 올바르지 않아요.");
            }
            var name = PlaceInfo.dayName(day.day()) + "요일";
            if (day.opens() == null || day.closes() == null) throw invalid(name + " 여는 시간과 닫는 시간을 넣어 주세요.");
            if (day.opens().equals(day.closes())) throw invalid(name + " 여는 시간과 닫는 시간이 같아요.");
            if ((day.breakStarts() == null) != (day.breakEnds() == null)) {
                throw invalid(name + " 휴게시간은 시작과 끝을 함께 넣어 주세요.");
            }
            if (day.breakStarts() != null) {
                var inside = day.overnight()
                        ? !day.breakStarts().isBefore(day.opens()) || day.breakEnds().isBefore(day.closes())
                        : !day.breakStarts().isBefore(day.opens()) && !day.breakEnds().isAfter(day.closes());
                if (!day.breakStarts().isBefore(day.breakEnds()) || !inside) {
                    throw invalid(name + " 휴게시간이 운영시간 밖에 있어요.");
                }
            }
        }
        if (!open24Hours && days.isEmpty()) throw invalid("운영하는 요일을 하나 이상 넣어 주세요.");
        var sorted = days.stream().sorted((a, b) -> Integer.compare(a.day(), b.day())).toList();
        var mode = holidayMode == null ? "open" : holidayMode;
        if (!List.of("open", "closed", "hours").contains(mode)) throw invalid("공휴일 운영을 골라 주세요.");
        if ("hours".equals(mode)) {
            if (holidayOpens == null || holidayCloses == null) throw invalid("공휴일 여는 시간과 닫는 시간을 넣어 주세요.");
            if (holidayOpens.equals(holidayCloses)) throw invalid("공휴일 여는 시간과 닫는 시간이 같아요.");
            return new PlaceInfoInput(open24Hours, nightCare, emergency, cleanNote, sorted, verifiedOn, mode,
                    holidayOpens, holidayCloses);
        }
        return new PlaceInfoInput(open24Hours, nightCare, emergency, cleanNote, sorted, verifiedOn, mode, null, null);
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
