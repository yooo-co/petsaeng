package com.petlifecycle.pet;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 수첩 조회와 기록·일정, 중성화 여부, 돌봄 메모 수정.
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetNotebookController {
    private static final Set<String> KINDS = Set.of("record", "schedule");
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
        return new Notebook(pets, entries);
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
        if (input.kind() == null || !KINDS.contains(input.kind())
                || input.category() == null || !CATEGORIES.contains(input.category()) || input.date() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var today = LocalDate.now();
        if ("record".equals(input.kind()) && input.date().isAfter(today)
                || "schedule".equals(input.kind()) && input.date().isBefore(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var title = Inputs.required(input.title(), 100);
        var notes = input.notes() == null ? "" : input.notes().strip();
        if (notes.length() > 1000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, petId, input.kind(), input.category(), title, notes, input.date());
        return new Entry(id, petId, input.kind(), input.category(), title, notes, input.date());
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
    record Notebook(List<Pet> pets, List<Entry> entries) {}
    record CareNote(String note) {}
}
