package com.petlifecycle.business;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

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
        return database.query("""
                SELECT b.business_number, b.name, b.categories, b.representative_name, b.opening_date,
                       b.contact_phone, b.address, b.place_id, p.source AS place_source,
                       p.latitude IS NOT NULL AS on_map
                FROM businesses b LEFT JOIN places p ON p.id = b.place_id
                WHERE b.applicant_id = ? AND b.registration_status = 'approved'
                ORDER BY b.name, b.business_number
                """, (row, n) -> new BusinessHome(row.getString("business_number"), row.getString("name"),
                List.of(row.getString("categories").split(",")), row.getString("representative_name"),
                row.getObject("opening_date", LocalDate.class), row.getString("contact_phone"),
                row.getString("address"), row.getObject("place_id", UUID.class),
                PetsaengPlaces.SOURCE.equals(row.getString("place_source")), row.getBoolean("on_map")), member.id());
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
