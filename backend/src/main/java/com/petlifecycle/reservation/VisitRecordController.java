package com.petlifecycle.reservation;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 방문 기록: 다녀간 예약에 업체가 한 일과 주의할 점을 적어 보내면 보호자 수첩의 기록으로 저장된다.
 * <ul>
 * <li>펫생으로 예약해 확정됐고 방문 시각이 지난 예약에만, 방문하고 30일까지 보내고 고칠 수 있다.</li>
 * <li>업체는 자기가 그 예약에 쓴 기록만 보고 고친다. 보호자는 고치거나 지울 수 없다.</li>
 * <li>예약한 보호자가 그 반려동물을 더는 관리하지 않으면 보낼 수 없다.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/me/businesses/{businessNumber}/reservations/{id}/records")
class VisitRecordController {

    static final int DAYS_AFTER_VISIT = 30;
    private static final int MAX_PER_VISIT = 10;
    private static final Set<String> CATEGORIES = Set.of("medical", "checkup", "vaccine", "medication", "grooming",
            "other");

    private final JdbcTemplate database;
    private final ReservationRepository reservations;
    private final ReservationEvents events;

    VisitRecordController(JdbcTemplate database, ReservationRepository reservations, ReservationEvents events) {
        this.database = database;
        this.reservations = reservations;
        this.events = events;
    }

    /** 방문 기록을 보내거나 고칠 수 있는 예약인지 */
    static boolean open(String source, String status, LocalDateTime startsAt, UUID petId, LocalDateTime now) {
        return "petsaeng".equals(source) && "confirmed".equals(status) && petId != null && !startsAt.isAfter(now)
                && !now.toLocalDate().isAfter(startsAt.toLocalDate().plusDays(DAYS_AFTER_VISIT));
    }

    /** @param careGuide 집에서 주의할 점. 없으면 null */
    record VisitRecord(UUID id, String category, String title, String notes, String careGuide, LocalDate date) {}

    record RecordInput(String category, String title, String notes, String careGuide) {}

    @GetMapping
    List<VisitRecord> list(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @AuthenticationPrincipal MemberPrincipal member) {
        return written(reservations.ofBusiness(businessNumber, id, member.id()).id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    List<VisitRecord> add(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @RequestBody RecordInput input, @AuthenticationPrincipal MemberPrincipal member) {
        var reservation = writable(businessNumber, id, member);
        var record = check(input);
        if (written(id).size() >= MAX_PER_VISIT) {
            throw ReservationKind.invalid("한 번 방문에 기록은 " + MAX_PER_VISIT + "개까지 보낼 수 있어요.");
        }
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date, reservation_id,
                    written_by, written_at, care_guide)
                VALUES (?, ?, 'record', ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), reservation.petId(), record.category(), record.title(), record.notes(),
                reservation.startsAt().toLocalDate(), id, reservation.businessName(), Timestamp.from(Instant.now()),
                record.careGuide());
        return publish(reservation);
    }

    @PutMapping("/{recordId}")
    @Transactional
    List<VisitRecord> update(@PathVariable("businessNumber") String businessNumber, @PathVariable("id") UUID id,
            @PathVariable("recordId") UUID recordId, @RequestBody RecordInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        var reservation = writable(businessNumber, id, member);
        var record = check(input);
        var changed = database.update("""
                UPDATE pet_notebook_entries SET category = ?, title = ?, notes = ?, care_guide = ?, written_at = ?
                WHERE id = ? AND reservation_id = ? AND written_by IS NOT NULL
                """, record.category(), record.title(), record.notes(), record.careGuide(),
                Timestamp.from(Instant.now()), recordId, id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "없는 기록이에요.");
        return publish(reservation);
    }

    private List<VisitRecord> publish(Reservation reservation) {
        events.publish(reservation.businessNumber(), "updated");
        events.publishToMembers(reservations.watchers(reservation.id()), "recorded");
        return written(reservation.id());
    }

    private List<VisitRecord> written(UUID reservation) {
        return database.query("""
                SELECT id, category, title, notes, care_guide, entry_date FROM pet_notebook_entries
                WHERE reservation_id = ? AND written_by IS NOT NULL ORDER BY written_at, id
                """, (row, n) -> new VisitRecord(row.getObject("id", UUID.class), row.getString("category"),
                        row.getString("title"), row.getString("notes"), row.getString("care_guide"),
                        row.getObject("entry_date", LocalDate.class)), reservation);
    }

    private Reservation writable(String businessNumber, UUID id, MemberPrincipal member) {
        var reservation = reservations.ofBusiness(businessNumber, id, member.id());
        if (reservation.petId() != null && !reservations.guardianManagesPet(id)) {
            throw ReservationKind.invalid("예약한 보호자가 더는 관리하지 않는 반려동물이라 기록을 보낼 수 없어요.");
        }
        if (!reservation.canRecord()) {
            throw ReservationKind.invalid("펫생으로 예약해 다녀간 지 " + DAYS_AFTER_VISIT + "일이 지나지 않은 방문에만 기록을 보낼 수 있어요.");
        }
        return reservation;
    }

    private static RecordInput check(RecordInput input) {
        if (input == null || input.category() == null || !CATEGORIES.contains(input.category())) {
            throw ReservationKind.invalid("한 일을 골라 주세요.");
        }
        var title = GuardianReservationController.clean(input.title(), 100);
        if (title == null) throw ReservationKind.invalid("제목을 써 주세요.");
        var notes = GuardianReservationController.clean(input.notes(), 1000);
        return new RecordInput(input.category(), title, notes == null ? "" : notes,
                GuardianReservationController.clean(input.careGuide(), 500));
    }
}
