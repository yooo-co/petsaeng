package com.petlifecycle.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/pet-notebook")
class PetNotebookController {
    private static final String DOG = "dog";
    private static final Set<String> KINDS = Set.of("record", "schedule");
    private static final Set<String> CATEGORIES = Set.of("medical", "vaccine", "medication", "grooming", "other");

    private static final String VERIFIED_REGISTRATION = PetNotebookController.class.getName() + ".verifiedRegistration";
    private static final Duration VERIFICATION_WINDOW = Duration.ofMinutes(10);

    private final JdbcTemplate database;
    private final AnimalRegistryClient registry;

    PetNotebookController(JdbcTemplate database, AnimalRegistryClient registry) {
        this.database = database;
        this.registry = registry;
    }

    @GetMapping
    Notebook list(HttpServletRequest request) {
        var memberId = LoginController.requireMember(request);
        var pets = database.query("""
                SELECT p.id, p.name, p.species, p.birth_date, p.owner_id = ? AS owned, p.registration_number,
                       p.sex, p.breed, p.neutered, p.photo_version, p.care_note,
                       (p.owner_id = ? OR COALESCE(family.can_manage_pet, FALSE)) AS can_manage_pet
                FROM pets p
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                ORDER BY p.name, p.id
                """, PetNotebookController::mapPet, memberId, memberId, memberId, memberId);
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

    @PostMapping(value = "/registration/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
    AnimalRegistryClient.RegistryAnimal verifyRegistration(@RequestBody RegistrationInput input, HttpServletRequest request) {
        var memberId = LoginController.requireMember(request);
        var number = registrationNumber(input.registrationNumber());
        var session = request.getSession(false);
        synchronized (session) {
            session.removeAttribute(VERIFIED_REGISTRATION);
            if (!database.query("SELECT id FROM pets WHERE registration_number = ?",
                    (row, index) -> row.getObject("id", UUID.class), number).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            var owner = database.queryForObject("SELECT full_name, birth_date FROM members WHERE id = ?",
                    (row, index) -> new RegistryOwner(row.getString("full_name"),
                            row.getObject("birth_date", LocalDate.class)), memberId);
            if (owner == null || owner.birthDate() == null || owner.name().isBlank()) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED);
            }
            var animal = registry.lookup(number, owner.name(), owner.birthDate());
            if (animal == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            if (animal.species() != null && !DOG.equals(animal.species())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            session.setAttribute(VERIFIED_REGISTRATION,
                    new VerifiedRegistration(memberId, number, Instant.now().plus(VERIFICATION_WINDOW), animal));
            return animal;
        }
    }

    @PostMapping(value = "/pets", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Pet addPet(@RequestBody PetInput input, HttpServletRequest request) {
        var owner = LoginController.requireMember(request);
        var number = registrationNumber(input.registrationNumber());
        var session = request.getSession(false);
        synchronized (session) {
            if (!(session.getAttribute(VERIFIED_REGISTRATION) instanceof VerifiedRegistration checked)
                    || !owner.equals(checked.memberId()) || !number.equals(checked.number())
                    || !Instant.now().isBefore(checked.expiresAt())) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
            }
            var animal = checked.animal();
            var name = required(animal.name() == null ? input.name() : animal.name(), 60);
            var birthDate = animal.birthDate() == null ? input.birthDate() : animal.birthDate();
            if (!DOG.equals(input.species()) || birthDate != null && birthDate.isAfter(LocalDate.now())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            var id = UUID.randomUUID();
            try {
                database.update("""
                        INSERT INTO pets (id, owner_id, name, species, birth_date, registration_number, sex, breed, neutered)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, id, owner, name, DOG, birthDate, number, animal.sex(), animal.breed(), input.neutered());
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            session.removeAttribute(VERIFIED_REGISTRATION);
            return new Pet(id, name, DOG, birthDate, true, number, animal.sex(), animal.breed(), input.neutered(), null, "", true);
        }
    }

    @PostMapping(value = "/pets/{petId}/neutered", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    NeuterInput updateNeutered(@PathVariable("petId") UUID petId, @RequestBody NeuterInput input,
            HttpServletRequest request) {
        requireManager(database, petId, request, true);
        database.update("UPDATE pets SET neutered = ? WHERE id = ?", input.neutered(), petId);
        return input;
    }

    @PostMapping(value = "/pets/{petId}/entries", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Entry addEntry(@PathVariable("petId") UUID petId, @RequestBody EntryInput input, HttpServletRequest request) {
        requireManager(database, petId, request, true);
        if (input.kind() == null || !KINDS.contains(input.kind())
                || input.category() == null || !CATEGORIES.contains(input.category()) || input.date() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var today = LocalDate.now();
        if ("record".equals(input.kind()) && input.date().isAfter(today)
                || "schedule".equals(input.kind()) && input.date().isBefore(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var title = required(input.title(), 100);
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
            HttpServletRequest request) {
        requireManager(database, petId, request, true);
        var note = input.note() == null ? "" : input.note().strip();
        if (note.length() > 500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        database.update("UPDATE pets SET care_note = ? WHERE id = ?", note, petId);
        return new CareNote(note);
    }

    @GetMapping("/pets/{petId}/family")
    List<FamilyMember> listFamily(@PathVariable("petId") UUID petId, HttpServletRequest request) {
        requireManager(database, petId, request, false);
        return database.query("""
                SELECT m.id, m.full_name, m.email, f.can_manage_pet
                FROM pet_family_members f JOIN members m ON m.id = f.member_id
                WHERE f.pet_id = ? ORDER BY m.full_name, m.id
                """, (row, index) -> new FamilyMember(row.getObject("id", UUID.class),
                row.getString("full_name"), row.getString("email"), row.getBoolean("can_manage_pet")), petId);
    }

    @PostMapping(value = "/pets/{petId}/family/{familyId}/permission", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void changeFamilyPermission(@PathVariable("petId") UUID petId, @PathVariable("familyId") UUID familyId,
            @RequestBody FamilyPermission permission, HttpServletRequest request) {
        requireManager(database, petId, request, true);
        if (database.update("""
                UPDATE pet_family_members SET can_manage_pet = ? WHERE pet_id = ? AND member_id = ?
                """, Boolean.TRUE.equals(permission.canManagePet()), petId, familyId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @PostMapping(value = "/pets/{petId}/family-invites", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Invite createInvite(@PathVariable("petId") UUID petId,
            @RequestBody(required = false) FamilyPermission permission, HttpServletRequest request) {
        requireManager(database, petId, request, true);
        var token = UUID.randomUUID().toString();
        database.update("""
                INSERT INTO pet_family_invites (token_hash, pet_id, expires_at, can_manage_pet)
                VALUES (?, ?, ?, ?)
                """, hash(token), petId, OffsetDateTime.now().plusDays(7),
                permission != null && Boolean.TRUE.equals(permission.canManagePet()));
        return new Invite(token);
    }

    @PostMapping(value = "/family-invites/accept", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void acceptInvite(@RequestBody Invite invite, HttpServletRequest request) {
        var memberId = LoginController.requireMember(request);
        if (invite.token() == null || !invite.token().matches("[0-9a-f-]{36}")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var tokenHash = hash(invite.token());
        var target = database.query("""
                SELECT p.id, p.owner_id, i.can_manage_pet
                FROM pet_family_invites i JOIN pets p ON p.id = i.pet_id
                WHERE i.token_hash = ? AND i.expires_at > CURRENT_TIMESTAMP AND i.accepted_by IS NULL
                FOR UPDATE
                """, (row, index) -> new InviteTarget(
                        row.getObject("id", UUID.class), row.getObject("owner_id", UUID.class),
                        row.getBoolean("can_manage_pet")), tokenHash)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (target.ownerId().equals(memberId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (database.query("""
                SELECT pet_id FROM pet_family_members WHERE pet_id = ? AND member_id = ?
                """, (row, index) -> row.getObject("pet_id", UUID.class), target.petId(), memberId).isEmpty()) {
            database.update("""
                    INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, ?)
                    """, target.petId(), memberId, target.canManagePet());
        }
        database.update("UPDATE pet_family_invites SET accepted_by = ? WHERE token_hash = ?", memberId, tokenHash);
    }

    static Pet mapPet(ResultSet row, int index) throws SQLException {
        return new Pet(row.getObject("id", UUID.class), row.getString("name"), row.getString("species"),
                row.getObject("birth_date", LocalDate.class), row.getBoolean("owned"), row.getString("registration_number"),
                row.getString("sex"), row.getString("breed"), row.getObject("neutered", Boolean.class),
                row.getObject("photo_version", UUID.class), row.getString("care_note"), row.getBoolean("can_manage_pet"));
    }

    static UUID requireManager(JdbcTemplate database, UUID petId, HttpServletRequest request, boolean lockPet) {
        var memberId = LoginController.requireMember(request);
        if (lockPet && database.query("SELECT id FROM pets WHERE id = ? FOR UPDATE",
                (row, index) -> row.getObject("id", UUID.class), petId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (database.query("""
                SELECT p.id FROM pets p
                LEFT JOIN pet_family_members f ON f.pet_id = p.id AND f.member_id = ?
                WHERE p.id = ? AND (p.owner_id = ? OR f.can_manage_pet)
                """, (row, index) -> row.getObject("id", UUID.class), memberId, petId, memberId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return memberId;
    }

    private static String registrationNumber(String value) {
        var number = value == null ? "" : value.replaceAll("[\\s-]", "");
        if (!number.matches("[0-9]{15}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return number;
    }

    private static String required(String value, int maxLength) {
        if (value == null || value.isBlank() || value.strip().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value.strip();
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    record PetInput(String name, String species, LocalDate birthDate, String registrationNumber, Boolean neutered) {}
    record NeuterInput(Boolean neutered) {}
    record RegistrationInput(String registrationNumber) {}
    private record VerifiedRegistration(UUID memberId, String number, Instant expiresAt,
            AnimalRegistryClient.RegistryAnimal animal) {}
    private record RegistryOwner(String name, LocalDate birthDate) {}
    record EntryInput(String kind, String category, String title, String notes, LocalDate date) {}
    record Pet(UUID id, String name, String species, LocalDate birthDate, boolean owned, String registrationNumber,
            String sex, String breed, Boolean neutered, UUID photoVersion, String careNote, boolean canManagePet) {}
    record Entry(UUID id, UUID petId, String kind, String category, String title, String notes, LocalDate date) {}
    record Notebook(List<Pet> pets, List<Entry> entries) {}
    record Invite(String token) {}
    record CareNote(String note) {}
    record FamilyPermission(Boolean canManagePet) {}
    record FamilyMember(UUID id, String name, String email, boolean canManagePet) {}
    private record InviteTarget(UUID petId, UUID ownerId, boolean canManagePet) {}
}
