package com.petlifecycle.business;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.place.PetsaengPlaces;
import com.petlifecycle.security.MemberPrincipal;

/** 업체 홈: 내가 신청해 승인받은 업체들의 기본 정보 */
@RestController
class BusinessHomeController {

    private final JdbcTemplate database;

    BusinessHomeController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/api/me/businesses")
    List<BusinessHome> businesses(@AuthenticationPrincipal MemberPrincipal member) {
        return find(member, null);
    }

    /**
     * 업체가 직접 바꿀 수 있는 연락처. 업체명·대표자·사업자번호는 심사받은 정보라 여기서 바꾸지 않는다.
     *
     * @param latitude 주소를 바꿨을 때 화면이 주소로 찾은 좌표. 펫생이 직접 등록한 병원의 지도 위치에 쓴다
     */
    record ContactChange(String contactPhone, String address, Double latitude, Double longitude) {}

    @PutMapping("/api/me/businesses/{businessNumber}/contact")
    @Transactional
    BusinessHome changeContact(@PathVariable("businessNumber") String businessNumber, @RequestBody ContactChange change,
            @AuthenticationPrincipal MemberPrincipal member) {
        var current = find(member, businessNumber).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var phone = change == null || change.contactPhone() == null ? "" : change.contactPhone().strip();
        if (phone.isEmpty() || phone.length() > 30 || !phone.matches("[+0-9() .-]+")
                || phone.replaceAll("[^0-9]", "").length() < 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "업체 전화번호를 확인해 주세요.");
        }
        var address = change.address() == null ? "" : change.address().strip();
        if (address.isEmpty() || address.length() > 250) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사업장 주소를 확인해 주세요.");
        }
        database.update("UPDATE businesses SET contact_phone = ?, address = ? WHERE business_number = ?",
                phone, address, businessNumber);
        if (current.placeId() != null && current.petsaengPlace()) {
            PetsaengPlaces.updateContact(database, current.placeId(), address, phone, change.latitude(),
                    change.longitude());
        }
        return find(member, businessNumber).getFirst();
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var reason = exception.getStatusCode() == HttpStatus.BAD_REQUEST ? exception.getReason() : null;
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", reason == null ? "" : reason));
    }

    /** 내가 신청해 승인받은 업체들. businessNumber를 주면 그 업체만 */
    private List<BusinessHome> find(MemberPrincipal member, String businessNumber) {
        // 앞뒤 SQL과 붙지 않게 줄바꿈으로 감싼다("= ?ORDER BY"는 PostgreSQL이 거부한다).
        var onlyOne = businessNumber == null ? "\n" : "\n  AND b.business_number = ?\n";
        var args = businessNumber == null ? new Object[] {member.id()} : new Object[] {member.id(), businessNumber};
        return database.query("""
                SELECT b.business_number, b.name, b.categories, b.representative_name, b.opening_date,
                       b.contact_phone, b.address, b.place_id, p.source AS place_source,
                       p.latitude IS NOT NULL AS on_map
                FROM businesses b LEFT JOIN places p ON p.id = b.place_id
                WHERE b.applicant_id = ? AND b.registration_status = 'approved'""" + onlyOne + """
                ORDER BY b.name, b.business_number
                """, (row, n) -> new BusinessHome(row.getString("business_number"), row.getString("name"),
                List.of(row.getString("categories").split(",")), row.getString("representative_name"),
                row.getObject("opening_date", LocalDate.class), row.getString("contact_phone"),
                row.getString("address"), row.getObject("place_id", UUID.class),
                PetsaengPlaces.SOURCE.equals(row.getString("place_source")), row.getBoolean("on_map")), args);
    }

    /**
     * @param placeId 업체 찾기에 나오는 병원. 동물병원이 아니면 null(업체 찾기는 지금 병원만 보여 준다)
     * @param petsaengPlace 공공데이터 목록에 없어 펫생이 직접 등록한 병원인지
     * @param onMap 지도 좌표가 있는지
     */
    record BusinessHome(String businessNumber, String name, List<String> categories, String representativeName,
            LocalDate openingDate, String contactPhone, String address, UUID placeId, boolean petsaengPlace,
            boolean onMap) {}
}
