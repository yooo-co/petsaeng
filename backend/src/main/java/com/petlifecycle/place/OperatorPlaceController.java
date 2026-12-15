package com.petlifecycle.place;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 운영자가 업체 운영 정보(운영시간·24시간·야간·응급)를 확인해 넣는다.
 * 운영자 권한(ROLE_OPERATOR) 검사는 SecurityConfig가 맡는다.
 */
@RestController
@RequestMapping("/api/operator/places")
class OperatorPlaceController {

    static final int MAX_RESULTS = 50;

    private final JdbcTemplate database;
    private final PlaceInfoRepository infos;

    OperatorPlaceController(JdbcTemplate database, PlaceInfoRepository infos) {
        this.database = database;
        this.infos = infos;
    }

    /**
     * 이름·주소로 업체를 찾는다. 검색어 없이 withInfo=true면 운영 정보를 넣은 업체를 최근 확인순으로 보여 준다.
     */
    @GetMapping
    List<OperatorPlace> search(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean withInfo) {
        var keyword = q == null ? "" : q.strip();
        if (keyword.length() > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (keyword.isEmpty() && !withInfo) return List.of();
        var sql = new StringBuilder("""
                SELECT p.id, p.name, p.road_address, p.lot_address, p.operating, d.verified_on, d.source
                FROM places p LEFT JOIN place_details d ON d.place_id = p.id WHERE 1 = 1
                """);
        var args = new ArrayList<Object>();
        if (withInfo) sql.append(" AND d.place_id IS NOT NULL");
        if (!keyword.isEmpty()) {
            var like = "%" + keyword.replace("\\", "").replace("%", "").replace("_", "") + "%";
            sql.append(" AND (LOWER(p.name) LIKE ? OR p.road_address LIKE ? OR p.lot_address LIKE ?)");
            args.addAll(List.of(like.toLowerCase(), like, like));
        }
        sql.append(withInfo ? " ORDER BY d.verified_on DESC, p.name" : " ORDER BY p.operating DESC, p.name");
        sql.append(" LIMIT ").append(MAX_RESULTS);
        return database.query(sql.toString(), (row, n) -> new OperatorPlace(row.getObject("id", UUID.class),
                row.getString("name"), address(row.getString("road_address"), row.getString("lot_address")),
                row.getBoolean("operating"), row.getObject("verified_on", LocalDate.class), row.getString("source")),
                args.toArray());
    }

    @GetMapping("/{id}")
    OperatorPlaceDetail detail(@PathVariable UUID id) {
        var place = database.query("""
                SELECT id, name, road_address, lot_address, phone, operating FROM places WHERE id = ?
                """, (row, n) -> new OperatorPlaceDetail(row.getObject("id", UUID.class), row.getString("name"),
                address(row.getString("road_address"), row.getString("lot_address")), row.getString("phone"),
                row.getBoolean("operating"), null), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return place.withInfo(infos.find(id));
    }

    @PutMapping("/{id}/info")
    OperatorPlaceDetail save(@PathVariable UUID id, @RequestBody PlaceInfoInput input,
            @AuthenticationPrincipal MemberPrincipal operator) {
        var exists = database.queryForObject("SELECT COUNT(*) FROM places WHERE id = ?", Integer.class, id);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        infos.save(id, input.validated(infos.today()), "operator", operator.id());
        return detail(id);
    }

    @DeleteMapping("/{id}/info")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        if (!infos.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /** 입력값 오류는 이유를 화면에 보여 줄 수 있게 메시지와 함께 돌려준다. */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var reason = exception.getStatusCode() == HttpStatus.BAD_REQUEST && exception.getReason() != null
                ? exception.getReason() : "";
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", reason));
    }

    private static String address(String road, String lot) {
        return road != null ? road : lot;
    }

    /** @param source 운영 정보가 없으면 null */
    record OperatorPlace(UUID id, String name, String address, boolean operating, LocalDate verifiedOn,
            String source) {}

    /** @param info 운영 정보가 없으면 null */
    record OperatorPlaceDetail(UUID id, String name, String address, String phone, boolean operating,
            PlaceInfo info) {

        OperatorPlaceDetail withInfo(PlaceInfo value) {
            return new OperatorPlaceDetail(id, name, address, phone, operating, value);
        }
    }
}
