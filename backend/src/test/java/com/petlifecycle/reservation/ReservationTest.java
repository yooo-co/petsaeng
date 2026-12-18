package com.petlifecycle.reservation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 보호자가 요청하고 업체가 확정·거절하며, 업체는 다른 경로 예약을 직접 추가해 한곳에서 본다. */
@SpringBootTest
@Transactional
class ReservationTest {

    @Autowired JdbcTemplate database;
    @Autowired GuardianReservationController guardian;
    @Autowired BusinessReservationController business;

    LocalDateTime tomorrowAt(int hour) {
        return ReservationRepository.now().toLocalDate().plusDays(1).atTime(hour, 0);
    }

    @Test
    void guardianRequestsAndBusinessConfirmsWithANewTime() {
        var owner = member("owner@example.test", "김원장");
        var placeId = place();
        business("0000000501", owner, placeId, "hospital");
        var guardianId = member("guardian@example.test", "이보호");
        var pet = pet(guardianId, "콩이");

        var requested = guardian.request(placeId, new GuardianReservationController.ReservationRequest(pet, null,
                tomorrowAt(10), null, null, " 밥을 안 먹어요 "), principal(guardianId));
        assertEquals("requested", requested.status());
        assertEquals("petsaeng", requested.source());
        assertEquals("콩이", requested.petName());
        assertEquals("이보호", requested.customerName());
        assertEquals("밥을 안 먹어요", requested.requestNote());

        assertEquals(1, business.summary("0000000501", principal(owner)).requested());
        var confirmed = business.confirm("0000000501", requested.id(),
                new BusinessReservationController.Decision(tomorrowAt(14), null, "2시에 와 주세요"), principal(owner));
        assertEquals("confirmed", confirmed.status());
        assertEquals(tomorrowAt(14), confirmed.startsAt());
        assertEquals("2시에 와 주세요", confirmed.businessNote());

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> business.confirm(
                "0000000501", requested.id(), null, principal(owner))).getStatusCode(), "두 번 확정할 수 없다");
        assertEquals(1, business.list("0000000501", "upcoming", null, principal(owner)).size());
        assertEquals(1, guardian.mine(principal(guardianId)).size());
    }

    @Test
    void requestsAreCheckedBeforeTheyReachTheBusiness() {
        var owner = member("owner2@example.test", "김원장");
        var placeId = place();
        business("0000000502", owner, placeId, "hospital");
        var guardianId = member("guardian2@example.test", "이보호");
        var someoneElse = member("other@example.test", "남");
        var othersPet = pet(someoneElse, "남의 개");

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(null, "콩이",
                        ReservationRepository.now().minusHours(1), null, null, null), principal(guardianId)))
                .getStatusCode(), "지난 시각");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(othersPet, null, tomorrowAt(9), null, null, null),
                principal(guardianId))).getStatusCode(), "남의 반려동물");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class, () -> guardian.request(place(),
                new GuardianReservationController.ReservationRequest(null, "콩이", tomorrowAt(9), null, null, null),
                principal(guardianId))).getStatusCode(), "펫생에 등록되지 않은 병원");

        var request = new GuardianReservationController.ReservationRequest(null, "콩이", tomorrowAt(9), null, null, null);
        guardian.request(placeId, request, principal(guardianId));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> guardian.request(placeId, request, principal(guardianId))).getStatusCode(), "같은 시각 중복");
    }

    @Test
    void businessDeclinesWithAReasonAndGuardianCancels() {
        var owner = member("owner3@example.test", "김원장");
        var placeId = place();
        business("0000000503", owner, placeId, "hospital");
        var guardianId = member("guardian3@example.test", "이보호");
        var first = guardian.request(placeId, new GuardianReservationController.ReservationRequest(null, "콩이",
                tomorrowAt(9), null, null, null), principal(guardianId));
        var second = guardian.request(placeId, new GuardianReservationController.ReservationRequest(null, "콩이",
                tomorrowAt(11), null, null, null), principal(guardianId));

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> business.decline(
                "0000000503", first.id(), new BusinessReservationController.Decision(null, null, " "),
                principal(owner))).getStatusCode(), "거절 사유는 꼭 쓴다");
        var declined = business.decline("0000000503", first.id(),
                new BusinessReservationController.Decision(null, null, "그날은 휴진이에요"), principal(owner));
        assertEquals("declined", declined.status());

        var canceled = guardian.cancel(second.id(), principal(guardianId));
        assertEquals("canceled", canceled.status());
        assertEquals("guardian", canceled.canceledBy());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> guardian.cancel(second.id(), principal(guardianId))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> guardian.cancel(second.id(), principal(owner))).getStatusCode(), "남의 예약");
        assertEquals(2, business.list("0000000503", "past", null, principal(owner)).size());
    }

    @Test
    void businessAddsPhoneAndNaverBookingsThatAreConfirmedRightAway() {
        var owner = member("owner4@example.test", "김원장");
        business("0000000504", owner, place(), "hospital");
        var added = business.add("0000000504", new BusinessReservationController.ManualReservation("naver",
                tomorrowAt(15), null, null, "최다온", "010-5555-6666", "나비", "중성화 상담"), principal(owner));
        assertEquals("confirmed", added.status());
        assertEquals("naver", added.source());
        assertNull(added.petId());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> business.add("0000000504",
                new BusinessReservationController.ManualReservation("petsaeng", tomorrowAt(16), null, null, "가", null,
                        null, null), principal(owner))).getStatusCode(), "펫생 경로는 직접 추가할 수 없다");
        var stranger = member("stranger@example.test", "남");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> business.list("0000000504", "upcoming", null, principal(stranger))).getStatusCode());

        var day = tomorrowAt(0).toLocalDate();
        assertEquals(1, business.list("0000000504", "upcoming", day, principal(owner)).size());
        assertTrue(business.list("0000000504", "upcoming", day.plusDays(1), principal(owner)).isEmpty());
        var canceled = business.cancel("0000000504", added.id(), null, principal(owner));
        assertEquals("business", canceled.canceledBy());
    }

    @Test
    void hotelsNeedACheckOutDay() {
        var owner = member("owner5@example.test", "김호텔");
        business("0000000505", owner, null, "hotel");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> business.add("0000000505",
                new BusinessReservationController.ManualReservation("phone", tomorrowAt(14), null, null, "이보호", null,
                        "콩이", null), principal(owner))).getStatusCode());
        var stay = business.add("0000000505", new BusinessReservationController.ManualReservation("phone",
                tomorrowAt(14), tomorrowAt(11).plusDays(2), "2박", "이보호", null, "콩이", null), principal(owner));
        assertEquals("hotel", stay.category());
        assertEquals("2박", stay.serviceName());
    }

    private static MemberPrincipal principal(UUID member) {
        return new MemberPrincipal(member, "member@example.test", "unused");
    }

    private UUID member(String email, String name) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, ?, ?, '01000000000')
                """, id, email, id.toString().replace("-", "").repeat(2), name, LocalDate.of(1980, 1, 1));
        return id;
    }

    private UUID pet(UUID owner, String name) {
        var id = UUID.randomUUID();
        database.update("INSERT INTO pets (id, owner_id, name, species) VALUES (?, ?, ?, 'dog')", id, owner, name);
        return id;
    }

    private UUID place() {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO places (id, category, source, source_id, name, road_address, operating, synced_at)
                VALUES (?, 'hospital', 'test', ?, '예약 병원', '서울특별시 강남구 학동로 1', TRUE, CURRENT_TIMESTAMP)
                """, id, id.toString());
        return id;
    }

    private void business(String businessNumber, UUID owner, UUID placeId, String category) {
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, place_id, registration_status)
                VALUES (?, ?, '예약 업체', '대표', ?, '02-000-0000', '주소', ?, ?, 'approved')
                """, businessNumber, owner, LocalDate.of(2020, 1, 1), category, placeId);
    }
}
