package com.petlifecycle.reservation;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 보호자의 예약: 업체 찾기에서 펫생 등록 업체에 예약을 요청하고, 내 예약을 보고 취소한다.
 * 요청은 업체가 확정해야 예약이 된다.
 */
@RestController
class GuardianReservationController {

    static final int MAX_DAYS_AHEAD = 180;

    private final JdbcTemplate database;
    private final ReservationRepository reservations;
    private final ReservationEvents events;
    private final ReservationSlots slots;
    private final PetSharing sharing;

    GuardianReservationController(JdbcTemplate database, ReservationRepository reservations, ReservationEvents events,
            ReservationSlots slots, PetSharing sharing) {
        this.database = database;
        this.reservations = reservations;
        this.events = events;
        this.slots = slots;
        this.sharing = sharing;
    }

    /**
     * @param petId 내 반려동물(가족으로 함께 돌보는 반려동물 포함). 아직 등록하지 않았으면 null이고 petName을 쓴다
     * @param petSpecies 반려동물 종(꼭). 지금은 강아지(dog)만
     * @param petSpeciesNote 종이 other(기타)일 때 어떤 동물인지
     * @param sharedItems 업체에 보여 주기로 동의한 반려동물 정보(PetSharing.ITEMS). 보여 주지 않으면 null이나 빈 목록
     */
    record ReservationRequest(UUID petId, String petName, LocalDateTime startsAt, LocalDateTime endsAt,
            String serviceName, String note, String petSpecies, String petSpeciesNote, List<String> sharedItems) {

        /** 반려동물 정보를 보여 주지 않는 요청 */
        ReservationRequest(UUID petId, String petName, LocalDateTime startsAt, LocalDateTime endsAt,
                String serviceName, String note, String petSpecies, String petSpeciesNote) {
            this(petId, petName, startsAt, endsAt, serviceName, note, petSpecies, petSpeciesNote, null);
        }

        /** 강아지 */
        ReservationRequest(UUID petId, String petName, LocalDateTime startsAt, LocalDateTime endsAt,
                String serviceName, String note) {
            this(petId, petName, startsAt, endsAt, serviceName, note, "dog", null);
        }
    }

    @PostMapping("/api/places/{placeId}/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Reservation request(@PathVariable("placeId") UUID placeId, @RequestBody ReservationRequest request,
            @AuthenticationPrincipal MemberPrincipal member) {
        if (request == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var business = database.query("""
                SELECT business_number, categories FROM businesses
                WHERE place_id = ? AND registration_status = 'approved'
                ORDER BY business_number LIMIT 1
                """, (row, n) -> new String[] {row.getString("business_number"), row.getString("categories")}, placeId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "펫생에 등록된 업체만 예약할 수 있어요."));
        var kind = ReservationKind.of(List.of(business[1].split(",")));
        kind.checkTimes(request.startsAt(), request.endsAt());
        var now = ReservationRepository.now();
        if (!request.startsAt().isAfter(now)) throw ReservationKind.invalid("지난 시각은 예약할 수 없어요.");
        if (request.startsAt().isAfter(now.plusDays(MAX_DAYS_AHEAD))) {
            throw ReservationKind.invalid("예약은 " + MAX_DAYS_AHEAD + "일 안으로만 요청할 수 있어요.");
        }

        var petName = petName(request, member);
        var choice = PetSpecies.check(request.petSpecies(), request.petSpeciesNote(), PetSpecies.GUARDIAN);
        var customer = database.queryForMap("SELECT full_name, phone_number FROM members WHERE id = ?", member.id());
        var duplicate = database.queryForObject("""
                SELECT COUNT(*) FROM reservations
                WHERE business_number = ? AND guardian_id = ? AND starts_at = ? AND status IN ('requested', 'confirmed')
                """, Integer.class, business[0], member.id(), request.startsAt());
        if (duplicate != null && duplicate > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 시각에 이미 요청한 예약이 있어요.");
        }
        slots.check(business[0], kind.category(), request.startsAt(), null, true);
        var made = reservations.insert(new ReservationRepository.NewReservation(business[0], kind.category(), "petsaeng",
                "requested", request.startsAt(), request.endsAt(), kind.service(request.serviceName()), member.id(),
                request.petId(), (String) customer.get("full_name"), (String) customer.get("phone_number"), petName,
                clean(request.note(), 500), choice, sharing.check(request.sharedItems(), request.petId(), member.id())));
        events.publish(business[0], "requested");
        return made;
    }

