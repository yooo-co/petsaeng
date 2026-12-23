package com.petlifecycle.place;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

/**
 * 행정안전부 동물병원 조회서비스(공공데이터포털 15154952). 전국 동물병원 인허가 정보를 페이지 단위로 받는다.
 * 데이터는 매일 갱신되며 2일 전 기준이다.
 */
@Component
class AnimalHospitalClient {

    static final String SOURCE = "mois_animal_hospital";
    private static final DateTimeFormatter UPDATED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String key;
    private final RestClient client;

    @Autowired
    AnimalHospitalClient(@Value("${PUBLIC_DATA_SERVICE_KEY:${ANIMAL_REGISTRY_SERVICE_KEY:}}") String key) {
        this(key, createClient());
    }

    AnimalHospitalClient(String key, RestClient client) {
        this.key = key;
        this.client = client;
    }

    boolean configured() {
        return !key.isBlank();
    }

    HospitalPage fetch(int pageNo, int rows) {
        if (!configured()) throw new IllegalStateException("public data service key is not configured");
        var response = client.get()
                .uri("/1741000/animal_hospitals/info?serviceKey={key}&pageNo={page}&numOfRows={rows}&returnType=json",
                        key, pageNo, rows)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);
        if (response == null) throw new IllegalStateException("empty response");
        var root = response.path("response");
        var code = root.path("header").path("resultCode").asString("");
        if (!"0".equals(code) && !"00".equals(code)) {
            throw new IllegalStateException("animal hospital API error: " + code + " "
                    + root.path("header").path("resultMsg").asString(""));
        }
        var body = root.path("body");
        var item = body.path("items").path("item");
        var hospitals = new ArrayList<Hospital>();
        if (item.isArray()) {
            for (var each : item) hospitals.add(hospital(each));
        } else if (item.isObject()) {
            hospitals.add(hospital(item));
        }
        return new HospitalPage(body.path("totalCount").asInt(0), List.copyOf(hospitals));
    }

    private static Hospital hospital(JsonNode item) {
        return new Hospital(text(item, "MNG_NO"), text(item, "BPLC_NM"), text(item, "ROAD_NM_ADDR"),
                text(item, "LOTNO_ADDR"), text(item, "ROAD_NM_ZIP"), text(item, "TELNO"),
                number(text(item, "CRD_INFO_X")), number(text(item, "CRD_INFO_Y")),
                text(item, "SALS_STTS_CD"), text(item, "SALS_STTS_NM"), text(item, "DAT_UPDT_SE"),
                date(text(item, "LCPMT_YMD")), dateTime(text(item, "DAT_UPDT_PNT")));
    }

    record HospitalPage(int totalCount, List<Hospital> hospitals) {}

    /**
     * @param statusCode 영업상태 코드. 01이 영업/정상이다.
     * @param updateKind 데이터 갱신 구분. D는 삭제된 자료다.
     */
    record Hospital(String managementNumber, String name, String roadAddress, String lotAddress, String zipCode,
            String phone, Double x, Double y, String statusCode, String statusName, String updateKind,
            LocalDate licensedOn, LocalDateTime sourceUpdatedAt) {

        boolean operating() {
            return "01".equals(statusCode) && !"D".equals(updateKind);
        }
    }

    private static String text(JsonNode item, String name) {
        var value = item.path(name).asString("");
        return value.isBlank() ? null : value.strip();
    }

    private static Double number(String value) {
        if (value == null) return null;
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static LocalDate date(String value) {
        if (value == null) return null;
        try {
            return LocalDate.parse(value.length() == 8 ? value.substring(0, 4) + "-" + value.substring(4, 6)
                    + "-" + value.substring(6) : value);
        } catch (DateTimeParseException | StringIndexOutOfBoundsException exception) {
            return null;
        }
    }

    private static LocalDateTime dateTime(String value) {
        if (value == null) return null;
        try {
            return LocalDateTime.parse(value, UPDATED_AT);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static RestClient createClient() {
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(20));
        return RestClient.builder().baseUrl("https://apis.data.go.kr").requestFactory(factory).build();
    }
}
