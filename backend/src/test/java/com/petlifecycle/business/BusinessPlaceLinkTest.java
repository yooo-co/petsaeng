package com.petlifecycle.business;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.TestOperators;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 동물병원이 가입할 때 고른 공공데이터 병원을 운영자가 비교하고, 승인하면 연결된다. */
@SpringBootTest
@Transactional
class BusinessPlaceLinkTest {

    @Autowired JdbcTemplate database;
    @Autowired BusinessReviewController review;

    @Test
    void comparesTheChosenHospitalAndLinksItOnApproval() {
        var place = place("굿모닝 동물병원", "서울특별시 강남구 학동로 413 (논현동)", "02-512-1234", true);
        application("0000000101", "굿모닝동물병원", "서울 강남구 학동로 413, 2층", "02-512-1234", place, "pending_review");

        var detail = review.detail("0000000101");
        assertEquals("굿모닝 동물병원", detail.place().name());
        assertEquals(new PlaceLinks.Match(true, true, true), detail.placeMatch());
        assertFalse(detail.placeTakenByOther());

        review.decide("0000000101", new BusinessReviewController.Decision("approved", null), TestOperators.any(database));
        assertEquals(1, database.queryForObject("""
                SELECT COUNT(*) FROM businesses WHERE place_id = ? AND registration_status = 'approved'
                """, Integer.class, place));
    }

    @Test
    void aHospitalCanBelongToOnlyOneBusiness() {
        var place = place("하늘 동물병원", "부산광역시 해운대구 센텀로 1", null, true);
        var closed = place("닫힌 동물병원", "부산광역시 해운대구 센텀로 2", null, false);
        assertDoesNotThrow(() -> PlaceLinks.requireLinkable(database, place));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> PlaceLinks.requireLinkable(database, closed)).getStatusCode());

        application("0000000102", "하늘동물병원", "부산 해운대구 센텀로 1", "051-000-0000", place, "rejected");
        assertDoesNotThrow(() -> PlaceLinks.requireLinkable(database, place), "반려된 신청은 막지 않는다");
        application("0000000103", "하늘동물병원", "부산 해운대구 센텀로 1", "051-000-0000", place, "approved");
        assertThrows(PlaceLinks.PlaceAlreadyLinked.class, () -> PlaceLinks.requireLinkable(database, place));

        // 그 사이 같은 병원으로 들어온 다른 신청은 승인할 수 없다
        application("0000000104", "하늘 동물병원", "부산 해운대구 센텀로 1", "051-000-0000", place, "pending_review");
        assertTrue(review.detail("0000000104").placeTakenByOther());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> review.decide(
                "0000000104", new BusinessReviewController.Decision("approved", null), TestOperators.any(database)))
                .getStatusCode());
        assertNull(review.detail("0000000102").placeMatch().phone(), "공공데이터에 전화번호가 없으면 비교하지 않는다");
    }

    @Test
    void operatorsSeeTheUploadedBusinessRegistration() {
        application("0000000105", "새 동물병원", "서울 강남구 테헤란로 1", "02-123-4567", null, "pending_review");
        assertNull(review.detail("0000000105").document());
        var png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        var document = BusinessDocuments.read(new MockMultipartFile("businessRegistration", "등록증.png", "image/png", png));
        BusinessDocuments.save(database, "0000000105", document);

        var info = review.detail("0000000105").document();
        assertEquals("등록증.png", info.fileName());
        assertEquals("image/png", info.contentType());
        var response = review.document("0000000105");
        assertEquals("image/png", response.getHeaders().getContentType().toString());
        assertArrayEquals(png, response.getBody());
        assertThrows(BusinessDocuments.InvalidDocument.class, () -> BusinessDocuments.read(
                new MockMultipartFile("businessRegistration", "등록증.pdf", "application/pdf", "not a pdf".getBytes())));
    }

    @Test
    void matchHintsCompareNameAddressAndPhoneLoosely() {
        var place = new PlaceLinks.LinkedPlace(UUID.randomUUID(), "웰니스 펫 클리닉", "경기도 파주시 문산읍 통일로 12",
                "경기도 파주시 문산읍 선유리 100-3", "031-111-2222", true);
        assertEquals(new PlaceLinks.Match(true, true, false),
                PlaceLinks.match("웰니스펫클리닉", "경기 파주시 문산읍 선유리 100-3", "031-999-9999", place));
        assertEquals(new PlaceLinks.Match(false, false, true),
                PlaceLinks.match("다른 병원", "경기 파주시 통일로 99", "0311112222", place));
    }

    private UUID place(String name, String roadAddress, String phone, boolean operating) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO places (id, category, source, source_id, name, road_address, phone, latitude, longitude,
                    operating, synced_at)
                VALUES (?, 'hospital', 'test', ?, ?, ?, ?, 37.5, 127.0, ?, CURRENT_TIMESTAMP)
                """, id, id.toString(), name, roadAddress, phone, operating);
        return id;
    }

    private void application(String businessNumber, String name, String address, String phone, UUID place,
            String status) {
        var member = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, '대표', ?, '01000000000')
                """, member, businessNumber + "@example.test", member.toString().replace("-", "").repeat(2),
                LocalDate.of(1980, 1, 1));
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, place_id, registration_status)
                VALUES (?, ?, ?, '대표', ?, ?, ?, 'hospital', ?, ?)
                """, businessNumber, member, name, LocalDate.of(2020, 1, 1), phone, address, place, status);
    }
}
