package com.petlifecycle.place;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 업체 찾기. 로그인 없이 볼 수 있다.
 *
 * <p>찾는 방법은 네 가지이고 함께 쓸 수 있다.
 * <ul>
 *   <li>지도 범위(남서·북동 꼭짓점): 지도 가운데에서 가까운 순</li>
 *   <li>내 주변(위도·경도·반경 m): 거리순, 각 업체까지의 거리를 함께 준다</li>
 *   <li>지역(시·도, 시·군·구): 이름순</li>
 *   <li>검색어: 이름·주소에 들어간 업체</li>
 * </ul>
 */
@RestController
class PlaceController {

    static final Set<String> CATEGORIES = Set.of("hospital", "grooming", "hotel", "daycare");
    static final int MAX_RESULTS = 200;
    static final int MAX_RADIUS_METERS = 20_000;
    private static final double EARTH_RADIUS_METERS = 6_371_008.8;

    private static final String COLUMNS = """
            p.id, p.category, p.name, p.road_address, p.lot_address, p.phone, p.latitude, p.longitude,
            p.region_1, p.region_2,
            EXISTS (SELECT 1 FROM businesses b WHERE b.place_id = p.id AND b.registration_status = 'approved') AS partner
            """;

    private static final RowMapper<Place> PLACE = (row, n) -> new Place(row.getObject("id", UUID.class),
            row.getString("category"), row.getString("name"), row.getString("road_address"),
            row.getString("lot_address"), row.getString("phone"), (Double) row.getObject("latitude"),
            (Double) row.getObject("longitude"), row.getString("region_1"), row.getString("region_2"),
            row.getBoolean("partner"), null);

    private final JdbcTemplate database;

    PlaceController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/api/places")
    PlaceResults search(@RequestParam(defaultValue = "hospital") String category,
            @RequestParam(required = false) Double swLat, @RequestParam(required = false) Double swLng,
            @RequestParam(required = false) Double neLat, @RequestParam(required = false) Double neLng,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String region1, @RequestParam(required = false) String region2,
            @RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Integer radius) {
        if (!CATEGORIES.contains(category)) throw badRequest();
        var keyword = blankToNull(q);
        if (keyword != null && keyword.length() > 50) throw badRequest();
        var province = blankToNull(region1);
        var district = blankToNull(region2);
        if (district != null && province == null) throw badRequest();
        var hasBounds = swLat != null && swLng != null && neLat != null && neLng != null;
        var near = lat != null && lng != null;
        if (near && (radius == null || radius < 100 || radius > MAX_RADIUS_METERS
                || Math.abs(lat) > 90 || Math.abs(lng) > 180)) throw badRequest();
        if (!hasBounds && !near && keyword == null && province == null) throw badRequest();

        var sql = new StringBuilder("SELECT " + COLUMNS + " FROM places p WHERE p.category = ? AND p.operating = TRUE");
        var args = new ArrayList<Object>(List.of(category));
        if (keyword != null) {
            sql.append(" AND (LOWER(p.name) LIKE ? OR p.road_address LIKE ? OR p.lot_address LIKE ?)");
            var like = "%" + keyword.replace("\\", "").replace("%", "").replace("_", "") + "%";
            args.add(like.toLowerCase());
            args.add(like);
            args.add(like);
        }
        if (province != null) {
            sql.append(" AND p.region_1 = ?");
            args.add(province);
            if (district != null) {
                sql.append(" AND p.region_2 = ?");
                args.add(district);
            }
        }
        if (hasBounds) {
            if (swLat >= neLat || swLng >= neLng) throw badRequest();
            sql.append(" AND p.latitude BETWEEN ? AND ? AND p.longitude BETWEEN ? AND ?");
            args.addAll(List.of(swLat, neLat, swLng, neLng));
        }

        if (near) {
            // 반경을 감싸는 사각형으로 먼저 줄이고, 정확한 거리는 자바에서 계산해 원 밖을 버린다.
            var latDelta = Math.toDegrees(radius / EARTH_RADIUS_METERS);
            var lngDelta = latDelta / Math.cos(Math.toRadians(lat));
            sql.append(" AND p.latitude BETWEEN ? AND ? AND p.longitude BETWEEN ? AND ?");
            args.addAll(List.of(lat - latDelta, lat + latDelta, lng - lngDelta, lng + lngDelta));
            var withDistance = database.query(sql.toString(), PLACE, args.toArray()).stream()
                    .map(place -> place.withDistance(distanceMeters(lat, lng, place.latitude(), place.longitude())))
                    .filter(place -> place.distanceMeters() <= radius)
                    .sorted(Comparator.comparingInt(Place::distanceMeters).thenComparing(Place::name))
                    .toList();
            return limited(withDistance);
        }

        if (hasBounds) {
            var centerLat = (swLat + neLat) / 2;
            var centerLng = (swLng + neLng) / 2;
            sql.append(" ORDER BY (p.latitude - ?) * (p.latitude - ?) + (p.longitude - ?) * (p.longitude - ?), p.name");
            args.addAll(List.of(centerLat, centerLat, centerLng, centerLng));
        } else {
            sql.append(" ORDER BY p.name");
        }
        sql.append(" LIMIT ").append(MAX_RESULTS + 1);
        return limited(database.query(sql.toString(), PLACE, args.toArray()));
    }

