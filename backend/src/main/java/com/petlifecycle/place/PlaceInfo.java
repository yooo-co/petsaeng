package com.petlifecycle.place;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 업체 운영 정보(운영시간·24시간·야간·응급 진료). 공공데이터에는 없어서 사람이 확인해 넣는다.
 *
 * @param hours 문을 여는 요일만 있다. 없는 요일은 휴무.
 * @param source operator(운영자 확인) 또는 business(업체 직접 입력)
 * @param verifiedOn 마지막으로 확인한 날. 응급 정보는 틀리면 위험해서 화면에 꼭 보여 준다.
 * @param openNow 지금(한국 시간) 영업 중인지. 공휴일은 알 수 없어서 요일 기준이다.
 */
public record PlaceInfo(boolean open24Hours, boolean nightCare, boolean emergency, String note, List<Hours> hours,
        String source, LocalDate verifiedOn, boolean openNow) {

    /**
     * 하루 운영시간. closes가 opens보다 이르거나 같으면 자정을 넘겨 다음 날 그 시각에 닫는다.
     *
     * @param day ISO 요일(월=1 … 일=7)
     */
    public record Hours(int day, LocalTime opens, LocalTime closes, LocalTime breakStarts, LocalTime breakEnds) {

        boolean overnight() {
            return !closes.isAfter(opens);
        }
    }

    /** now에 영업 중인지. 전날 밤부터 자정을 넘겨 이어지는 영업도 본다. */
    public static boolean isOpen(boolean open24Hours, List<Hours> hours, LocalDateTime now) {
        if (open24Hours) return true;
        var today = now.getDayOfWeek().getValue();
        var yesterday = now.getDayOfWeek().minus(1).getValue();
        var time = now.toLocalTime();
        for (var day : hours) {
            if (day.day() == today && openAt(day, time, false)) return true;
            if (day.day() == yesterday && day.overnight() && openAt(day, time, true)) return true;
        }
        return false;
    }

    /** afterMidnight: 전날 시작한 영업의 자정 이후 부분을 보는지 */
    private static boolean openAt(Hours day, LocalTime time, boolean afterMidnight) {
        boolean inside;
        if (afterMidnight) {
            inside = time.isBefore(day.closes());
        } else if (day.overnight()) {
            inside = !time.isBefore(day.opens());
        } else {
            inside = !time.isBefore(day.opens()) && time.isBefore(day.closes());
        }
        if (!inside || day.breakStarts() == null) return inside;
        var onBreak = !time.isBefore(day.breakStarts()) && time.isBefore(day.breakEnds());
        return !onBreak;
    }

    static String dayName(int day) {
        return switch (DayOfWeek.of(day)) {
            case MONDAY -> "월";
            case TUESDAY -> "화";
            case WEDNESDAY -> "수";
            case THURSDAY -> "목";
            case FRIDAY -> "금";
            case SATURDAY -> "토";
            case SUNDAY -> "일";
        };
    }
}