    /** 예약 요청 화면에서 고를 하루의 칸. 펫생 등록 병원만 */
    @GetMapping("/api/places/{placeId}/availability")
    ReservationSlots.Availability availability(@PathVariable("placeId") UUID placeId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        var business = database.query("""
                SELECT business_number, categories FROM businesses
                WHERE place_id = ? AND registration_status = 'approved'
                ORDER BY business_number LIMIT 1
                """, (row, n) -> new String[] {row.getString("business_number"), row.getString("categories")}, placeId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!ReservationSlots.applies(ReservationKind.of(List.of(business[1].split(","))).category())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return slots.day(business[0], date, null);
    }

    /** 내 예약의 시각을 바꿀 때 고를 하루의 칸. 이 예약이 차지한 자리는 빈 것으로 본다 */
    @GetMapping("/api/me/reservations/{id}/availability")
    ReservationSlots.Availability myAvailability(@PathVariable("id") UUID id,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal MemberPrincipal member) {
        var current = database.query("SELECT business_number, category FROM reservations WHERE id = ? AND guardian_id = ?",
                (row, n) -> new String[] {row.getString(1), row.getString(2)}, id, member.id())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!ReservationSlots.applies(current[1])) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return slots.day(current[0], date, id);
    }

    /** 다가오는 예약을 먼저, 지난 예약은 최근 것부터 */
    @GetMapping("/api/me/reservations")
    List<Reservation> mine(@AuthenticationPrincipal MemberPrincipal member) {
        var now = ReservationRepository.now();
        var upcoming = reservations.query("r.guardian_id = ? AND r.starts_at >= ? ORDER BY r.starts_at", member.id(), now);
        var past = reservations.query("r.guardian_id = ? AND r.starts_at < ? ORDER BY r.starts_at DESC LIMIT 50",
                member.id(), now);
        var all = new java.util.ArrayList<>(upcoming);
        all.addAll(past);
        return all;
    }

