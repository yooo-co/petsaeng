package com.petlifecycle.pet;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * 수첩 조회와 기록·일정(추가·수정·삭제), 중성화 여부, 돌봄 메모 수정.
 * 다가오는 일정에는 업체가 확정한 예약도 함께 보여 준다(예약 표에서 바로 읽어 취소·변경이 곧바로 반영된다).
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetNotebookController {
    private static final Set<String> KINDS = Set.of("record", "schedule");
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final Set<String> CATEGORIES = Set.of("medical", "vaccine", "medication", "grooming", "other");

    private final JdbcTemplate database;
    private final PetAccess access;

    PetNotebookController(JdbcTemplate database, PetAccess access) {
        this.database = database;
        this.access = access;
    }

    @GetMapping
    Notebook list(@AuthenticationPrincipal MemberPrincipal member) {
        var memberId = member.id();
        var pets = database.query("""
                SELECT p.id, p.name, p.species, p.birth_date, p.owner_id = ? AS owned, p.registration_number,
                       p.sex, p.breed, p.neutered, p.photo_version, p.care_note,
                       (p.owner_id = ? OR COALESCE(family.can_manage_pet, FALSE)) AS can_manage_pet
                FROM pets p
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                ORDER BY p.name, p.id
                """, Pet::map, memberId, memberId, memberId, memberId);
        var entries = database.query("""
                SELECT e.id, e.pet_id, e.kind, e.category, e.title, e.notes, e.entry_date
                FROM pet_notebook_entries e JOIN pets p ON p.id = e.pet_id
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                ORDER BY e.entry_date DESC, e.id
                """, (row, index) -> new Entry(
                        row.getObject("id", UUID.class), row.getObject("pet_id", UUID.class),
                        row.getString("kind"), row.getString("category"), row.getString("title"),
                        row.getString("notes"), row.getObject("entry_date", LocalDate.class)), memberId, memberId);
        // 확정된 예약: 내가 한 예약과, 함께 돌보는 반려동물로 다른 가족이 한 예약
        var reservations = database.query("""
                SELECT r.id, r.pet_id, r.pet_name, b.name AS business_name, b.place_id, r.category, r.service_name,
                       r.starts_at, r.ends_at
                FROM reservations r JOIN businesses b ON b.business_number = r.business_number
                WHERE r.status = 'confirmed' AND r.starts_at >= ?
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
                LocalDate.now(KOREA).atStartOfDay(), memberId, memberId, memberId);
        return new Notebook(pets, entries, reservations);
    }

    @PostMapping(value = "/pets/{petId}/neutered", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    NeuterInput updateNeutered(@PathVariable("petId") UUID petId, @RequestBody NeuterInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        database.update("UPDATE pets SET neutered = ? WHERE id = ?", input.neutered(), petId);
        return input;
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
        return new Entry(id, petId, input.kind(), input.category(), title, notes, input.date());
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
        if (input == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        checkEntry(current.kind(), input, current.date());
        var title = Inputs.required(input.title(), 100);
        var notes = notes(input);
        database.update("""
                UPDATE pet_notebook_entries SET category = ?, title = ?, notes = ?, entry_date = ? WHERE id = ?
                """, input.category(), title, notes, input.date(), entryId);
        return new Entry(entryId, current.petId(), current.kind(), input.category(), title, notes, input.date());
    }

    @DeleteMapping("/entries/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void deleteEntry(@PathVariable("entryId") UUID entryId, @AuthenticationPrincipal MemberPrincipal member) {
        entry(entryId, member);
        database.update("DELETE FROM pet_notebook_entries WHERE id = ?", entryId);
    }

    /** 관리할 수 있는 반려동물의 기록·일정. 아니면 404 */
    private Entry entry(UUID entryId, MemberPrincipal member) {
        var entry = database.query("""
                SELECT id, pet_id, kind, category, title, notes, entry_date FROM pet_notebook_entries WHERE id = ?
                """, (row, index) -> new Entry(row.getObject("id", UUID.class), row.getObject("pet_id", UUID.class),
                        row.getString("kind"), row.getString("category"), row.getString("title"),
                        row.getString("notes"), row.getObject("entry_date", LocalDate.class)), entryId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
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

    @PostMapping(value = "/pets/{petId}/care-note", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    CareNote updateCareNote(@PathVariable("petId") UUID petId, @RequestBody CareNote input,
            @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        var note = input.note() == null ? "" : input.note().strip();
        if (note.length() > 500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        database.update("UPDATE pets SET care_note = ? WHERE id = ?", note, petId);
        return new CareNote(note);
    }

    record NeuterInput(Boolean neutered) {}
    record EntryInput(String kind, String category, String title, String notes, LocalDate date) {}
    record Entry(UUID id, UUID petId, String kind, String category, String title, String notes, LocalDate date) {}
    /**
     * 다가오는 일정에 함께 보여 줄 확정 예약
     *
     * @param petId 반려동물을 골라 예약했으면 그 id, 이름만 적었으면 null
     */
    record ScheduledReservation(UUID id, UUID petId, String petName, String businessName, UUID placeId,
            String category, String serviceName, LocalDateTime startsAt, LocalDateTime endsAt) {}
    record Notebook(List<Pet> pets, List<Entry> entries, List<ScheduledReservation> reservations) {}
    record CareNote(String note) {}
}
