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
    @Autowired ReservationRepository repository;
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

        var first = business.summary("0000000501", principal(owner));
        assertEquals(1, first.requested());
        assertEquals(1, first.newRequests(), "처음 들어온 요청은 신규 예약");
        assertEquals(0, first.changeRequests());
        assertEquals(1, business.list("0000000501", "new", null, principal(owner)).size());
        assertTrue(business.list("0000000501", "changes", null, principal(owner)).isEmpty());
        var proposed = business.confirm("0000000501", requested.id(),
                new BusinessReservationController.Decision(tomorrowAt(14), null, "2시에 와 주세요"), principal(owner));
        assertEquals("requested", proposed.status(), "다른 시각이면 확정하지 않고 보호자에게 제안한다");
        assertEquals("business", proposed.changedBy());
        assertTrue(business.list("0000000501", "requested", null, principal(owner)).isEmpty(),
                "보호자 답을 기다리는 제안은 업체의 확인할 요청에 없다");
        assertEquals(0, business.summary("0000000501", principal(owner)).requested());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> business.confirm(
                "0000000501", requested.id(), null, principal(owner))).getStatusCode(), "보호자가 수락할 차례");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> guardian.accept(requested.id(), principal(owner))).getStatusCode(), "남의 예약");
        var confirmed = guardian.accept(requested.id(), principal(guardianId));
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
    void guardianChangesGoBackToTheBusinessAndBusinessChangesAreConfirmed() {
        var owner = member("owner6@example.test", "김원장");
        var placeId = place();
        business("0000000506", owner, placeId, "hospital");
        var guardianId = member("guardian6@example.test", "이보호");
        var made = guardian.request(placeId, new GuardianReservationController.ReservationRequest(null, "콩이",
                tomorrowAt(10), null, null, null), principal(guardianId));
        business.confirm("0000000506", made.id(), null, principal(owner));
        assertNull(reservations("0000000506", owner).changedBy(), "같은 시각으로 확정하면 바꾼 것이 아니다");

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> guardian.reschedule(
                made.id(), new GuardianReservationController.Reschedule(tomorrowAt(15), null, "목욕", null),
                principal(guardianId))).getStatusCode(), "병원은 진료·건강검진·예방접종 중에서 고른다");
        var moved = guardian.reschedule(made.id(), new GuardianReservationController.Reschedule(tomorrowAt(15), null,
                "예방접종", "오후로 바꿀게요"), principal(guardianId));
        assertEquals("예방접종", moved.serviceName());
        assertEquals("requested", moved.status(), "보호자가 바꾸면 업체가 다시 확인한다");
        assertEquals("guardian", moved.changedBy());
        var afterMove = business.summary("0000000506", principal(owner));
        assertEquals(0, afterMove.newRequests());
        assertEquals(1, afterMove.changeRequests(), "보호자가 시각을 바꾸면 변경 요청");
        assertEquals(1, business.list("0000000506", "changes", null, principal(owner)).size());
        assertTrue(business.list("0000000506", "new", null, principal(owner)).isEmpty());
        assertEquals(java.util.List.of(guardianId), repository.watchers(made.id()), "업체가 처리하면 예약한 보호자에게 알린다");
        database.update("UPDATE members SET phone_number = '01099998888' WHERE id = ?", guardianId);
        assertEquals("01099998888", repository.find(made.id()).customerPhone(), "보호자가 번호를 바꾸면 업체에도 새 번호가 보인다");
        assertEquals(tomorrowAt(10), moved.previousStartsAt());
        assertEquals("오후로 바꿀게요", moved.requestNote());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class, () -> guardian.reschedule(
                made.id(), new GuardianReservationController.Reschedule(tomorrowAt(16), null, null, null),
                principal(owner))).getStatusCode(), "남의 예약");

        var byBusiness = business.reschedule("0000000506", made.id(),
                new BusinessReservationController.Decision(tomorrowAt(17), null, "5시에 와 주세요"), principal(owner));
        assertEquals("requested", byBusiness.status(), "업체가 바꾸면 보호자가 수락해야 확정된다");
        assertEquals("business", byBusiness.changedBy());
        assertEquals(tomorrowAt(15), byBusiness.previousStartsAt());
        assertTrue(business.list("0000000506", "upcoming", null, principal(owner)).stream()
                .anyMatch(item -> item.id().equals(made.id())), "업체는 다가오는 예약에서 보호자 확인 중으로 본다");
        assertEquals("confirmed", guardian.accept(made.id(), principal(guardianId)).status());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> guardian.accept(made.id(), principal(guardianId))).getStatusCode(), "두 번 수락할 수 없다");

        guardian.cancel(made.id(), principal(guardianId));
        var summary = business.summary("0000000506", principal(owner));
        assertEquals(1, summary.recentGuardianCancels(), "보호자가 취소하면 업체에 알린다");
        assertEquals(0, summary.requested());
        assertTrue(business.list("0000000506", "past", null, principal(owner)).stream()
                .anyMatch(item -> item.id().equals(made.id())), "보호자 취소는 지난·취소 탭으로");

        // 응답 없이 시각이 지난 요청은 확인할 요청에서 빠지고 지난 예약으로 간다.
        database.update("UPDATE reservations SET status = 'requested', starts_at = ? WHERE id = ?",
                ReservationRepository.now().minusHours(1), made.id());
        assertTrue(business.list("0000000506", "requested", null, principal(owner)).isEmpty());
        assertEquals(0, business.summary("0000000506", principal(owner)).requested());
        assertTrue(business.list("0000000506", "past", null, principal(owner)).stream()
                .anyMatch(item -> item.id().equals(made.id())));
        database.update("UPDATE reservations SET status = 'canceled', starts_at = ? WHERE id = ?",
                tomorrowAt(17), made.id());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> guardian.reschedule(
                made.id(), new GuardianReservationController.Reschedule(tomorrowAt(16), null, null, null),
                principal(guardianId))).getStatusCode(), "취소한 예약은 바꿀 수 없다");
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> business.reschedule(
                "0000000506", made.id(), new BusinessReservationController.Decision(tomorrowAt(16), null, null),
                principal(owner))).getStatusCode());
    }

    private Reservation reservations(String businessNumber, UUID owner) {
        return business.list(businessNumber, "upcoming", null, principal(owner)).getFirst();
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
