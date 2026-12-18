package com.petlifecycle.place;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * 공공데이터 목록에 없는 병원(막 개업 등)을 펫생이 직접 places에 올린다.
 *
 * <p>사업자등록증으로 가입 승인된 병원이 업체 찾기에 바로 나오게 하려는 것이다.
 * 나중에 공공데이터에 같은 병원이 올라오면 운영자가 {@link #merge}로 합친다.
 */
public final class PetsaengPlaces {

    public static final String SOURCE = "petsaeng";

    private PetsaengPlaces() {}

    /**
     * 승인된 업체의 병원을 만든다. 좌표는 운영자 화면이 주소로 찾아 보낸다. 못 찾았으면 null이고,
     * 그러면 업체 찾기의 지역·검색에는 나오지만 지도에는 나오지 않는다.
     *
     * @return 만든 병원 id. 같은 사업자번호로 이미 있으면 그 id
     */
    public static UUID create(JdbcTemplate database, String businessNumber, String name, String address,
            String phone, Double latitude, Double longitude) {
        var existing = database.query("SELECT id FROM places WHERE source = ? AND source_id = ?",
                (row, n) -> row.getObject("id", UUID.class), SOURCE, businessNumber);
        if (!existing.isEmpty()) return existing.getFirst();

        var validPoint = latitude != null && longitude != null
                && latitude > 32.5 && latitude < 39 && longitude > 124 && longitude < 132;
        var region = Regions.of(address, null);
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO places (id, category, source, source_id, name, road_address, phone, latitude, longitude,
                    operating, status_name, region_1, region_2, synced_at)
                VALUES (?, 'hospital', ?, ?, ?, ?, ?, ?, ?, TRUE, ?, ?, ?, ?)
                """, id, SOURCE, businessNumber, name, address, phone,
                validPoint ? latitude : null, validPoint ? longitude : null, "펫생 직접 등록",
                region == null ? null : region.region1(), region == null ? null : region.region2(),
                Timestamp.from(Instant.now()));
        return id;
    }

    /**
     * 업체가 연락처·주소를 바꾸면 펫생이 만든 병원도 같이 고친다. 주소가 바뀌었는데 좌표를 못 찾았으면 지도 위치를 비운다
     * (옛 위치에 계속 보이는 것보다 낫다). 공공데이터 병원은 건드리지 않는다.
     */
    public static void updateContact(JdbcTemplate database, UUID placeId, String address, String phone,
            Double latitude, Double longitude) {
        var validPoint = latitude != null && longitude != null
                && latitude > 32.5 && latitude < 39 && longitude > 124 && longitude < 132;
        var region = Regions.of(address, null);
        database.update("""
                UPDATE places SET phone = ?, region_1 = ?, region_2 = ?,
                    latitude = CASE WHEN road_address = ? THEN latitude ELSE ? END,
                    longitude = CASE WHEN road_address = ? THEN longitude ELSE ? END,
                    road_address = ?
                WHERE id = ? AND source = ?
                """, phone, region == null ? null : region.region1(), region == null ? null : region.region2(),
                address, validPoint ? latitude : null, address, validPoint ? longitude : null, address, placeId, SOURCE);
        if (validPoint) {
            database.update("UPDATE places SET latitude = ?, longitude = ? WHERE id = ? AND source = ?",
                    latitude, longitude, placeId, SOURCE);
        }
    }

    /**
     * 펫생이 만든 병원(from)을 공공데이터의 같은 병원(into)으로 합친다.
     * 연결된 업체를 옮기고, 운영 정보는 더 최근에 고친 쪽을 남긴 뒤 from을 지운다.
     */
    public static void merge(JdbcTemplate database, UUID from, UUID into) {
        var source = database.query("SELECT source FROM places WHERE id = ?",
                (row, n) -> row.getString("source"), from).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var target = database.query("SELECT source, category FROM places WHERE id = ?",
                (row, n) -> new String[] {row.getString("source"), row.getString("category")}, into).stream()
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!SOURCE.equals(source) || SOURCE.equals(target[0]) || !"hospital".equals(target[1])) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "펫생 직접 등록 병원을 공공데이터 병원으로만 합칠 수 있어요.");
        }
        var targetTaken = database.queryForObject("""
                SELECT COUNT(*) FROM businesses WHERE place_id = ? AND registration_status IN ('pending_review', 'approved')
                """, Integer.class, into);
        if (targetTaken != null && targetTaken > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "그 병원은 이미 다른 업체와 연결돼 있어요.");
        }

        var fromUpdated = database.query("SELECT updated_at FROM place_details WHERE place_id = ?",
                (row, n) -> row.getTimestamp("updated_at"), from).stream().findFirst().orElse(null);
        var intoUpdated = database.query("SELECT updated_at FROM place_details WHERE place_id = ?",
                (row, n) -> row.getTimestamp("updated_at"), into).stream().findFirst().orElse(null);
        if (fromUpdated != null && (intoUpdated == null || fromUpdated.after(intoUpdated))) {
            database.update("DELETE FROM place_hours WHERE place_id = ?", into);
            database.update("DELETE FROM place_details WHERE place_id = ?", into);
            database.update("""
                    INSERT INTO place_details (place_id, open_24_hours, night_care, emergency, note, source, verified_on,
                        updated_by, updated_by_member, updated_at)
                    SELECT ?, open_24_hours, night_care, emergency, note, source, verified_on,
                        updated_by, updated_by_member, updated_at
                    FROM place_details WHERE place_id = ?
                    """, into, from);
            database.update("""
                    INSERT INTO place_hours (place_id, day_of_week, opens, closes, break_starts, break_ends)
                    SELECT ?, day_of_week, opens, closes, break_starts, break_ends FROM place_hours WHERE place_id = ?
                    """, into, from);
        }
        database.update("DELETE FROM place_hours WHERE place_id = ?", from);
        database.update("DELETE FROM place_details WHERE place_id = ?", from);
        database.update("UPDATE businesses SET place_id = ? WHERE place_id = ?", into, from);
        database.update("DELETE FROM places WHERE id = ?", from);
    }
}
