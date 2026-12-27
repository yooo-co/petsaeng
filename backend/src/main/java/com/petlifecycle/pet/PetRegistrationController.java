package com.petlifecycle.pet;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpSession;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 국가동물등록번호 확인 후 반려동물 등록. 확인 결과는 세션에 10분간 보관한다.
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetRegistrationController {
    private static final String DOG = "dog";
    private static final String VERIFIED_REGISTRATION = PetRegistrationController.class.getName() + ".verifiedRegistration";
    private static final Duration VERIFICATION_WINDOW = Duration.ofMinutes(10);

    private final JdbcTemplate database;
    private final AnimalRegistryClient registry;

    PetRegistrationController(JdbcTemplate database, AnimalRegistryClient registry) {
        this.database = database;
        this.registry = registry;
    }

    @PostMapping(value = "/registration/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
    AnimalRegistryClient.RegistryAnimal verify(@RequestBody RegistrationInput input,
            @AuthenticationPrincipal MemberPrincipal member, HttpSession session) {
        var number = Inputs.registrationNumber(input.registrationNumber());
        synchronized (session) {
            session.removeAttribute(VERIFIED_REGISTRATION);
            if (!database.query("SELECT id FROM pets WHERE registration_number = ?",
                    (row, index) -> row.getObject("id", UUID.class), number).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            var owner = database.queryForObject("SELECT full_name, birth_date FROM members WHERE id = ?",
                    (row, index) -> new RegistryOwner(row.getString("full_name"),
                            row.getObject("birth_date", LocalDate.class)), member.id());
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
                    new VerifiedRegistration(member.id(), number, Instant.now().plus(VERIFICATION_WINDOW), animal));
            return animal;
        }
    }

    @PostMapping(value = "/pets", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Pet addPet(@RequestBody PetInput input, @AuthenticationPrincipal MemberPrincipal member, HttpSession session) {
        var owner = member.id();
        var number = Inputs.registrationNumber(input.registrationNumber());
        synchronized (session) {
            if (!(session.getAttribute(VERIFIED_REGISTRATION) instanceof VerifiedRegistration checked)
                    || !owner.equals(checked.memberId()) || !number.equals(checked.number())
                    || !Instant.now().isBefore(checked.expiresAt())) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
            }
            var animal = checked.animal();
            var name = Inputs.required(animal.name() == null ? input.name() : animal.name(), 60);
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
            return new Pet(id, name, DOG, birthDate, true, number, animal.sex(), animal.breed(), input.neutered(), null, List.of(),
                    List.of(), true);
        }
    }

    record PetInput(String name, String species, LocalDate birthDate, String registrationNumber, Boolean neutered) {}
    record RegistrationInput(String registrationNumber) {}
    private record VerifiedRegistration(UUID memberId, String number, Instant expiresAt,
            AnimalRegistryClient.RegistryAnimal animal) {}
    private record RegistryOwner(String name, LocalDate birthDate) {}
}
