package com.petlifecycle.place;

import java.sql.Time;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** place_details, place_hours를 읽고 쓴다. 지금 영업 중인지는 한국 시간으로 계산한다. */
@Repository
class PlaceInfoRepository {

    static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final JdbcTemplate database;
    private final NamedParameterJdbcTemplate named;
    private final Clock clock;

    @Autowired
    PlaceInfoRepository(JdbcTemplate database) {
        this(database, Clock.system(KOREA));
    }

    PlaceInfoRepository(JdbcTemplate database, Clock clock) {
        this.database = database;
        this.named = new NamedParameterJdbcTemplate(database);
        this.clock = clock;
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock.withZone(KOREA));
    }

    LocalDate today() {
        return now().toLocalDate();
    }

    PlaceInfo find(UUID placeId) {
        return findAll(List.of(placeId)).get(placeId);
    }

    /** 운영 정보가 있는 업체만 맵에 들어간다. */
    Map<UUID, PlaceInfo> findAll(Collection<UUID> placeIds) {
        if (placeIds.isEmpty()) return Collections.emptyMap();
        var ids = new MapSqlParameterSource("ids", placeIds);
        var hours = new HashMap<UUID, List<PlaceInfo.Hours>>();
        named.query("""
                SELECT place_id, day_of_week, opens, closes, break_starts, break_ends FROM place_hours
                WHERE place_id IN (:ids) ORDER BY day_of_week
                """, ids, row -> {
            hours.computeIfAbsent(row.getObject("place_id", UUID.class), key -> new ArrayList<>())
                    .add(new PlaceInfo.Hours(row.getInt("day_of_week"), time(row.getTime("opens")),
                            time(row.getTime("closes")), time(row.getTime("break_starts")),
                            time(row.getTime("break_ends"))));
        });
        var now = now();
        // 오늘과 어제(자정을 넘겨 이어지는 영업)가 공휴일인지
        var holidays = new HashMap<LocalDate, String>();
        database.query("SELECT holiday_date, name FROM public_holidays WHERE holiday_date BETWEEN ? AND ?",
                (java.sql.ResultSet row) -> {
                    holidays.put(row.getObject("holiday_date", LocalDate.class), row.getString("name"));
                }, now.toLocalDate().minusDays(1), now.toLocalDate());
        var todayHoliday = holidays.get(now.toLocalDate());
        var found = new HashMap<UUID, PlaceInfo>();
        named.query("""
                SELECT place_id, open_24_hours, night_care, emergency, note, source, verified_on,
                       holiday_mode, holiday_opens, holiday_closes
                FROM place_details WHERE place_id IN (:ids)
                """, ids, row -> {
            var id = row.getObject("place_id", UUID.class);
            var days = List.copyOf(hours.getOrDefault(id, List.of()));
            var open24 = row.getBoolean("open_24_hours");
            var rule = new PlaceInfo.HolidayRule(row.getString("holiday_mode"), time(row.getTime("holiday_opens")),
                    time(row.getTime("holiday_closes")));
            found.put(id, new PlaceInfo(open24, row.getBoolean("night_care"), row.getBoolean("emergency"),
                    row.getString("note"), days, row.getString("source"),
                    row.getObject("verified_on", LocalDate.class),
                    PlaceInfo.isOpen(open24, days, rule, holidays::containsKey, now), rule.mode(), rule.opens(),
                    rule.closes(), todayHoliday));
        });
        return found;
    }

    /** 운영자가 고쳤다. */
    void saveByOperator(UUID placeId, PlaceInfoInput input, UUID operatorId) {
        save(placeId, input, "operator", operatorId, null);
    }

    /** 업체(승인된 업체의 신청 회원)가 직접 고쳤다. */
    void saveByBusiness(UUID placeId, PlaceInfoInput input, UUID memberId) {
        save(placeId, input, "business", null, memberId);
    }

    @Transactional
    void save(UUID placeId, PlaceInfoInput input, String source, UUID operatorId, UUID memberId) {
        var now = Timestamp.from(Instant.now(clock));
        var changed = database.update("""
                UPDATE place_details SET open_24_hours = ?, night_care = ?, emergency = ?, note = ?, source = ?,
                    verified_on = ?, updated_by = ?, updated_by_member = ?, updated_at = ?,
                    holiday_mode = ?, holiday_opens = ?, holiday_closes = ?
                WHERE place_id = ?
                """, input.open24Hours(), input.nightCare(), input.emergency(), input.note(), source,
                input.verifiedOn(), operatorId, memberId, now, mode(input), sqlTime(input.holidayOpens()),
                sqlTime(input.holidayCloses()), placeId);
        if (changed == 0) {
            database.update("""
                    INSERT INTO place_details (place_id, open_24_hours, night_care, emergency, note, source,
                        verified_on, updated_by, updated_by_member, updated_at, holiday_mode, holiday_opens,
                        holiday_closes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, placeId, input.open24Hours(), input.nightCare(), input.emergency(), input.note(), source,
                    input.verifiedOn(), operatorId, memberId, now, mode(input), sqlTime(input.holidayOpens()),
                    sqlTime(input.holidayCloses()));
        }
        database.update("DELETE FROM place_hours WHERE place_id = ?", placeId);
        database.batchUpdate("""
                INSERT INTO place_hours (place_id, day_of_week, opens, closes, break_starts, break_ends)
                VALUES (?, ?, ?, ?, ?, ?)
                """, input.hours().stream().map(day -> new Object[] {placeId, day.day(), Time.valueOf(day.opens()),
                Time.valueOf(day.closes()), day.breakStarts() == null ? null : Time.valueOf(day.breakStarts()),
                day.breakEnds() == null ? null : Time.valueOf(day.breakEnds())}).toList());
    }

    @Transactional
    boolean delete(UUID placeId) {
        database.update("DELETE FROM place_hours WHERE place_id = ?", placeId);
        return database.update("DELETE FROM place_details WHERE place_id = ?", placeId) > 0;
    }

    private static String mode(PlaceInfoInput input) {
        return input.holidayMode() == null ? "open" : input.holidayMode();
    }

    private static Time sqlTime(LocalTime value) {
        return value == null ? null : Time.valueOf(value);
    }

    private static LocalTime time(Time value) {
        return value == null ? null : value.toLocalTime();
    }
}
