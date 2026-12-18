package com.petlifecycle.place;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
public class OperatorPlaceController {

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
     * @param petsaengOnly 펫생이 직접 등록한 병원(공공데이터 목록에 없던 병원)만
     */
    @GetMapping
    OperatorPlacePage search(@RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "region1", required = false) String region1, @RequestParam(name = "region2", required = false) String region2,
            @RequestParam(name = "initial", required = false) String initial,
            @RequestParam(name = "info", defaultValue = "all") String info,
            @RequestParam(defaultValue = "false") boolean includeClosed,
            @RequestParam(name = "sort", defaultValue = "name") String sort,
            @RequestParam(defaultValue = "false") boolean petsaengOnly,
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
        if (petsaengOnly) {
            where.append(" AND p.source = ?");
            args.add(PetsaengPlaces.SOURCE);
        }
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
                       p.source AS origin, d.verified_on, d.source
                """ + from + order + " LIMIT ? OFFSET ?", (row, n) -> new OperatorPlace(
                row.getObject("id", UUID.class), row.getString("name"),
                address(row.getString("road_address"), row.getString("lot_address")),
                region(row.getString("region_1"), row.getString("region_2")), row.getBoolean("operating"),
                row.getObject("verified_on", LocalDate.class), row.getString("source"),
                PetsaengPlaces.SOURCE.equals(row.getString("origin"))), pageArgs.toArray());
        return new OperatorPlacePage(places, total == null ? 0 : total, page, PAGE_SIZE);
    }

    @GetMapping("/{id}")
    OperatorPlaceDetail detail(@PathVariable("id") UUID id) {
        var place = database.query("""
                SELECT p.id, p.name, p.road_address, p.lot_address, p.phone, p.operating, p.source,
                       (SELECT b.name FROM businesses b WHERE b.place_id = p.id AND b.registration_status = 'approved'
                        ORDER BY b.business_number LIMIT 1) AS partner_name
                FROM places p WHERE p.id = ?
                """, (row, n) -> new OperatorPlaceDetail(row.getObject("id", UUID.class), row.getString("name"),
                address(row.getString("road_address"), row.getString("lot_address")), row.getString("phone"),
                row.getBoolean("operating"), PetsaengPlaces.SOURCE.equals(row.getString("source")),
                row.getString("partner_name"), null), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return place.withInfo(infos.find(id));
    }

    @PutMapping("/{id}/info")
    OperatorPlaceDetail save(@PathVariable("id") UUID id, @RequestBody PlaceInfoInput input,
            @AuthenticationPrincipal OperatorPrincipal operator) {
        var exists = database.queryForObject("SELECT COUNT(*) FROM places WHERE id = ?", Integer.class, id);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        infos.saveByOperator(id, input.validated(infos.today()), operator.id());
        return detail(id);
    }

    /** 펫생이 직접 등록한 병원을 공공데이터에 새로 올라온 같은 병원으로 합친다. 업체 연결과 운영 정보가 옮겨 간다. */
    @PostMapping("/{id}/merge")
    @Transactional
    OperatorPlaceDetail merge(@PathVariable("id") UUID id, @RequestBody MergeRequest request) {
        if (request == null || request.into() == null || request.into().equals(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PetsaengPlaces.merge(database, id, request.into());
        return detail(request.into());
    }

    @DeleteMapping("/{id}/info")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable("id") UUID id) {
        if (!infos.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static String address(String road, String lot) {
        return road != null ? road : lot;
    }

    private static String region(String region1, String region2) {
        if (region1 == null) return null;
        return region2 == null ? region1 : region1 + " " + region2;
    }

    /**
     * @param source 운영 정보가 없으면 null
     * @param petsaeng 공공데이터가 아니라 펫생이 직접 등록한 병원인지
     */
    record OperatorPlace(UUID id, String name, String address, String region, boolean operating,
            LocalDate verifiedOn, String source, boolean petsaeng) {}

    record MergeRequest(UUID into) {}

    /** @param total 조건에 맞는 전체 업체 수 */
    record OperatorPlacePage(List<OperatorPlace> places, int total, int page, int pageSize) {}

    /**
     * @param petsaeng 펫생이 직접 등록한 병원인지(공공데이터 병원과 합칠 수 있다)
     * @param partnerName 이 병원과 연결된 승인 업체. 없으면 null
     * @param info 운영 정보가 없으면 null
     */
    record OperatorPlaceDetail(UUID id, String name, String address, String phone, boolean operating,
            boolean petsaeng, String partnerName, PlaceInfo info) {

        OperatorPlaceDetail withInfo(PlaceInfo value) {
            return new OperatorPlaceDetail(id, name, address, phone, operating, petsaeng, partnerName, value);
        }
    }
}
