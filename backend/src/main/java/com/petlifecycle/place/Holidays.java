package com.petlifecycle.place;

import java.time.Duration;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

/**
 * 대한민국 공휴일. 공공데이터포털 '한국천문연구원_특일 정보'(getRestDeInfo)에서 올해와 내년 공휴일을 받아 둔다.
 * 설·추석 연휴, 대체공휴일, 임시공휴일까지 들어 있다. 키가 없거나 API가 안 되면 날짜가 고정된 공휴일만 넣어 둔다.
 */
@Component
public class Holidays {

    private static final Logger log = LoggerFactory.getLogger(Holidays.class);
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    /** 날짜가 해마다 같은 공휴일. API를 못 쓸 때만 쓴다(설·추석·부처님오신날·대체공휴일은 빠진다). */
    static final Map<MonthDay, String> FIXED = Map.of(
            MonthDay.of(1, 1), "신정", MonthDay.of(3, 1), "삼일절", MonthDay.of(5, 5), "어린이날",
            MonthDay.of(6, 6), "현충일", MonthDay.of(8, 15), "광복절", MonthDay.of(10, 3), "개천절",
            MonthDay.of(10, 9), "한글날", MonthDay.of(12, 25), "기독탄신일");

    private final JdbcTemplate database;
    private final TransactionTemplate transaction;
    private final String key;
    private final RestClient client;

    Holidays(JdbcTemplate database, TransactionTemplate transaction,
            @Value("${HOLIDAY_SERVICE_KEY:${PUBLIC_DATA_SERVICE_KEY:${ANIMAL_REGISTRY_SERVICE_KEY:}}}") String key) {
        this.database = database;
        this.transaction = transaction;
        this.key = key;
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.client = RestClient.builder().baseUrl("https://apis.data.go.kr").requestFactory(factory).build();
    }

    /** from~to(둘 다 포함) 사이의 공휴일과 이름 */
    public Map<LocalDate, String> between(LocalDate from, LocalDate to) {
        var found = new HashMap<LocalDate, String>();
        database.query("SELECT holiday_date, name FROM public_holidays WHERE holiday_date BETWEEN ? AND ?",
                (java.sql.ResultSet row) -> {
                    found.put(row.getObject("holiday_date", LocalDate.class), row.getString("name"));
                }, from, to);
        return found;
    }

    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void syncOnStartup() {
        sync();
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void nightly() {
        sync();
    }

    /** 올해와 내년. 한 해가 실패해도 다른 해는 계속한다. */
    void sync() {
        var year = LocalDate.now(KOREA).getYear();
        for (var each : List.of(year, year + 1)) {
            try {
                if (key.isBlank()) throw new IllegalStateException("공휴일 API 키가 없어요");
                replace(each, fetch(each));
            } catch (RuntimeException failure) {
                log.warn("{}년 공휴일을 받지 못해서 날짜가 고정된 공휴일만 둬요: {}", each, failure.getMessage());
                keepFixed(each);
            }
        }
    }

    record Holiday(LocalDate date, String name) {}

    List<Holiday> fetch(int year) {
        var response = client.get()
                .uri("/B090041/openapi/service/SpcdeInfoService/getRestDeInfo?serviceKey={key}&solYear={year}"
                        + "&numOfRows=100&_type=json", key, year)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);
        if (response == null) throw new IllegalStateException("빈 응답");
        return parse(response);
    }

    static List<Holiday> parse(JsonNode response) {
        var root = response.path("response");
        var code = root.path("header").path("resultCode").asString("");
        if (!"00".equals(code) && !"0".equals(code)) {
            throw new IllegalStateException("특일 정보 오류 " + code + " " + root.path("header").path("resultMsg").asString(""));
        }
        // 결과가 하나면 item이 배열이 아니라 객체로, 없으면 items가 빈 문자열로 온다.
        var item = root.path("body").path("items").path("item");
        var holidays = new ArrayList<Holiday>();
        Iterable<JsonNode> items = item.isArray() ? item : List.of(item);
        for (var each : items) {
            if (!each.isObject() || !"Y".equals(each.path("isHoliday").asString(""))) continue;
            var date = each.path("locdate").asString("");
            if (date.length() != 8) continue;
            holidays.add(new Holiday(LocalDate.of(Integer.parseInt(date.substring(0, 4)),
                    Integer.parseInt(date.substring(4, 6)), Integer.parseInt(date.substring(6))),
                    each.path("dateName").asString("공휴일").strip()));
        }
        return holidays;
    }

    /** 그해 공휴일을 API 결과로 바꾼다. 결과가 비면(아직 발표 전 등) 그대로 둔다. */
    private void replace(int year, List<Holiday> holidays) {
        if (holidays.isEmpty()) {
            keepFixed(year);
            return;
        }
        transaction.executeWithoutResult(status -> {
            database.update("DELETE FROM public_holidays WHERE holiday_date BETWEEN ? AND ?",
                    LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
            var seen = new java.util.HashSet<LocalDate>();
            for (var holiday : holidays) {
                if (!seen.add(holiday.date())) continue;
                database.update("INSERT INTO public_holidays (holiday_date, name, source) VALUES (?, ?, 'api')",
                        holiday.date(), holiday.name().length() > 50 ? holiday.name().substring(0, 50) : holiday.name());
            }
        });
        log.info("{}년 공휴일 {}일을 받았어요.", year, holidays.size());
    }

    /** 그해 공휴일이 하나도 없으면 날짜가 고정된 공휴일을 넣는다. */
    void keepFixed(int year) {
        var count = database.queryForObject("SELECT COUNT(*) FROM public_holidays WHERE holiday_date BETWEEN ? AND ?",
                Integer.class, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        if (count != null && count > 0) return;
        FIXED.forEach((day, name) -> database.update(
                "INSERT INTO public_holidays (holiday_date, name, source) VALUES (?, ?, 'fixed')", day.atYear(year), name));
    }
}
