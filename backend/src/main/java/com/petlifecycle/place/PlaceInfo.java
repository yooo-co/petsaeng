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
 * @param openNow 지금(한국 시간) 영업 중인지. 공휴일 운영(holidayMode)까지 반영한다.
 * @param holidayMode 공휴일 운영: open(평소대로), closed(휴진), hours(holidayOpens~holidayCloses만)
 * @param todayHoliday 오늘이 공휴일이면 그 이름(예: 기독탄신일). 아니면 null
 */
public record PlaceInfo(boolean open24Hours, boolean nightCare, boolean emergency, String note, List<Hours> hours,
        String source, LocalDate verifiedOn, boolean openNow, String holidayMode, LocalTime holidayOpens,
        LocalTime holidayCloses, String todayHoliday) {

    /** 공휴일 운영 규칙 */
    public record HolidayRule(String mode, LocalTime opens, LocalTime closes) {

        public static final HolidayRule USUAL = new HolidayRule("open", null, null);

        boolean usual() {
            return mode == null || "open".equals(mode);
        }

        Hours on(LocalDate date) {
            return new Hours(date.getDayOfWeek().getValue(), opens, closes, null, null);
        }
    }

    /**
     * now에 영업 중인지. 오늘(또는 자정을 넘겨 이어지는 어제)이 공휴일이면 그날은 공휴일 규칙을 따른다:
     * 휴진이면 그날 영업이 없고, 따로 정한 시간이면 요일 시간 대신 그 시간만 연다.
     */
    public static boolean isOpen(boolean open24Hours, List<Hours> hours, HolidayRule rule,
            java.util.function.Predicate<LocalDate> holiday, LocalDateTime now) {
        if (rule == null || rule.usual()) return isOpen(open24Hours, hours, now);
        var today = now.toLocalDate();
        var yesterday = today.minusDays(1);
        var todayOff = holiday.test(today);
        var yesterdayOff = holiday.test(yesterday);
        if (!todayOff && !yesterdayOff) return isOpen(open24Hours, hours, now);
        var special = "hours".equals(rule.mode()) && rule.opens() != null && rule.closes() != null;
        if (open24Hours) {
            if (!todayOff) return true;
            return special && isOpen(false, List.of(rule.on(today)), now);
        }
        var effective = new java.util.ArrayList<Hours>();
        for (var day : hours) {
            if (todayOff && day.day() == today.getDayOfWeek().getValue()) continue;
            if (yesterdayOff && day.day() == yesterday.getDayOfWeek().getValue()) continue;
            effective.add(day);
        }
        if (special) {
            if (todayOff) effective.add(rule.on(today));
            if (yesterdayOff) effective.add(rule.on(yesterday));
        }
        return isOpen(false, effective, now);
    }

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
