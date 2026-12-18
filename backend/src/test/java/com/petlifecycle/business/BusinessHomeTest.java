package com.petlifecycle.business;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.petlifecycle.security.MemberPrincipal;
import com.petlifecycle.security.TestOperators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 목록에 없는 병원이 승인되면 펫생이 병원을 직접 올리고, 업체 홈에서 그 병원을 본다. */
@SpringBootTest
@Transactional
class BusinessHomeTest {

    @Autowired JdbcTemplate database;
    @Autowired BusinessReviewController review;
    @Autowired BusinessHomeController home;

    @Test
    void approvingAnUnlistedHospitalPutsItOnTheMap() {
        var member = application("0000000201", "새로 연 동물병원", "서울특별시 마포구 월드컵북로 400 1층", "hospital");
        review.decide("0000000201", new BusinessReviewController.Decision("approved", null, 37.5794, 126.8894),
                TestOperators.any(database));

        var mine = home.businesses(principal(member));
        assertEquals(1, mine.size());
        var business = mine.getFirst();
        assertTrue(business.petsaengPlace());
        assertTrue(business.onMap());
        var place = database.queryForMap("SELECT * FROM places WHERE id = ?", business.placeId());
        assertEquals("petsaeng", place.get("source"));
        assertEquals("0000000201", place.get("source_id"));
        assertEquals("새로 연 동물병원", place.get("name"));
        assertEquals("서울특별시", place.get("region_1"));
        assertEquals("마포구", place.get("region_2"));
        assertEquals(true, place.get("operating"));
    }

    @Test
    void placesWithoutCoordinatesStayOffTheMapAndOtherTypesGetNoPlace() {
        var hospital = application("0000000202", "좌표 없는 동물병원", "경기도 파주시 문산읍 통일로 12", "hospital");
        review.decide("0000000202", new BusinessReviewController.Decision("approved", null),
                TestOperators.any(database));
        var business = home.businesses(principal(hospital)).getFirst();
        assertFalse(business.onMap());

        var groomer = application("0000000203", "멍멍 미용실", "서울특별시 강남구 학동로 1", "grooming");
        review.decide("0000000203", new BusinessReviewController.Decision("approved", null),
                TestOperators.any(database));
        assertNull(home.businesses(principal(groomer)).getFirst().placeId());
    }

    @Test
    void onlyApprovedBusinessesShowUp() {
        var member = application("0000000204", "심사 중 동물병원", "서울특별시 강남구 학동로 2", "hospital");
        assertTrue(home.businesses(principal(member)).isEmpty());
    }

    private static MemberPrincipal principal(UUID member) {
        return new MemberPrincipal(member, "home@example.test", "unused");
    }

    private UUID application(String businessNumber, String name, String address, String category) {
        var member = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, '대표', ?, '01000000000')
                """, member, businessNumber + "@example.test", member.toString().replace("-", "").repeat(2),
                LocalDate.of(1980, 1, 1));
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status)
                VALUES (?, ?, ?, '대표', ?, '02-000-0000', ?, ?, 'pending_review')
                """, businessNumber, member, name, LocalDate.of(2026, 1, 1), address, category);
        return member;
    }
}
