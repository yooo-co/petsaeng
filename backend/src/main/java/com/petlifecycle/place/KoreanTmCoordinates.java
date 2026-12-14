package com.petlifecycle.place;

/**
 * 지방행정 인허가 데이터의 좌표(EPSG:5174, Korean 1985 / Modified Central Belt)를
 * 지도에서 쓰는 위경도(WGS84)로 바꾼다.
 *
 * <ol>
 *   <li>Bessel 타원체 위의 횡메르카토르 좌표를 위경도로 되돌린다.</li>
 *   <li>지구 중심 직교 좌표로 바꾼 뒤 7-파라미터 Helmert 변환으로 WGS84 기준으로 옮긴다.</li>
 *   <li>WGS84 타원체의 위경도로 되돌린다.</li>
 * </ol>
 * EPSG 표준 변환(PROJ)과의 차이는 10cm 미만이다.
 */
public final class KoreanTmCoordinates {

    private static final double BESSEL_A = 6377397.155;
    private static final double BESSEL_F = 1 / 299.1528128;
    private static final double BESSEL_E2 = BESSEL_F * (2 - BESSEL_F);
    private static final double BESSEL_EP2 = BESSEL_E2 / (1 - BESSEL_E2);

    private static final double WGS84_A = 6378137.0;
    private static final double WGS84_F = 1 / 298.257223563;
    private static final double WGS84_E2 = WGS84_F * (2 - WGS84_F);

    private static final double LAT0 = Math.toRadians(38);
    private static final double LON0 = Math.toRadians(127.0028902777778);
    private static final double FALSE_EASTING = 200000;
    private static final double FALSE_NORTHING = 500000;

    // Korean 1985 -> WGS84 (EPSG:5174의 towgs84, position vector 방식)
    private static final double TX = -115.80;
    private static final double TY = 474.99;
    private static final double TZ = 674.11;
    private static final double ARC_SECOND = Math.PI / (180 * 3600);
    private static final double RX = 1.16 * ARC_SECOND;
    private static final double RY = -2.31 * ARC_SECOND;
    private static final double RZ = -1.63 * ARC_SECOND;
    private static final double SCALE = 6.43e-6;

    private KoreanTmCoordinates() {}

    public record LatLng(double latitude, double longitude) {}

    public static LatLng toWgs84(double x, double y) {
        var bessel = inverseTransverseMercator(x, y);
        var ecef = toEcef(bessel[0], bessel[1], BESSEL_A, BESSEL_E2);
        var shifted = helmert(ecef[0], ecef[1], ecef[2]);
        return fromEcef(shifted[0], shifted[1], shifted[2]);
    }

    private static double meridianArc(double phi) {
        var e2 = BESSEL_E2;
        var e4 = e2 * e2;
        var e6 = e4 * e2;
        return BESSEL_A * ((1 - e2 / 4 - 3 * e4 / 64 - 5 * e6 / 256) * phi
                - (3 * e2 / 8 + 3 * e4 / 32 + 45 * e6 / 1024) * Math.sin(2 * phi)
                + (15 * e4 / 256 + 45 * e6 / 1024) * Math.sin(4 * phi)
                - (35 * e6 / 3072) * Math.sin(6 * phi));
    }

    private static double[] inverseTransverseMercator(double x, double y) {
        var e2 = BESSEL_E2;
        var e4 = e2 * e2;
        var e6 = e4 * e2;
        var m = meridianArc(LAT0) + (y - FALSE_NORTHING);
        var mu = m / (BESSEL_A * (1 - e2 / 4 - 3 * e4 / 64 - 5 * e6 / 256));
        var e1 = (1 - Math.sqrt(1 - e2)) / (1 + Math.sqrt(1 - e2));
        var phi1 = mu
                + (3 * e1 / 2 - 27 * Math.pow(e1, 3) / 32) * Math.sin(2 * mu)
                + (21 * e1 * e1 / 16 - 55 * Math.pow(e1, 4) / 32) * Math.sin(4 * mu)
                + (151 * Math.pow(e1, 3) / 96) * Math.sin(6 * mu)
                + (1097 * Math.pow(e1, 4) / 512) * Math.sin(8 * mu);

        var sin = Math.sin(phi1);
        var cos = Math.cos(phi1);
        var tan = Math.tan(phi1);
        var c1 = BESSEL_EP2 * cos * cos;
        var t1 = tan * tan;
        var n1 = BESSEL_A / Math.sqrt(1 - e2 * sin * sin);
        var r1 = BESSEL_A * (1 - e2) / Math.pow(1 - e2 * sin * sin, 1.5);
        var d = (x - FALSE_EASTING) / n1;

        var lat = phi1 - (n1 * tan / r1) * (d * d / 2
                - (5 + 3 * t1 + 10 * c1 - 4 * c1 * c1 - 9 * BESSEL_EP2) * Math.pow(d, 4) / 24
                + (61 + 90 * t1 + 298 * c1 + 45 * t1 * t1 - 252 * BESSEL_EP2 - 3 * c1 * c1) * Math.pow(d, 6) / 720);
        var lon = LON0 + (d
                - (1 + 2 * t1 + c1) * Math.pow(d, 3) / 6
                + (5 - 2 * c1 + 28 * t1 - 3 * c1 * c1 + 8 * BESSEL_EP2 + 24 * t1 * t1) * Math.pow(d, 5) / 120) / cos;
        return new double[] {lat, lon};
    }

    private static double[] toEcef(double lat, double lon, double a, double e2) {
        var n = a / Math.sqrt(1 - e2 * Math.pow(Math.sin(lat), 2));
        return new double[] {
                n * Math.cos(lat) * Math.cos(lon),
                n * Math.cos(lat) * Math.sin(lon),
                n * (1 - e2) * Math.sin(lat)};
    }

    private static double[] helmert(double x, double y, double z) {
        var s = 1 + SCALE;
        return new double[] {
                TX + s * (x - RZ * y + RY * z),
                TY + s * (RZ * x + y - RX * z),
                TZ + s * (-RY * x + RX * y + z)};
    }

    private static LatLng fromEcef(double x, double y, double z) {
        var lon = Math.atan2(y, x);
        var p = Math.hypot(x, y);
        var lat = Math.atan2(z, p * (1 - WGS84_E2));
        for (var i = 0; i < 10; i++) {
            var n = WGS84_A / Math.sqrt(1 - WGS84_E2 * Math.pow(Math.sin(lat), 2));
            lat = Math.atan2(z + WGS84_E2 * n * Math.sin(lat), p);
        }
        return new LatLng(Math.toDegrees(lat), Math.toDegrees(lon));
    }
}
