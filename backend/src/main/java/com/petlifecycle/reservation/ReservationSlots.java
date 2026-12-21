package com.petlifecycle.reservation;

import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.place.Holidays;
import com.petlifecycle.place.PlaceInfo;

/**
 * 예약 칸(슬롯). 업체가 정한 칸 길이와 한 칸에 받는 수, 운영시간, 막은 시간으로 고를 수 있는 시각을 정한다.
 * 확정된 예약과 아직 확인 중인 요청이 모두 자리를 차지한다(거절·취소되면 다시 빈다).
 * 지금은 시간 단위로 받는 병원에만 쓴다.
 */
@Component
class ReservationSlots {

    static final int DEFAULT_MINUTES = 30;
    static final int DEFAULT_CAPACITY = 1;

    /** 운영시간 정보가 없는 업체는 이 시간대만 연다 */
    private static final LocalTime FALLBACK_OPENS = LocalTime.of(6, 0);
    private static final LocalTime FALLBACK_LAST = LocalTime.of(23, 30);

    /** 자리를 차지하는 예약: 확정 + 아직 확인 중인 요청 */
    private static final String TAKEN = """
            SELECT COUNT(*) FROM reservations
            WHERE business_number = ? AND status IN ('requested', 'confirmed') AND starts_at >= ? AND starts_at < ?""";

    private final JdbcTemplate database;
    private final Holidays holidays;

    ReservationSlots(JdbcTemplate database, Holidays holidays) {
        this.database = database;
        this.holidays = holidays;
    }

    /** 칸을 쓰는 업종인지 */
    static boolean applies(String category) {
        return "hospital".equals(category);
    }

    record Settings(int slotMinutes, int capacity) {}

    Settings settings(String businessNumber) {
        return database.query("SELECT slot_minutes, capacity FROM reservation_settings WHERE business_number = ?",
                (row, n) -> new Settings(row.getInt("slot_minutes"), row.getInt("capacity")), businessNumber)
                .stream().findFirst().orElse(new Settings(DEFAULT_MINUTES, DEFAULT_CAPACITY));
    }

    /**
     * @param state open(고를 수 있음), full(다 참), blocked(업체가 막음), past(지난 시각)
     * @param booked 이 칸에 들어온 예약 수(확정 + 확인 중)
     */
    record Slot(LocalTime time, String state, int booked) {}

    /**
     * 하루의 칸. 운영시간 밖의 시각은 아예 넣지 않는다.
     *
     * @param openDays 문을 여는 요일(ISO 월=1 … 일=7). 달력에서 휴무 요일을 막는 데 쓴다
     * @param closedDates 공휴일 휴진하는 날(오늘부터 예약받는 기간까지). 달력에서 막는다
     */
    record Availability(LocalDate date, int slotMinutes, List<Integer> openDays, List<LocalDate> closedDates,
            List<Slot> slots) {}

    Availability day(String businessNumber, LocalDate date, UUID exclude) {
        var settings = settings(businessNumber);
        var today = ReservationRepository.now().toLocalDate();
        // 그날과 전날(자정을 넘긴 영업), 그리고 달력에서 막을 앞으로의 공휴일까지
        var hours = hours(businessNumber, date.minusDays(1).isBefore(today) ? date.minusDays(1) : today,
                today.plusDays(GuardianReservationController.MAX_DAYS_AHEAD).isAfter(date)
                        ? today.plusDays(GuardianReservationController.MAX_DAYS_AHEAD) : date);
        var start = date.atStartOfDay();
        var end = date.plusDays(1).atStartOfDay();
        var taken = database.query(TAKEN.replace("COUNT(*)", "starts_at") + (exclude == null ? "" : " AND id <> ?"),
                (row, n) -> row.getObject("starts_at", LocalDateTime.class), args(businessNumber, start, end, exclude));
        var blocks = database.query("""
                SELECT starts_at, ends_at FROM reservation_blocks
                WHERE business_number = ? AND starts_at < ? AND ends_at > ?
                """, (row, n) -> new LocalDateTime[] {row.getObject("starts_at", LocalDateTime.class),
                        row.getObject("ends_at", LocalDateTime.class)}, businessNumber, end, start);
        var now = ReservationRepository.now();
        var slots = new ArrayList<Slot>();
        for (var at = start; at.isBefore(end); at = at.plusMinutes(settings.slotMinutes())) {
            var slotEnd = at.plusMinutes(settings.slotMinutes());
            if (!hours.open(at, slotEnd)) continue;
            var from = at;
            var booked = (int) taken.stream().filter(time -> !time.isBefore(from) && time.isBefore(slotEnd)).count();
            String state;
            if (!at.isAfter(now)) state = "past";
            else if (blocks.stream().anyMatch(block -> block[0].isBefore(slotEnd) && block[1].isAfter(from))) state = "blocked";
            else if (booked >= settings.capacity()) state = "full";
            else state = "open";
            slots.add(new Slot(at.toLocalTime(), state, booked));
        }
        return new Availability(date, settings.slotMinutes(), hours.openDays(),
                hours.closedDates().stream().filter(day -> !day.isBefore(today)).toList(), slots);
    }

