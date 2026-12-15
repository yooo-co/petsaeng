package com.petlifecycle.place;

import java.util.List;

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
    void recognizesNewlyMergedProvinces() {
        assertEquals(new Regions.Region("전남광주통합특별시", "목포시"),
                Regions.parse("전남광주통합특별시 목포시 원산중앙로 10 (산정동)"));
        assertEquals(new Regions.Region("전남광주통합특별시", "북구"), Regions.parse("전남광주통합특별시 북구 우치로 677"));
        assertNull(Regions.parse("우리동네 어딘가"));
    }

    @Test
    void ordersProvincesLikeAdministrativeCodes() {
        var names = new java.util.ArrayList<>(List.of("제주특별자치도", "경기도", "전남광주통합특별시", "서울특별시", "새로운특별자치도"));
        names.sort(Regions.PROVINCES_IN_ORDER);
        assertEquals(List.of("서울특별시", "경기도", "전남광주통합특별시", "제주특별자치도", "새로운특별자치도"), names);
        var districts = new java.util.ArrayList<>(List.of("중구", "강남구", "동대문구", "남구"));
        districts.sort(Regions.BY_NAME);
        assertEquals(List.of("강남구", "남구", "동대문구", "중구"), districts);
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
