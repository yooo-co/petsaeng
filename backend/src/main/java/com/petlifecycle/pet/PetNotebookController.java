package com.petlifecycle.pet;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 수첩 조회와 기록·일정(추가·수정·삭제), 특이사항은 CareNoteController, 몸무게는 PetWeightController, 중성화 여부·사진은 PetProfileController.
 * 다가오는 일정과 과거 이력에는 업체가 확정한 예약도 함께 보여 준다(예약 표에서 바로 읽어 취소·변경이 곧바로 반영된다).
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetNotebookController {
    private static final Set<String> KINDS = Set.of("record", "schedule");
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final Set<String> CATEGORIES = Set.of("medical", "checkup", "vaccine", "medication", "grooming",
            "other");

    private final JdbcTemplate database;
    private final PetAccess access;
    private final CareNotes careNotes;
    private final PetWeights weights;

    PetNotebookController(JdbcTemplate database, PetAccess access, CareNotes careNotes, PetWeights weights) {
        this.database = database;
        this.access = access;
        this.careNotes = careNotes;
        this.weights = weights;
    }

    @GetMapping
    Notebook list(@AuthenticationPrincipal MemberPrincipal member) {
        var memberId = member.id();
        var careNotes = this.careNotes.visibleTo(memberId);
        var weights = this.weights.visibleTo(memberId);
        var pets = database.query("""
                SELECT p.id, p.name, p.species, p.birth_date, p.owner_id = ? AS owned, p.registration_number,
                       p.sex, p.breed, p.neutered, p.photo_version,
                       (p.owner_id = ? OR COALESCE(family.can_manage_pet, FALSE)) AS can_manage_pet
                FROM pets p
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                ORDER BY p.name, p.id
                """, Pet::map, memberId, memberId, memberId, memberId).stream()
                .map(pet -> pet.with(careNotes.getOrDefault(pet.id(), List.of()),
                        weights.getOrDefault(pet.id(), List.of()))).toList();
        var entries = database.query("""
                SELECT e.id, e.pet_id, e.kind, e.category, e.title, e.notes, e.entry_date, e.reservation_id,
                       e.written_by, e.written_at, e.care_guide
                FROM pet_notebook_entries e JOIN pets p ON p.id = e.pet_id
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                ORDER BY e.entry_date DESC, e.id
                """, Entry::map, memberId, memberId);
        // 확정된 예약(지난 것까지): 내가 한 예약과, 함께 돌보는 반려동물로 다른 가족이 한 예약
        var reservations = database.query("""
                SELECT r.id, r.pet_id, r.pet_name, b.name AS business_name, b.place_id, r.category, r.service_name,
                       r.starts_at, r.ends_at
                FROM reservations r JOIN businesses b ON b.business_number = r.business_number
                WHERE r.status = 'confirmed'
                  AND (r.guardian_id = ? OR r.pet_id IN (
                      SELECT p.id FROM pets p
                      LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                      WHERE p.owner_id = ? OR family.member_id IS NOT NULL))
                ORDER BY r.starts_at
                """, (row, index) -> new ScheduledReservation(row.getObject("id", UUID.class),
                        row.getObject("pet_id", UUID.class), row.getString("pet_name"),
                        row.getString("business_name"), row.getObject("place_id", UUID.class),
                        row.getString("category"), row.getString("service_name"),
                        row.getObject("starts_at", LocalDateTime.class), row.getObject("ends_at", LocalDateTime.class)),
                memberId, memberId, memberId);
        return new Notebook(pets, entries, reservations);
    }

    @PostMapping(value = "/pets/{petId}/entries", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Entry addEntry(@PathVariable("petId") UUID petId, @RequestBody EntryInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        if (input == null || input.kind() == null || !KINDS.contains(input.kind())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        checkEntry(input.kind(), input, null);
        var title = Inputs.required(input.title(), 100);
        var notes = notes(input);
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, petId, input.kind(), input.category(), title, notes, input.date());
        return entry(id, member);
    }

    /**
     * 기록·일정을 고친다. 그 반려동물을 관리할 수 있는 가족이면 누가 적었든 고칠 수 있다.
     * 종류(기록/일정)와 반려동물은 바꾸지 않는다.
     */
    @PutMapping(value = "/entries/{entryId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    Entry updateEntry(@PathVariable("entryId") UUID entryId, @RequestBody EntryInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        var current = entry(entryId, member);
        if (current.writtenBy() != null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "병원이 남긴 기록은 고칠 수 없어요.");
        if (input == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        checkEntry(current.kind(), input, current.date());
        var title = Inputs.required(input.title(), 100);
        var notes = notes(input);
        database.update("""
                UPDATE pet_notebook_entries SET category = ?, title = ?, notes = ?, entry_date = ? WHERE id = ?
                """, input.category(), title, notes, input.date(), entryId);
        return entry(entryId, member);
    }

    /** '했어요': 오늘이거나 지난 일정을 기록으로 바꾼다. 이미 기록이면 그대로 둔다(두 번 눌러도 안전하게). */
    @PostMapping("/entries/{entryId}/complete")
    @Transactional
    Entry completeEntry(@PathVariable("entryId") UUID entryId, @AuthenticationPrincipal MemberPrincipal member) {
        var current = entry(entryId, member);
        if (current.date().isAfter(LocalDate.now(KOREA))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "아직 날짜가 되지 않은 일정이에요.");
        }
        database.update("UPDATE pet_notebook_entries SET kind = 'record' WHERE id = ?", entryId);
        return entry(entryId, member);
    }

    @DeleteMapping("/entries/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void deleteEntry(@PathVariable("entryId") UUID entryId, @AuthenticationPrincipal MemberPrincipal member) {
        if (entry(entryId, member).writtenBy() != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "병원이 남긴 기록은 지울 수 없어요.");
        }
        database.update("DELETE FROM pet_notebook_entries WHERE id = ?", entryId);
    }

    /** 관리할 수 있는 반려동물의 기록·일정. 아니면 404 */
    private Entry entry(UUID entryId, MemberPrincipal member) {
        var entry = database.query("""
                SELECT id, pet_id, kind, category, title, notes, entry_date, reservation_id, written_by, written_at, care_guide
                FROM pet_notebook_entries WHERE id = ?
                """, Entry::map, entryId).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.requireManager(entry.petId(), member, true);
        return entry;
    }

    /**
     * 기록은 오늘까지, 일정은 오늘부터. 고칠 때는 원래 날짜를 그대로 두는 것은 허용한다(지난 일정의 메모만 고치는 경우).
     */
    private static void checkEntry(String kind, EntryInput input, LocalDate unchangedDate) {
        if (input.category() == null || !CATEGORIES.contains(input.category()) || input.date() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (input.date().equals(unchangedDate)) return;
        var today = LocalDate.now(KOREA);
        if ("record".equals(kind) && input.date().isAfter(today)
                || "schedule".equals(kind) && input.date().isBefore(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static String notes(EntryInput input) {
        var notes = input.notes() == null ? "" : input.notes().strip();
        if (notes.length() > 1000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return notes;
    }

    record EntryInput(String kind, String category, String title, String notes, LocalDate date) {}
    /**
     * 기록·일정 한 건. 아래 넷은 업체가 보낸 방문 기록에만 있다(보호자가 적은 것은 null).
     *
     * @param reservationId 어느 예약의 방문 기록인지
     * @param writtenBy 기록을 남긴 업체 이름. 있으면 보호자는 고치거나 지울 수 없다
     * @param writtenAt 보내거나 마지막으로 고친 때
     * @param careGuide 집에서 주의할 점
     */
    record Entry(UUID id, UUID petId, String kind, String category, String title, String notes, LocalDate date,
            UUID reservationId, String writtenBy, OffsetDateTime writtenAt, String careGuide) {
        static Entry map(ResultSet row, int index) throws SQLException {
            return new Entry(row.getObject("id", UUID.class), row.getObject("pet_id", UUID.class),
                    row.getString("kind"), row.getString("category"), row.getString("title"), row.getString("notes"),
                    row.getObject("entry_date", LocalDate.class), row.getObject("reservation_id", UUID.class),
                    row.getString("written_by"), row.getObject("written_at", OffsetDateTime.class),
                    row.getString("care_guide"));
        }
    }
    /**
     * 다가오는 일정과 과거 이력에 함께 보여 줄 확정 예약
     *
     * @param petId 반려동물을 골라 예약했으면 그 id, 이름만 적었으면 null
     */
    record ScheduledReservation(UUID id, UUID petId, String petName, String businessName, UUID placeId,
            String category, String serviceName, LocalDateTime startsAt, LocalDateTime endsAt) {}
    record Notebook(List<Pet> pets, List<Entry> entries, List<ScheduledReservation> reservations) {}
}