    /** 병원이 바꿔 제안한 시각을 수락한다. 수락하면 확정된다. */
    @PostMapping("/api/me/reservations/{id}/accept")
    Reservation accept(@PathVariable("id") UUID id, @AuthenticationPrincipal MemberPrincipal member) {
        var changed = database.update("""
                UPDATE reservations SET status = 'confirmed', updated_at = ?
                WHERE id = ? AND guardian_id = ? AND status = 'requested' AND changed_by = 'business' AND starts_at > ?
                """, Timestamp.from(Instant.now()), id, member.id(), ReservationRepository.now());
        if (changed == 0) {
            var mine = database.queryForObject("SELECT COUNT(*) FROM reservations WHERE id = ? AND guardian_id = ?",
                    Integer.class, id, member.id());
            if (mine == null || mine == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 처리됐거나 지난 예약이에요.");
        }
        var accepted = reservations.find(id);
        events.publish(accepted.businessNumber(), "accepted");
        events.publishToMembers(reservations.watchers(id), "updated");
        return accepted;
    }

    /** 내 예약 소식 연결(SSE). 업체가 확정·거절·시각 변경·취소하면 'reservation' 이벤트가 온다. */
    @GetMapping(value = "/api/me/reservations/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter events(@AuthenticationPrincipal MemberPrincipal member) {
        return events.subscribeMember(member.id());
    }

    /** @param items 업체에 보여 줄 항목 전체. 빈 목록이면 더는 보여 주지 않는다 */
    record Sharing(List<String> items) {}

    /** 예약한 업체에 보여 줄 반려동물 정보를 바꾸거나 멈춘다. 멈추는 것은 언제든 되고, 바로 반영된다. */
    @PutMapping("/api/me/reservations/{id}/sharing")
    @Transactional
    Reservation share(@PathVariable("id") UUID id, @RequestBody Sharing input,
            @AuthenticationPrincipal MemberPrincipal member) {
        if (input == null || input.items() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var mine = database.queryForObject("SELECT COUNT(*) FROM reservations WHERE id = ? AND guardian_id = ?",
                Integer.class, id, member.id());
        if (mine == null || mine == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var current = reservations.find(id);
        if (!input.items().isEmpty() && !PetSharing.open(current)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "끝난 예약이라 정보를 보여 줄 수 없어요.");
        }
        database.update("UPDATE reservations SET shared_items = ?, shared_at = ? WHERE id = ?",
                sharing.check(input.items(), current.petId(), member.id()), Timestamp.from(Instant.now()), id);
        events.publish(current.businessNumber(), "updated");
        return reservations.find(id);
    }

    /** 아직 오지 않은 요청·확정 예약만 취소할 수 있다. */
    @PostMapping("/api/me/reservations/{id}/cancel")
    Reservation cancel(@PathVariable("id") UUID id, @AuthenticationPrincipal MemberPrincipal member) {
        var changed = database.update("""
                UPDATE reservations SET status = 'canceled', canceled_by = 'guardian', updated_at = ?
                WHERE id = ? AND guardian_id = ? AND status IN ('requested', 'confirmed') AND starts_at > ?
                """, Timestamp.from(Instant.now()), id, member.id(), ReservationRepository.now());
        if (changed == 0) {
            var mine = database.queryForObject("SELECT COUNT(*) FROM reservations WHERE id = ? AND guardian_id = ?",
                    Integer.class, id, member.id());
            if (mine == null || mine == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 지났거나 처리된 예약이라 취소할 수 없어요.");
        }
        var canceled = reservations.find(id);
        events.publish(canceled.businessNumber(), "canceled");
        events.publishToMembers(reservations.watchers(id), "updated");
        return canceled;
    }

    /**
     * 예약 시각(과 요청 내용)을 바꾼다. 업체가 다시 확인해야 해서 확정된 예약도 '확인 중'으로 돌아간다.
     *
     * @param serviceName 바꾸지 않으면 null
     * @param note 업체에 남기는 말. 바꾸지 않으면 null
     */
    record Reschedule(LocalDateTime startsAt, LocalDateTime endsAt, String serviceName, String note) {}

    @PostMapping("/api/me/reservations/{id}/reschedule")
    @Transactional
    Reservation reschedule(@PathVariable("id") UUID id, @RequestBody Reschedule input,
            @AuthenticationPrincipal MemberPrincipal member) {
        if (input == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var current = database.query("""
                SELECT business_number, category, status, starts_at FROM reservations
                WHERE id = ? AND guardian_id = ? FOR UPDATE
                """, (row, n) -> new Object[] {row.getString("business_number"), row.getString("category"),
                        row.getString("status"), row.getObject("starts_at", LocalDateTime.class)}, id, member.id())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var now = ReservationRepository.now();
        var status = (String) current[2];
        if (!("requested".equals(status) || "confirmed".equals(status)) || !((LocalDateTime) current[3]).isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 지났거나 처리된 예약이라 바꿀 수 없어요.");
        }
        var kind = ReservationKind.of(List.of((String) current[1]));
        kind.checkTimes(input.startsAt(), input.endsAt());
        var service = kind.service(input.serviceName());
        if (!input.startsAt().isAfter(now)) throw ReservationKind.invalid("지난 시각으로는 바꿀 수 없어요.");
        if (input.startsAt().isAfter(now.plusDays(MAX_DAYS_AHEAD))) {
            throw ReservationKind.invalid("예약은 " + MAX_DAYS_AHEAD + "일 안으로만 요청할 수 있어요.");
        }
        var duplicate = database.queryForObject("""
                SELECT COUNT(*) FROM reservations
                WHERE business_number = ? AND guardian_id = ? AND starts_at = ? AND id <> ?
                  AND status IN ('requested', 'confirmed')
                """, Integer.class, current[0], member.id(), input.startsAt(), id);
        if (duplicate != null && duplicate > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 시각에 이미 요청한 예약이 있어요.");
        }
        slots.check((String) current[0], kind.category(), input.startsAt(), id, true);
        database.update("""
                UPDATE reservations SET status = 'requested', changed_by = 'guardian',
                    previous_starts_at = starts_at, previous_ends_at = ends_at, starts_at = ?, ends_at = ?,
                    service_name = COALESCE(?, service_name), request_note = COALESCE(?, request_note), updated_at = ?
                WHERE id = ?
                """, input.startsAt(), input.endsAt(), service, clean(input.note(), 500),
                Timestamp.from(Instant.now()), id);
        var moved = reservations.find(id);
        events.publish(moved.businessNumber(), "rescheduled");
        events.publishToMembers(reservations.watchers(id), "updated");
        return moved;
    }

    /** 반려동물을 고르면 그 이름을, 아니면 직접 쓴 이름을 쓴다. 남의 반려동물은 고를 수 없다(404). */
    private String petName(ReservationRequest request, MemberPrincipal member) {
        if (request.petId() == null) {
            var name = clean(request.petName(), 60);
            if (name == null) throw ReservationKind.invalid("반려동물을 골라 주세요.");
            return name;
        }
        return database.query("""
                SELECT p.name FROM pets p
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = ?
                WHERE p.id = ? AND (p.owner_id = ? OR f.member_id IS NOT NULL)
                """, (row, n) -> row.getString("name"), member.id(), request.petId(), member.id())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    static String clean(String value, int max) {
        if (value == null || value.isBlank()) return null;
        var stripped = value.strip();
        if (stripped.length() > max) throw ReservationKind.invalid(max + "자까지 쓸 수 있어요.");
        return stripped;
    }
}
