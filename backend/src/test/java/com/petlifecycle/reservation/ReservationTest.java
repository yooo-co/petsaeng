package com.petlifecycle.reservation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

import tools.jackson.databind.json.JsonMapper;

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
    @Autowired JsonMapper json;
    @Autowired ShareRangeController ranges;
    @Autowired VisitRecordController records;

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
        assertEquals(1, business.list("0000000501", "new", null, null, principal(owner)).size());
        assertTrue(business.list("0000000501", "changes", null, null, principal(owner)).isEmpty());
        var proposed = business.confirm("0000000501", requested.id(),
                new BusinessReservationController.Decision(tomorrowAt(14), null, "2시에 와 주세요"), principal(owner));
        assertEquals("requested", proposed.status(), "다른 시각이면 확정하지 않고 보호자에게 제안한다");
        assertEquals("business", proposed.changedBy());
        assertTrue(business.list("0000000501", "new", null, null, principal(owner)).isEmpty(),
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
        assertEquals(1, business.list("0000000501", "upcoming", null, null, principal(owner)).size());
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
        assertEquals(2, business.list("0000000503", "past", null, null, principal(owner)).size());
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        assertEquals(2, business.list("0000000503", "past", today.minusMonths(1), null, principal(owner)).size(),
                "최근 1개월(앞으로의 취소 예약도 포함)");
        assertTrue(business.list("0000000503", "past", today.plusDays(10), today.plusDays(20), principal(owner))
                .isEmpty(), "기간을 정하면 그 기간에 잡혔던 예약만");
    }

    @Test
    void businessAddsPhoneAndNaverBookingsThatAreConfirmedRightAway() {
        var owner = member("owner4@example.test", "김원장");
        business("0000000504", owner, place(), "hospital");
        var added = business.add("0000000504", new BusinessReservationController.ManualReservation("naver",
                tomorrowAt(15), null, null, "최다온", "010-5555-6666", "나비", "중성화 상담"), principal(owner));
        assertEquals("confirmed", added.status());
        assertEquals("naver", added.source());
        assertEquals("dog", added.petSpecies(), "수첩 반려동물이 없는 예약은 지금은 강아지로 본다");
        assertNull(added.petId());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> business.add("0000000504",
                new BusinessReservationController.ManualReservation("petsaeng", tomorrowAt(16), null, null, "가", null,
                        null, null), principal(owner))).getStatusCode(), "펫생 경로는 직접 추가할 수 없다");
        var stranger = member("stranger@example.test", "남");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> business.list("0000000504", "upcoming", null, null, principal(stranger))).getStatusCode());

        var day = tomorrowAt(0).toLocalDate();
        assertEquals(1, business.list("0000000504", "upcoming", day, day, principal(owner)).size());
        assertTrue(business.list("0000000504", "upcoming", day.plusDays(1), day.plusDays(1), principal(owner)).isEmpty());
        var moved = business.reschedule("0000000504", added.id(),
                new BusinessReservationController.Decision(tomorrowAt(17), null, null), principal(owner));
        assertEquals("confirmed", moved.status(), "펫생 보호자가 없는 예약은 바꾸면 바로 확정된다");
        assertEquals(tomorrowAt(17), moved.startsAt());
        assertEquals(tomorrowAt(15), moved.previousStartsAt());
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
        assertEquals(1, business.list("0000000506", "changes", null, null, principal(owner)).size());
        assertTrue(business.list("0000000506", "new", null, null, principal(owner)).isEmpty());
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
        assertTrue(business.list("0000000506", "upcoming", null, null, principal(owner)).stream()
                .anyMatch(item -> item.id().equals(made.id())), "업체는 다가오는 예약에서 보호자 확인 중으로 본다");
        assertEquals("confirmed", guardian.accept(made.id(), principal(guardianId)).status());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> guardian.accept(made.id(), principal(guardianId))).getStatusCode(), "두 번 수락할 수 없다");

        var agreed = business.reschedule("0000000506", made.id(),
                new BusinessReservationController.Decision(tomorrowAt(18), null, "통화한 대로 6시예요", true),
                principal(owner));
        assertEquals("confirmed", agreed.status(), "보호자와 이미 정한 시각이면 수락 없이 바로 확정된다");
        assertEquals(tomorrowAt(18), agreed.startsAt());
        assertEquals(tomorrowAt(17), agreed.previousStartsAt());

        guardian.cancel(made.id(), principal(guardianId));
        var summary = business.summary("0000000506", principal(owner));
        assertEquals(1, summary.recentGuardianCancels(), "보호자가 취소하면 업체에 알린다");
        assertEquals(0, summary.requested());
        assertTrue(business.list("0000000506", "past", null, null, principal(owner)).stream()
                .anyMatch(item -> item.id().equals(made.id())), "보호자 취소는 지난·취소 탭으로");

        // 응답 없이 시각이 지난 요청은 확인할 요청에서 빠지고 지난 예약으로 간다.
        database.update("UPDATE reservations SET status = 'requested', starts_at = ? WHERE id = ?",
                ReservationRepository.now().minusHours(1), made.id());
        for (var view : List.of("new", "changes")) {
            assertTrue(business.list("0000000506", view, null, null, principal(owner)).isEmpty());
        }
        assertEquals(0, business.summary("0000000506", principal(owner)).requested());
        assertTrue(business.list("0000000506", "past", null, null, principal(owner)).stream()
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

    @Test
    void fullAndBlockedSlotsCannotBeBooked() {
        var owner = member("owner7@example.test", "김원장");
        var placeId = place();
        business("0000000507", owner, placeId, "hospital");
        var first = member("guardian7@example.test", "이보호");
        var second = member("guardian8@example.test", "박보호");

        guardian.request(placeId, new GuardianReservationController.ReservationRequest(null, "콩이", tomorrowAt(10),
                null, null, null), principal(first));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(null, "나비", tomorrowAt(10).plusMinutes(10),
                        null, null, null), principal(second))).getStatusCode(), "확인 중인 요청도 자리를 차지한다(30분 칸에 1건)");
        var day = tomorrowAt(0).toLocalDate();
        var slots = guardian.availability(placeId, day).slots();
        assertEquals("full", slot(slots, 10, 0));
        assertEquals("open", slot(slots, 10, 30));
        assertEquals(36, slots.size(), "운영시간 정보가 없으면 06:00~23:30");

        business.saveSettings("0000000507", new BusinessReservationController.SettingsInput(60, 2), principal(owner));
        var later = guardian.request(placeId, new GuardianReservationController.ReservationRequest(null, "나비",
                tomorrowAt(10).plusMinutes(30), null, null, null), principal(second));
        assertEquals("requested", later.status(), "한 칸에 2건이면 같은 시간대에 하나 더 받는다");
        assertEquals("full", slot(guardian.availability(placeId, day).slots(), 10, 0));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> business.add("0000000507",
                new BusinessReservationController.ManualReservation("phone", tomorrowAt(10), null, null, "최", null,
                        null, null), principal(owner))).getStatusCode(), "업체가 직접 넣어도 다 찬 칸은 막는다");
        assertEquals("open", slot(guardian.myAvailability(later.id(), day, principal(second)).slots(), 10, 0),
                "시각을 바꿀 때는 내 자리를 빈 것으로 본다");

        business.saveDay("0000000507", day, new BusinessReservationController.DayClosure(false,
                List.of(java.time.LocalTime.of(14, 0), java.time.LocalTime.of(15, 0)), "수술"), principal(owner));
        assertEquals("blocked", slot(guardian.availability(placeId, day).slots(), 15, 0));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(null, "콩이", tomorrowAt(15), null, null, null),
                principal(first))).getStatusCode(), "막은 시간");
        assertEquals(1, business.blocks("0000000507", day, day, principal(owner)).size());
        business.saveDay("0000000507", day, new BusinessReservationController.DayClosure(false, List.of(), null),
                principal(owner));
        assertEquals("open", slot(guardian.availability(placeId, day).slots(), 15, 0));

        // 진료 일정 달력: 하루의 휴진을 고른 칸으로 저장한다. 이어진 칸은 한 구간으로 합친다.
        var saved = business.saveDay("0000000507", day, new BusinessReservationController.DayClosure(false,
                List.of(java.time.LocalTime.of(15, 0), java.time.LocalTime.of(14, 0), java.time.LocalTime.of(18, 0)),
                " 학회 "), principal(owner));
        assertEquals(2, saved.size(), "14~16시와 18~19시");
        assertEquals(tomorrowAt(16), saved.getFirst().endsAt());
        assertEquals("학회", saved.getFirst().note());
        assertEquals("blocked", slot(guardian.availability(placeId, day).slots(), 14, 0));
        assertEquals(2, business.blocks("0000000507", day, day, principal(owner)).size());
        var whole = business.saveDay("0000000507", day, new BusinessReservationController.DayClosure(true, null, null),
                principal(owner));
        assertEquals(1, whole.size(), "하루 종일이면 그날 휴진을 하나로 바꾼다");
        assertTrue(guardian.availability(placeId, day).slots().stream().allMatch(s -> s.state().equals("blocked")));
        assertTrue(business.saveDay("0000000507", day, new BusinessReservationController.DayClosure(false, List.of(),
                null), principal(owner)).isEmpty(), "고른 칸이 없으면 그날 휴진을 모두 푼다");
        assertEquals(2, guardian.availability(placeId, day).slots().stream().filter(s -> s.time().getHour() == 10)
                .findFirst().orElseThrow().booked(), "칸마다 들어온 예약 수");

        // 운영시간이 있으면 그 밖(휴게시간 포함)은 칸이 없고 요청도 받지 않는다.
        database.update("""
                INSERT INTO place_details (place_id, source, verified_on, updated_by_member, updated_at)
                VALUES (?, 'business', CURRENT_DATE, ?, CURRENT_TIMESTAMP)
                """, placeId, owner);
        database.update("""
                INSERT INTO place_hours (place_id, day_of_week, opens, closes, break_starts, break_ends)
                VALUES (?, ?, '09:00', '18:00', '13:00', '14:00')
                """, placeId, day.getDayOfWeek().getValue());
        var hours = guardian.availability(placeId, day);
        assertEquals(List.of(day.getDayOfWeek().getValue()), hours.openDays());
        assertEquals(8, hours.slots().size(), "09~13시, 14~18시를 1시간 칸으로");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(null, "콩이", tomorrowAt(13), null, null, null),
                principal(first))).getStatusCode(), "휴게시간");
        assertTrue(guardian.availability(placeId, day.plusDays(1)).slots().isEmpty(), "쉬는 요일");
    }

    private static String slot(List<ReservationSlots.Slot> slots, int hour, int minute) {
        return slots.stream().filter(slot -> slot.time().equals(java.time.LocalTime.of(hour, minute))).findFirst()
                .map(ReservationSlots.Slot::state).orElse("none");
    }

    private Reservation reservations(String businessNumber, UUID owner) {
        return business.list(businessNumber, "upcoming", null, null, principal(owner)).getFirst();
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

    @Test
    void guardiansRequestDogsAndBusinessesAddAnySpecies() {
        var owner = member("species-owner@example.test", "김원장");
        var placeId = place();
        business("0000000519", owner, placeId, "hospital");
        var guardianId = member("species-guardian@example.test", "이보호");

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(null, "나비", tomorrowAt(10), null, null, null,
                        "cat", null), principal(guardianId))).getStatusCode(), "보호자는 지금 강아지만 요청할 수 있다");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> guardian.request(placeId,
                new GuardianReservationController.ReservationRequest(null, "콩이", tomorrowAt(10), null, null, null,
                        null, null), principal(guardianId))).getStatusCode(), "종은 꼭 고른다");
        var dog = guardian.request(placeId, new GuardianReservationController.ReservationRequest(null, "콩이",
                tomorrowAt(10), null, null, null, "dog", "무시"), principal(guardianId));
        assertEquals("dog", dog.petSpecies());
        assertNull(dog.petSpeciesNote(), "기타가 아니면 적은 이름은 남기지 않는다");

        var rabbit = business.add("0000000519", new BusinessReservationController.ManualReservation("phone",
                tomorrowAt(11), null, null, "최", null, "토토", null, "rabbit", null), principal(owner));
        assertEquals("rabbit", rabbit.petSpecies(), "업체는 모든 종을 넣을 수 있다");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> business.add("0000000519",
                new BusinessReservationController.ManualReservation("phone", tomorrowAt(12), null, null, "최", null,
                        "가시", null, "other", " "), principal(owner))).getStatusCode(), "기타면 어떤 동물인지 적는다");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> business.add("0000000519",
                new BusinessReservationController.ManualReservation("phone", tomorrowAt(12), null, null, "최", null,
                        "가시", null, "dragon", null), principal(owner))).getStatusCode(), "모르는 종");
        var hedgehog = business.add("0000000519", new BusinessReservationController.ManualReservation("phone",
                tomorrowAt(12), null, null, "최", null, "가시", null, "other", "고슴도치"), principal(owner));
        assertEquals("other", hedgehog.petSpecies());
        assertEquals("고슴도치", hedgehog.petSpeciesNote());
    }

    /** 화면은 확정할 때 빈 본문을 보낸다. 값이 빠졌다고 읽지 못하면 확정·거절·취소가 모두 막힌다. */
    @Test
    void decisionsCanBeReadWithoutTheAgreedFlag() {
        assertNull(json.readValue("{}", BusinessReservationController.Decision.class).agreed());
        assertEquals("휴진", json.readValue("{\"note\":\"휴진\"}", BusinessReservationController.Decision.class).note());
    }

    @Test
    void businessSeesOnlyWhatTheGuardianSharedAndOnlyWhileItIsNeeded() {
        var owner = member("share-owner@example.test", "김원장");
        var placeId = place();
        business("0000000521", owner, placeId, "hospital");
        var guardianId = member("share-guardian@example.test", "이보호");
        var pet = pet(guardianId, "콩이");
        careNote(pet, "allergy", "닭고기");
        careNote(pet, "other", "사적인 이야기");
        record(pet, "vaccine", "광견병");
        record(pet, "medical", "다른 병원 진료");

        var made = guardian.request(placeId, sharing(pet, List.of("vaccine", "profile", "allergy")), principal(guardianId));
        assertEquals(List.of("profile", "allergy", "vaccine"), made.sharedItems());
        assertEquals("waiting", made.petInfo());
        assertHidden(() -> business.pet("0000000521", made.id(), principal(owner)), "확정 전에는 볼 수 없다");

        business.confirm("0000000521", made.id(), null, principal(owner));
        var after = business.pet("0000000521", made.id(), principal(owner));
        assertEquals(List.of("닭고기"), after.careNotes().stream().map(PetSharing.Note::content).toList(), "고르지 않은 종류는 뺀다");
        assertEquals(List.of("광견병"), after.records().stream().map(PetSharing.Entry::title).toList());
        assertNull(after.registrationNumber());
        assertNull(after.weight(), "고르지 않은 몸무게는 보내지 않는다");
        assertHidden(() -> business.pet("0000000521", made.id(), principal(guardianId)), "업체 계정이 아니면 볼 수 없다");

        visitedDaysAgo(made.id(), 7);
        assertEquals("콩이", business.pet("0000000521", made.id(), principal(owner)).name());
        visitedDaysAgo(made.id(), 8);
        assertHidden(() -> business.pet("0000000521", made.id(), principal(owner)), "방문하고 7일이 지나면 볼 수 없다");
        visitedDaysAgo(made.id(), -1);

        guardian.share(made.id(), new GuardianReservationController.Sharing(List.of()), principal(guardianId));
        assertHidden(() -> business.pet("0000000521", made.id(), principal(owner)), "멈추면 바로 볼 수 없다");
        guardian.share(made.id(), new GuardianReservationController.Sharing(List.of("allergy")), principal(guardianId));
        assertEquals(List.of("allergy"), business.pet("0000000521", made.id(), principal(owner)).items());
        weight(pet, "5.20", LocalDate.of(2026, 1, 2));
        weight(pet, "5.40", LocalDate.of(2026, 2, 2));
        guardian.share(made.id(), new GuardianReservationController.Sharing(List.of("weight")), principal(guardianId));
        assertEquals(LocalDate.of(2026, 2, 2), business.pet("0000000521", made.id(), principal(owner)).weight().date(),
                "가장 최근 몸무게만 보여 준다");
        guardian.cancel(made.id(), principal(guardianId));
        assertHidden(() -> business.pet("0000000521", made.id(), principal(owner)), "취소하면 볼 수 없다");
    }

    @Test
    void onlyFamilyWhoManageThePetCanShareIt() {
        var owner = member("share-owner2@example.test", "김원장");
        var placeId = place();
        business("0000000522", owner, placeId, "hospital");
        var pet = pet(member("share-main@example.test", "주인"), "콩이");
        var reader = member("share-reader@example.test", "가족");
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, FALSE)", pet, reader);

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> guardian.request(placeId, sharing(pet, List.of("profile")), principal(reader))).getStatusCode());
        assertEquals("none", guardian.request(placeId, sharing(pet, null), principal(reader)).petInfo());
    }

    @Test
    void shareRangeIsKeptPerMemberAndDoesNotTouchBookings() {
        var owner = member("range-owner@example.test", "김원장");
        var placeId = place();
        business("0000000523", owner, placeId, "hospital");
        var guardianId = member("range-guardian@example.test", "이보호");
        var pet = pet(guardianId, "콩이");
        var made = guardian.request(placeId, sharing(pet, List.of("profile")), principal(guardianId));

        assertEquals(List.of("profile", "weight", "allergy", "health", "behavior", "vaccine"),
                ranges.ranges(principal(guardianId)).get("hospital"), "정한 적이 없으면 처음 값");
        ranges.save("hospital", new ShareRangeController.Range(List.of("medical", "profile")), principal(guardianId));
        assertEquals(List.of("profile", "medical"), ranges.ranges(principal(guardianId)).get("hospital"));
        ranges.save("hospital", new ShareRangeController.Range(List.of()), principal(guardianId));
        assertEquals(List.of(), ranges.ranges(principal(guardianId)).get("hospital"), "모두 꺼 둘 수 있다");
        assertEquals(6, ranges.ranges(principal(owner)).get("hospital").size(), "다른 회원은 그대로");
        assertEquals(List.of("profile"), repository.find(made.id()).sharedItems(), "이미 동의한 예약은 바뀌지 않는다");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> ranges.save("hospital",
                new ShareRangeController.Range(List.of("unknown")), principal(guardianId))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class, () -> ranges.save("grooming",
                new ShareRangeController.Range(List.of("profile")), principal(guardianId))).getStatusCode());
    }

    @Test
    void businessLeavesVisitRecordsInTheGuardiansNotebook() {
        var owner = member("record-owner@example.test", "김원장");
        var placeId = place();
        business("0000000524", owner, placeId, "hospital");
        var guardianId = member("record-guardian@example.test", "이보호");
        var pet = pet(guardianId, "콩이");
        var visit = guardian.request(placeId, sharing(pet, List.of("medical")), principal(guardianId)).id();
        business.confirm("0000000524", visit, null, principal(owner));
        var input = new VisitRecordController.RecordInput("medical", " 다리 진료 ", "이상 없음", "산책을 쉬어 주세요");

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> records.add("0000000524", visit, input, principal(owner))).getStatusCode(), "아직 오지 않은 방문");
        visitedDaysAgo(visit, 3);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> records.add("0000000524", visit, input, principal(guardianId))).getStatusCode(), "업체 계정이 아님");
        assertEquals(1, business.summary("0000000524", principal(owner)).toRecord());
        var sent = records.add("0000000524", visit, input, principal(owner)).getFirst();
        assertEquals(0, business.summary("0000000524", principal(owner)).toRecord(), "보낸 방문은 세지 않는다");
        assertEquals("다리 진료", sent.title());
        assertEquals(ReservationRepository.now().toLocalDate().minusDays(3), sent.date(), "방문한 날의 기록");
        assertEquals(1, repository.find(visit).visitRecords());

        var shared = business.pet("0000000524", visit, principal(owner)).records().getFirst();
        assertTrue(shared.byBusiness());
        assertEquals("산책을 쉬어 주세요", shared.careGuide());

        var fixed = records.update("0000000524", visit, sent.id(),
                new VisitRecordController.RecordInput("checkup", "뒷다리 진료", null, null), principal(owner)).getFirst();
        assertEquals("뒷다리 진료", fixed.title());
        assertNull(fixed.careGuide());
        assertEquals("checkup", business.pet("0000000524", visit, principal(owner)).records().getFirst().category(),
                "건강검진 기록은 진료 기록과 함께 공유된다");

        // 없어진 기록은 고칠 수 없다.
        database.update("DELETE FROM pet_notebook_entries WHERE id = ?", sent.id());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> records.update("0000000524", visit, sent.id(), input, principal(owner))).getStatusCode());
        visitedDaysAgo(visit, 31);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> records.add("0000000524", visit, input, principal(owner))).getStatusCode(), "방문하고 30일이 지남");
        visitedDaysAgo(visit, 3);
        database.update("UPDATE pets SET owner_id = ? WHERE id = ?", owner, pet);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> records.add("0000000524", visit, input, principal(owner))).getStatusCode(), "보호자가 바뀐 반려동물");
        assertEquals(0, business.summary("0000000524", principal(owner)).toRecord());
    }

    private GuardianReservationController.ReservationRequest sharing(UUID pet, List<String> items) {
        return new GuardianReservationController.ReservationRequest(pet, null, tomorrowAt(10), null, null, null, "dog", null, items);
    }

    private static void assertHidden(org.junit.jupiter.api.function.Executable read, String reason) {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class, read).getStatusCode(), reason);
    }

    private void visitedDaysAgo(UUID reservation, int days) {
        database.update("UPDATE reservations SET starts_at = ? WHERE id = ?",
                ReservationRepository.now().toLocalDate().minusDays(days).atTime(10, 0), reservation);
    }

    private void careNote(UUID pet, String category, String content) {
        database.update("INSERT INTO pet_care_notes (id, pet_id, category, content, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), pet, category, content);
    }

    private void record(UUID pet, String category, String title) {
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date)
                VALUES (?, ?, 'record', ?, ?, '', ?)
                """, UUID.randomUUID(), pet, category, title, LocalDate.of(2026, 1, 2));
    }

    private void weight(UUID pet, String kg, LocalDate date) {
        database.update("INSERT INTO pet_weights (id, pet_id, weight_kg, measured_on) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), pet, new java.math.BigDecimal(kg), date);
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
