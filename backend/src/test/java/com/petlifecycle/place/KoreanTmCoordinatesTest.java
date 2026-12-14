package com.petlifecycle.place;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 기대값은 PROJ(pyproj)로 EPSG:5174 → EPSG:4326 변환한 값이다. 1e-6도는 약 10cm. */
class KoreanTmCoordinatesTest {

    @Test
    void matchesProjForSeoul() {
        assertPoint(203924.633723523, 446220.841825233, 37.5182100, 127.0451823);
    }

    @Test
    void matchesProjForPaju() {
        assertPoint(179232.340113879, 469528.61287477, 37.7279795, 126.7652097);
    }

    @Test
    void matchesProjAwayFromTheCentralMeridian() {
        assertPoint(320000, 280000, 36.0130054, 128.3318873);
    }

    private static void assertPoint(double x, double y, double latitude, double longitude) {
        var point = KoreanTmCoordinates.toWgs84(x, y);
        assertEquals(latitude, point.latitude(), 1e-6);
        assertEquals(longitude, point.longitude(), 1e-6);
    }
}
