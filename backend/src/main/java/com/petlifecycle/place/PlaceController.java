package com.petlifecycle.place;

import java.util.ArrayList;
import java.util.List;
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
 * <p>지도에 보이는 범위(남서·북동 꼭짓점)를 받으면 그 안의 업체를 지도 가운데에서 가까운 순으로,
 * 검색어만 받으면 이름·주소에 검색어가 들어간 업체를 돌려준다.
 */
@RestController
class PlaceController {

    static final Set<String> CATEGORIES = Set.of("hospital", "grooming", "hotel", "daycare");
    static final int MAX_RESULTS = 200;

    private static final String COLUMNS = """
            p.id, p.category, p.name, p.road_address, p.lot_address, p.phone, p.latitude, p.longitude,
            EXISTS (SELECT 1 FROM businesses b WHERE b.place_id = p.id AND b.registration_status = 'approved') AS partner
            """;

    private static final RowMapper<Place> PLACE = (row, n) -> new Place(row.getObject("id", UUID.class),
            row.getString("category"), row.getString("name"), row.getString("road_address"),
            row.getString("lot_address"), row.getString("phone"), (Double) row.getObject("latitude"),
            (Double) row.getObject("longitude"), row.getBoolean("partner"));

    private final JdbcTemplate database;

    PlaceController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/api/places")
    PlaceResults search(@RequestParam(defaultValue = "hospital") String category,
            @RequestParam(required = false) Double swLat, @RequestParam(required = false) Double swLng,
            @RequestParam(required = false) Double neLat, @RequestParam(required = false) Double neLng,
            @RequestParam(required = false) String q) {
        if (!CATEGORIES.contains(category)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var keyword = q == null ? "" : q.strip();
        if (keyword.length() > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var hasBounds = swLat != null && swLng != null && neLat != null && neLng != null;
        if (!hasBounds && keyword.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);

        var sql = new StringBuilder("SELECT " + COLUMNS + " FROM places p WHERE p.category = ? AND p.operating = TRUE");
        var args = new ArrayList<Object>(List.of(category));
        if (!keyword.isEmpty()) {
            sql.append(" AND (LOWER(p.name) LIKE ? OR p.road_address LIKE ? OR p.lot_address LIKE ?)");
            var like = "%" + keyword.replace("\\", "").replace("%", "").replace("_", "") + "%";
            args.add(like.toLowerCase());
            args.add(like);
            args.add(like);
        }
        if (hasBounds) {
            if (swLat >= neLat || swLng >= neLng) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            sql.append(" AND p.latitude BETWEEN ? AND ? AND p.longitude BETWEEN ? AND ?");
            args.add(swLat);
            args.add(neLat);
            args.add(swLng);
            args.add(neLng);
            var centerLat = (swLat + neLat) / 2;
            var centerLng = (swLng + neLng) / 2;
            sql.append(" ORDER BY (p.latitude - ?) * (p.latitude - ?) + (p.longitude - ?) * (p.longitude - ?), p.name");
            args.add(centerLat);
            args.add(centerLat);
            args.add(centerLng);
            args.add(centerLng);
        } else {
            sql.append(" ORDER BY p.name");
        }
        sql.append(" LIMIT ").append(MAX_RESULTS + 1);

        var found = database.query(sql.toString(), PLACE, args.toArray());
        var truncated = found.size() > MAX_RESULTS;
        return new PlaceResults(truncated ? found.subList(0, MAX_RESULTS) : found, truncated);
    }

    @GetMapping("/api/places/{id}")
    Place place(@PathVariable UUID id) {
        return database.query("SELECT " + COLUMNS + " FROM places p WHERE p.id = ?", PLACE, id)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** @param partner 펫생에 가입 승인된 업체인지 */
    record Place(UUID id, String category, String name, String roadAddress, String lotAddress, String phone,
            Double latitude, Double longitude, boolean partner) {}

    /** @param truncated 결과가 너무 많아 일부만 보냈는지. 지도를 확대하라고 안내한다. */
    record PlaceResults(List<Place> places, boolean truncated) {}
}
