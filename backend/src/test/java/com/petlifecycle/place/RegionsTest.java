package com.petlifecycle.place;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RegionsTest {

    @Test
    void readsProvinceAndDistrict() {
        assertEquals(new Regions.Region("서울특별시", "강남구"), Regions.parse("서울특별시 강남구 학동로 413"));
        assertEquals(new Regions.Region("경기도", "파주시"), Regions.parse("경기도 파주시 문산읍 통일로 1"));
    }

    @Test
    void keepsTheDistrictOfCitiesThatHaveThem() {
        assertEquals(new Regions.Region("경기도", "수원시 장안구"), Regions.parse("경기도 수원시 장안구 정자로 1"));
        assertEquals(new Regions.Region("경상남도", "창원시 성산구"), Regions.parse("경상남도 창원시 성산구 중앙대로 1"));
    }

    @Test
    void usesCurrentProvinceNames() {
        assertEquals(new Regions.Region("강원특별자치도", "춘천시"), Regions.parse("강원도 춘천시 중앙로 1"));
        assertEquals(new Regions.Region("전북특별자치도", "전주시 완산구"), Regions.parse("전라북도 전주시 완산구 효자로 1"));
        assertEquals(new Regions.Region("세종특별자치시", null), Regions.parse("세종특별자치시 한누리대로 1"));
    }

    @Test
    void fallsBackToTheLotAddress() {
        assertEquals(new Regions.Region("부산광역시", "해운대구"), Regions.of(null, "부산광역시 해운대구 우동 1"));
        assertNull(Regions.of("", "알 수 없는 주소"));
    }

    @Test
    void measuresDistance() {
        // 서울시청 → 광화문 앞, 타원체 측지선(pyproj) 기준 1,049m
        var meters = PlaceController.distanceMeters(37.5665, 126.978, 37.5759, 126.9768);
        assertEquals(1050, meters, 20);
    }
}