    /**
     * 이 시각에 예약을 넣을 수 있는지 확인한다. 같은 업체의 동시 요청은 업체 행을 잠가 한 번에 하나씩 센다.
     *
     * @param exclude 시각을 바꾸는 예약 자신(자기 자리는 세지 않는다). 새 예약이면 null
     * @param checkHours 운영시간도 보는지. 보호자 요청은 보고, 업체가 직접 넣을 때는 운영시간 밖도 허용한다
     */
    void check(String businessNumber, String category, LocalDateTime startsAt, UUID exclude, boolean checkHours) {
        if (!applies(category)) return;
        database.query("SELECT business_number FROM businesses WHERE business_number = ? FOR UPDATE",
                (row, n) -> row.getString(1), businessNumber);
        var settings = settings(businessNumber);
        var minutes = settings.slotMinutes();
        var dayStart = startsAt.toLocalDate().atStartOfDay();
        var offset = java.time.Duration.between(dayStart, startsAt).toMinutes();
        var slotStart = dayStart.plusMinutes(offset - offset % minutes);
        var slotEnd = slotStart.plusMinutes(minutes);
        if (checkHours && !hours(businessNumber, slotStart.toLocalDate().minusDays(1), slotEnd.toLocalDate())
                .open(slotStart, slotEnd)) {
            throw ReservationKind.invalid("예약을 받지 않는 시간이에요. 다른 시간을 골라 주세요.");
        }
        var blocked = database.queryForObject("""
                SELECT COUNT(*) FROM reservation_blocks WHERE business_number = ? AND starts_at < ? AND ends_at > ?
                """, Integer.class, businessNumber, slotEnd, slotStart);
        if (blocked != null && blocked > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "병원이 예약을 받지 않는 시간이에요. 다른 시간을 골라 주세요.");
        }
        var taken = database.queryForObject(TAKEN + (exclude == null ? "" : " AND id <> ?"), Integer.class,
                args(businessNumber, slotStart, slotEnd, exclude));
        if (taken != null && taken >= settings.capacity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 마감된 시간이에요. 다른 시간을 골라 주세요.");
        }
    }

    private static Object[] args(String businessNumber, LocalDateTime from, LocalDateTime to, UUID exclude) {
        return exclude == null ? new Object[] {businessNumber, from, to} : new Object[] {businessNumber, from, to, exclude};
    }

    /**
     * 업체 운영시간. 운영 정보가 없으면 06:00~24:00을 연 것으로 본다(공휴일도 모른다).
     *
     * @param holidays 볼 날짜 앞뒤의 공휴일
     */
    private record OpeningHours(boolean known, boolean open24Hours, List<PlaceInfo.Hours> days,
            PlaceInfo.HolidayRule rule, Set<LocalDate> holidays) {

        /** [from, to) 전체가 운영시간 안인지(휴게시간에 걸치면 안 된다) */
        boolean open(LocalDateTime from, LocalDateTime to) {
            if (!known) {
                var time = from.toLocalTime();
                return !time.isBefore(FALLBACK_OPENS) && !time.isAfter(FALLBACK_LAST)
                        && from.toLocalDate().equals(to.minusMinutes(1).toLocalDate());
            }
            for (var at = from; at.isBefore(to); at = at.plusMinutes(5)) {
                if (!PlaceInfo.isOpen(open24Hours, days, rule, holidays::contains, at)) return false;
            }
            return true;
        }

        List<Integer> openDays() {
            if (!known || open24Hours) return List.of(1, 2, 3, 4, 5, 6, 7);
            return days.stream().map(PlaceInfo.Hours::day).sorted().toList();
        }

        /** 공휴일 휴진이면 그 공휴일들(달력에서 막는다) */
        List<LocalDate> closedDates() {
            if (!known || !"closed".equals(rule.mode())) return List.of();
            return holidays.stream().sorted().toList();
        }
    }

    /** from~to(둘 다 포함) 사이 공휴일을 함께 읽는다. */
    private OpeningHours hours(String businessNumber, LocalDate from, LocalDate to) {
        var detail = database.query("""
                SELECT d.place_id, d.open_24_hours, d.holiday_mode, d.holiday_opens, d.holiday_closes
                FROM businesses b JOIN place_details d ON d.place_id = b.place_id
                WHERE b.business_number = ?
                """, (row, n) -> new Object[] {row.getObject("place_id", UUID.class), row.getBoolean("open_24_hours"),
                        new PlaceInfo.HolidayRule(row.getString("holiday_mode"), time(row.getTime("holiday_opens")),
                                time(row.getTime("holiday_closes")))},
                businessNumber).stream().findFirst().orElse(null);
        if (detail == null) return new OpeningHours(false, false, List.of(), PlaceInfo.HolidayRule.USUAL, Set.of());
        var days = database.query("""
                SELECT day_of_week, opens, closes, break_starts, break_ends FROM place_hours WHERE place_id = ?
                """, (row, n) -> new PlaceInfo.Hours(row.getInt("day_of_week"), time(row.getTime("opens")),
                        time(row.getTime("closes")), time(row.getTime("break_starts")), time(row.getTime("break_ends"))),
                detail[0]);
        return new OpeningHours(true, (Boolean) detail[1], days, (PlaceInfo.HolidayRule) detail[2],
                holidays.between(from, to).keySet());
    }

    private static LocalTime time(Time value) {
        return value == null ? null : value.toLocalTime();
    }
}