    /** 업체가 있는 시·도와 그 안의 시·군·구. 지역 선택 메뉴에 쓴다. */
    @GetMapping("/api/places/regions")
    List<Province> regions(@RequestParam(defaultValue = "hospital") String category) {
        if (!CATEGORIES.contains(category)) throw badRequest();
        var provinces = new LinkedHashMap<String, List<District>>();
        var counts = new LinkedHashMap<String, Integer>();
        database.query("""
                SELECT region_1, region_2, COUNT(*) AS places FROM places
                WHERE category = ? AND operating = TRUE AND region_1 IS NOT NULL
                GROUP BY region_1, region_2
                """, row -> {
            var province = row.getString("region_1");
            var count = row.getInt("places");
            counts.merge(province, count, Integer::sum);
            var districts = provinces.computeIfAbsent(province, key -> new ArrayList<>());
            var district = row.getString("region_2");
            if (district != null) districts.add(new District(district, count));
        }, category);
        // DB 정렬 규칙(collation)에 따라 한글 순서가 달라서, 시·도는 행정구역 순서로, 시·군·구는 가나다순으로 직접 정렬한다.
        return provinces.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Regions.PROVINCES_IN_ORDER))
                .map(entry -> new Province(entry.getKey(), counts.get(entry.getKey()), entry.getValue().stream()
                        .sorted(Comparator.comparing(District::name, Regions.BY_NAME)).toList()))
                .toList();
    }

    @GetMapping("/api/places/{id}")
    Place place(@PathVariable UUID id) {
        return database.query("SELECT " + COLUMNS + " FROM places p WHERE p.id = ?", PLACE, id)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 두 지점 사이의 거리(m). 하버사인 공식, 구면 지구. 몇 km 안에서는 오차가 0.5% 미만이다. */
    static int distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        var dLat = Math.toRadians(lat2 - lat1);
        var dLng = Math.toRadians(lng2 - lng1);
        var a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLng / 2), 2);
        return (int) Math.round(2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(a))));
    }

    private static PlaceResults limited(List<Place> found) {
        var truncated = found.size() > MAX_RESULTS;
        return new PlaceResults(truncated ? found.subList(0, MAX_RESULTS) : found, truncated);
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        var stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static ResponseStatusException badRequest() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    /**
     * @param partner 펫생에 가입 승인된 업체인지
     * @param distanceMeters 내 주변으로 찾았을 때만 채운다
     */
    record Place(UUID id, String category, String name, String roadAddress, String lotAddress, String phone,
            Double latitude, Double longitude, String region1, String region2, boolean partner,
            Integer distanceMeters) {

        Place withDistance(int meters) {
            return new Place(id, category, name, roadAddress, lotAddress, phone, latitude, longitude, region1,
                    region2, partner, meters);
        }
    }

    /** @param truncated 결과가 너무 많아 일부만 보냈는지. 지도를 확대하거나 범위를 줄이라고 안내한다. */
    record PlaceResults(List<Place> places, boolean truncated) {}

    record Province(String name, int places, List<District> districts) {}

    record District(String name, int places) {}
}
