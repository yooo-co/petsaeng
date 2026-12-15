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

import com.petlifecycle.security.OperatorPrincipal;

/**
 * 운영자가 업체 운영 정보(운영시간·24시간·야간·응급)를 확인해 넣는다.
 * 업체 운영 정보 권한(PERM_place_info) 검사는 SecurityConfig가 맡는다.
 */
@RestController
@RequestMapping("/api/operator/places")
class OperatorPlaceController {

    static final int PAGE_SIZE = 50;

    private final JdbcTemplate database;
    private final PlaceInfoRepository infos;

    OperatorPlaceController(JdbcTemplate database, PlaceInfoRepository infos) {
        this.database = database;
        this.infos = infos;
    }

    /** 초성 버튼(ㄱ~ㅎ)이 고르는 이름 범위. 된소리(ㄲ, ㄸ…)는 예사소리 범위에 들어간다. "etc"는 한글이 아닌 이름. */
    static final Map<String, String[]> INITIALS = Map.ofEntries(
            Map.entry("ㄱ", new String[] {"가", "나"}), Map.entry("ㄴ", new String[] {"나", "다"}),
            Map.entry("ㄷ", new String[] {"다", "라"}), Map.entry("ㄹ", new String[] {"라", "마"}),
            Map.entry("ㅁ", new String[] {"마", "바"}), Map.entry("ㅂ", new String[] {"바", "사"}),
            Map.entry("ㅅ", new String[] {"사", "아"}), Map.entry("ㅇ", new String[] {"아", "자"}),
            Map.entry("ㅈ", new String[] {"자", "차"}), Map.entry("ㅊ", new String[] {"차", "카"}),
            Map.entry("ㅋ", new String[] {"카", "타"}), Map.entry("ㅌ", new String[] {"타", "파"}),
            Map.entry("ㅍ", new String[] {"파", "하"}), Map.entry("ㅎ", new String[] {"하", "\uD7A4"}));

    /**
     * 업체 목록. 기본은 영업 중인 동물병원 전체를 가나다순으로 한 페이지(50곳)씩 보여 준다.
     *
     * @param initial 이름 첫 글자의 초성(ㄱ~ㅎ), 또는 etc(한글이 아닌 이름)
     * @param info all, with(운영 정보 있음), without(없음)
     * @param includeClosed 폐업·휴업 업체도 보여 줄지
     * @param sort name(가나다순) 또는 verified(최근 확인순)
     */
    @GetMapping
    OperatorPlacePage search(@RequestParam(required = false) String q,
            @RequestParam(required = false) String region1, @RequestParam(required = false) String region2,
            @RequestParam(required = false) String initial,
            @RequestParam(defaultValue = "all") String info,
            @RequestParam(defaultValue = "false") boolean includeClosed,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "0") int page) {
        var keyword = q == null ? "" : q.strip();
        if (keyword.length() > 50 || page < 0 || page > 10_000
                || !List.of("all", "with", "without").contains(info) || !List.of("name", "verified").contains(sort)
                || initial != null && !initial.isBlank() && !initial.equals("etc") && !INITIALS.containsKey(initial)
                || region2 != null && !region2.isBlank() && (region1 == null || region1.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var where = new StringBuilder(" WHERE p.category = 'hospital'");
        var args = new ArrayList<Object>();
        if (!includeClosed) where.append(" AND p.operating = TRUE");
        if (info.equals("with")) where.append(" AND d.place_id IS NOT NULL");
        if (info.equals("without")) where.append(" AND d.place_id IS NULL");
        if (!keyword.isEmpty()) {
            var like = "%" + keyword.replace("\\", "").replace("%", "").replace("_", "") + "%";
            where.append(" AND (LOWER(p.name) LIKE ? OR p.road_address LIKE ? OR p.lot_address LIKE ?)");
            args.addAll(List.of(like.toLowerCase(), like, like));
        }
        if (region1 != null && !region1.isBlank()) {
            where.append(" AND p.region_1 = ?");
            args.add(region1.strip());
            if (region2 != null && !region2.isBlank()) {
                where.append(" AND p.region_2 = ?");
                args.add(region2.strip());
            }
        }
        if (initial != null && !initial.isBlank()) {
            if (initial.equals("etc")) {
                where.append(" AND (p.name < ? OR p.name >= ?)");
                args.addAll(List.of("가", "\uD7A4"));
            } else {
                var range = INITIALS.get(initial);
                where.append(" AND p.name >= ? AND p.name < ?");
                args.addAll(List.of(range[0], range[1]));
            }
        }
        var from = " FROM places p LEFT JOIN place_details d ON d.place_id = p.id" + where;
        var total = database.queryForObject("SELECT COUNT(*)" + from, Integer.class, args.toArray());
        var order = sort.equals("verified")
                ? " ORDER BY CASE WHEN d.verified_on IS NULL THEN 1 ELSE 0 END, d.verified_on DESC, p.name, p.id"
                : " ORDER BY p.name, p.id";
        var pageArgs = new ArrayList<>(args);
        pageArgs.addAll(List.of(PAGE_SIZE, page * PAGE_SIZE));
        var places = database.query("""
                SELECT p.id, p.name, p.road_address, p.lot_address, p.region_1, p.region_2, p.operating,
                       d.verified_on, d.source
                """ + from + order + " LIMIT ? OFFSET ?", (row, n) -> new OperatorPlace(
                row.getObject("id", UUID.class), row.getString("name"),
                address(row.getString("road_address"), row.getString("lot_address")),
                region(row.getString("region_1"), row.getString("region_2")), row.getBoolean("operating"),
                row.getObject("verified_on", LocalDate.class), row.getString("source")), pageArgs.toArray());
        return new OperatorPlacePage(places, total == null ? 0 : total, page, PAGE_SIZE);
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
            @AuthenticationPrincipal OperatorPrincipal operator) {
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

    private static String region(String region1, String region2) {
        if (region1 == null) return null;
        return region2 == null ? region1 : region1 + " " + region2;
    }

    /** @param source 운영 정보가 없으면 null */
    record OperatorPlace(UUID id, String name, String address, String region, boolean operating,
            LocalDate verifiedOn, String source) {}

    /** @param total 조건에 맞는 전체 업체 수 */
    record OperatorPlacePage(List<OperatorPlace> places, int total, int page, int pageSize) {}

    /** @param info 운영 정보가 없으면 null */
    record OperatorPlaceDetail(UUID id, String name, String address, String phone, boolean operating,
            PlaceInfo info) {

        OperatorPlaceDetail withInfo(PlaceInfo value) {
            return new OperatorPlaceDetail(id, name, address, phone, operating, value);
        }
    }
}
