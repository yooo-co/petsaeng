package com.petlifecycle.place;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** 공공데이터 응답을 places에 저장하고, 업체 찾기 API로 꺼내 본다. */
@SpringBootTest
@Transactional
class PlaceSyncTest {

    @Autowired JdbcTemplate database;
    @Autowired TransactionTemplate transaction;
    @Autowired PlaceController places;

    @Test
    void savesHospitalsAndUpdatesThemByManagementNumber() {
        var builder = RestClient.builder().baseUrl("https://apis.data.go.kr");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(page("굿모닝 동물병원", "01", "I"),
                MediaType.APPLICATION_JSON));
        server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(page("굿모닝 동물의료센터", "03", "U"),
                MediaType.APPLICATION_JSON));
        var sync = new PlaceSync(new AnimalHospitalClient("test-key", builder.build()), database, transaction, false);

        assertEquals(3, sync.syncHospitals());
        var gangnam = new double[] {37.50, 127.03, 37.53, 127.06};
        var found = search(gangnam, null);
        assertEquals(List.of("굿모닝 동물병원"), found.places().stream().map(PlaceController.Place::name).toList());
        var seoul = found.places().getFirst();
        assertEquals(37.5182100, seoul.latitude(), 1e-6);
        assertEquals(127.0451823, seoul.longitude(), 1e-6);
        assertFalse(seoul.partner());

        // 좌표가 없는 병원은 지도 범위 검색에는 안 나오지만 이름으로는 찾을 수 있다
        var noCoordinates = places.search("hospital", null, null, null, null, "현대", null, null, null, null, null, PlaceController.InfoFilter.NONE).places();
        assertEquals(1, noCoordinates.size());
        assertNull(noCoordinates.getFirst().latitude());

        // 지역으로 찾기와 지역 메뉴
        var gangnamDistrict = places.search("hospital", null, null, null, null, null, "서울특별시", "강남구",
                null, null, null, PlaceController.InfoFilter.NONE).places();
        assertEquals(List.of("굿모닝 동물병원"), gangnamDistrict.stream().map(PlaceController.Place::name).toList());
        assertEquals(2, places.search("hospital", null, null, null, null, null, "서울특별시", null,
                null, null, null, PlaceController.InfoFilter.NONE).places().size());
        var regions = places.regions("hospital");
        assertEquals(List.of("서울특별시", "경기도"), regions.stream().map(PlaceController.Province::name).toList());
        assertEquals(List.of(new PlaceController.District("강남구", 1), new PlaceController.District("마포구", 1)),
                regions.getFirst().districts());
        assertEquals(2, regions.getFirst().places());
        assertEquals(List.of(new PlaceController.District("파주시", 1)), regions.get(1).districts());

        // 내 주변: 학동로 413에서 약 330m 떨어진 곳 기준, 1km 안에는 있고 200m 안에는 없다
        var nearby = places.search("hospital", null, null, null, null, null, null, null, 37.5182, 127.0414, 1000, PlaceController.InfoFilter.NONE)
                .places();
        assertEquals(1, nearby.size());
        assertTrue(Math.abs(nearby.getFirst().distanceMeters() - 330) < 15, "거리 " + nearby.getFirst().distanceMeters());
        assertTrue(places.search("hospital", null, null, null, null, null, null, null, 37.5182, 127.0414, 200, PlaceController.InfoFilter.NONE)
                .places().isEmpty());

        // 같은 관리번호는 새로 넣지 않고 고친다. 폐업하면 검색에서 빠진다.
        assertEquals(3, sync.syncHospitals());
        assertEquals(3, database.queryForObject("SELECT COUNT(*) FROM places", Integer.class));
        assertTrue(search(gangnam, null).places().isEmpty());
        server.verify();
    }

    @Test
    void keepsPagingWhenTheServerReturnsFewerRowsThanAsked() {
        var builder = RestClient.builder().baseUrl("https://apis.data.go.kr");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(smallPage(3, "P-1", "P-2"),
                MediaType.APPLICATION_JSON));
        server.expect(queryParam("pageNo", "2")).andRespond(withSuccess(smallPage(3, "P-3"),
                MediaType.APPLICATION_JSON));
        var sync = new PlaceSync(new AnimalHospitalClient("test-key", builder.build()), database, transaction, false);

        assertEquals(3, sync.syncHospitals());
        assertEquals(3, database.queryForObject("SELECT COUNT(*) FROM places", Integer.class));
        server.verify();
    }

    @Test
    void savesNothingWhenSomePagesAreMissing() {
        var builder = RestClient.builder().baseUrl("https://apis.data.go.kr");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(smallPage(3, "P-1", "P-2"),
                MediaType.APPLICATION_JSON));
        server.expect(queryParam("pageNo", "2")).andRespond(withSuccess(smallPage(3),
                MediaType.APPLICATION_JSON));
        var sync = new PlaceSync(new AnimalHospitalClient("test-key", builder.build()), database, transaction, false);

        assertThrows(IllegalStateException.class, sync::syncHospitals);
        assertEquals(0, database.queryForObject("SELECT COUNT(*) FROM places", Integer.class));
    }

    @Test
    void rejectsUnknownCategoriesAndUnboundedSearches() {
        assertThrows(ResponseStatusException.class, () -> places.search("hospital", null, null, null, null, null,
                null, null, 37.5, 127.0, 50_000, PlaceController.InfoFilter.NONE));
        assertThrows(ResponseStatusException.class, () -> places.search("hospital", null, null, null, null, null,
                null, "강남구", null, null, null, PlaceController.InfoFilter.NONE));
        assertThrows(ResponseStatusException.class, () -> places.search("pharmacy", null, null, null, null, "a", null, null, null, null, null, PlaceController.InfoFilter.NONE));
        var error = assertThrows(ResponseStatusException.class,
                () -> places.search("hospital", null, null, null, null, " ", null, null, null, null, null, PlaceController.InfoFilter.NONE));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    private PlaceController.PlaceResults search(double[] bounds, String keyword) {
        return places.search("hospital", bounds[0], bounds[1], bounds[2], bounds[3], keyword, null, null, null, null, null, PlaceController.InfoFilter.NONE);
    }

    private static String smallPage(int total, String... numbers) {
        var items = new StringBuilder();
        for (var number : numbers) {
            if (!items.isEmpty()) items.append(',');
            items.append("""
                    {"MNG_NO":"%s","BPLC_NM":"병원 %s","SALS_STTS_CD":"01"}""".formatted(number, number));
        }
        return """
                {"response":{"header":{"resultCode":"0"},"body":{"totalCount":%d,"items":{"item":[%s]}}}}
                """.formatted(total, items);
    }

    private static String page(String firstName, String firstStatus, String updateKind) {
        return """
                {"response":{"header":{"resultCode":"0","resultMsg":"정상"},"body":{"totalCount":3,"items":{"item":[
                  {"MNG_NO":"T-1","BPLC_NM":"%s","ROAD_NM_ADDR":"서울특별시 강남구 학동로 413","TELNO":"02-000-0000",
                   "CRD_INFO_X":"203924.633723523","CRD_INFO_Y":"446220.841825233","SALS_STTS_CD":"%s",
                   "SALS_STTS_NM":"영업/정상","DAT_UPDT_SE":"%s","LCPMT_YMD":"2020-01-02",
                   "DAT_UPDT_PNT":"2026-12-10 21:31:29"},
                  {"MNG_NO":"T-2","BPLC_NM":"웰니스 펫 클리닉","ROAD_NM_ADDR":"경기도 파주시 문산읍",
                   "CRD_INFO_X":"179232.340113879","CRD_INFO_Y":"469528.61287477","SALS_STTS_CD":"01"},
                  {"MNG_NO":"T-3","BPLC_NM":"현대동물의료센터","ROAD_NM_ADDR":"서울특별시 마포구 월드컵로 1","CRD_INFO_X":"",
                   "CRD_INFO_Y":"","SALS_STTS_CD":"01"}
                ]}}}}
                """.formatted(firstName, firstStatus, updateKind);
    }
}
