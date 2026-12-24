package com.petlifecycle.pet;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import javax.imageio.ImageIO;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.mockito.Mockito.when;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class PetNotebookControllerTest {
    @Autowired JdbcTemplate database;
    @Autowired PetNotebookController notebook;
    @Autowired PetRegistrationController registration;
    @Autowired PetFamilyController sharing;
    @Autowired PetProfileController profile;
    @Autowired CareNoteController careNotes;
    @MockitoBean AnimalRegistryClient registry;

    @Test
    void sharesOnlyTheInvitedPetAndKeepsFamilyAccessReadOnly() {
        var owner = member("pet-owner@example.test", 'a');
        var family = member("pet-family@example.test", 'b');
        var stranger = member("pet-stranger@example.test", 'c');
        var firstNumber = "410000000000001";
        var secondNumber = "410000000000002";
        var memberBirth = LocalDate.of(1990, 1, 1);
        var petBirth = LocalDate.of(2018, 5, 24);
        when(registry.lookup(firstNumber, "테스트 회원", memberBirth))
                .thenReturn(new AnimalRegistryClient.RegistryAnimal("등록된 콩이", petBirth, "male", "dog", "시츄", false));
        when(registry.lookup(secondNumber, "테스트 회원", memberBirth))
                .thenReturn(new AnimalRegistryClient.RegistryAnimal(null, null, null, null, null, null));

        var firstInput = new PetRegistrationController.PetInput("콩이", "dog", null, firstNumber, true);
        var secondInput = new PetRegistrationController.PetInput("모모", "dog", null, secondNumber, null);
        assertEquals(HttpStatus.PRECONDITION_FAILED, assertThrows(ResponseStatusException.class,
                () -> registration.addPet(firstInput, owner.member(), owner.session())).getStatusCode());
        registration.verify(new PetRegistrationController.RegistrationInput(firstNumber), owner.member(), owner.session());
        assertEquals(HttpStatus.PRECONDITION_FAILED, assertThrows(ResponseStatusException.class,
                () -> registration.addPet(secondInput, owner.member(), owner.session())).getStatusCode());
        var first = registration.addPet(firstInput, owner.member(), owner.session());
        assertEquals(firstNumber, first.registrationNumber());
        assertEquals("등록된 콩이", first.name());
        assertEquals(petBirth, first.birthDate());
        assertEquals("male", first.sex());
        assertEquals("시츄", first.breed());
        assertEquals(true, first.neutered());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> registration.verify(new PetRegistrationController.RegistrationInput(firstNumber), stranger.member(), stranger.session()))
                .getStatusCode());
        registration.verify(new PetRegistrationController.RegistrationInput(secondNumber), owner.member(), owner.session());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> registration.addPet(new PetRegistrationController.PetInput("모모", "cat", null, secondNumber, null), owner.member(), owner.session()))
                .getStatusCode());
        var second = registration.addPet(secondInput, owner.member(), owner.session());
        var clinic = new PetNotebookController.EntryInput("record", "medical", "검진", "건강검진", LocalDate.now());
        var appointment = new PetNotebookController.EntryInput("schedule", "vaccine", "접종", "", LocalDate.now().plusDays(2));
        var record = notebook.addEntry(first.id(), clinic, owner.member());
        notebook.addEntry(second.id(), appointment, owner.member());

        assertEquals(2, notebook.list(owner.member()).pets().size());
        assertEquals(2, notebook.list(owner.member()).entries().size());
        assertEquals(List.of(), notebook.list(stranger.member()).entries());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> sharing.createInvite(first.id(), null, stranger.member())).getStatusCode());

        var invitation = sharing.createInvite(first.id(), null, owner.member());
        sharing.acceptInvite(invitation, family.member());
        assertEquals(List.of(record), notebook.list(family.member()).entries());
        assertEquals(first.id(), notebook.list(family.member()).pets().getFirst().id());
        assertFalse(notebook.list(family.member()).pets().getFirst().owned());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.update(first.id(), new PetProfileController.ProfileInput(false, false), null,
                        family.member())).getStatusCode());
        profile.update(first.id(), new PetProfileController.ProfileInput(false, false), null, owner.member());
        assertEquals(false, notebook.list(family.member()).pets().getFirst().neutered());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.addEntry(first.id(), clinic, family.member())).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> sharing.acceptInvite(invitation, stranger.member())).getStatusCode());
    }

    @Test
    void ownerCanEditProfileAndSharedFamilyCanOnlyReadThePhoto() throws Exception {
        var owner = member("profile-owner@example.test", 'd');
        var family = member("profile-family@example.test", 'e');
        var unrelated = member("profile-unrelated@example.test", 'f');
        var number = "410000000000004";
        when(registry.lookup(number, "테스트 회원", LocalDate.of(1990, 1, 1)))
                .thenReturn(new AnimalRegistryClient.RegistryAnimal("콩이", LocalDate.of(2021, 3, 4), "female", "dog", "푸들", false));
        registration.verify(new PetRegistrationController.RegistrationInput(number), owner.member(), owner.session());
        var pet = registration.addPet(new PetRegistrationController.PetInput("콩이", "dog", null, number, false), owner.member(), owner.session());
        sharing.acceptInvite(sharing.createInvite(pet.id(), null, owner.member()), family.member());

        var input = new PetProfileController.ProfileInput(true, false);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.update(pet.id(), input, null, family.member())).getStatusCode());
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var photo = new MockMultipartFile("photo", "dog.png", "image/png", bytes.toByteArray());
        var updated = profile.update(pet.id(), input, photo, owner.member());

        assertEquals("콩이", updated.name());
        assertEquals("푸들", updated.breed());
        assertEquals(LocalDate.of(2021, 3, 4), updated.birthDate());
        assertEquals("female", updated.sex());
        assertEquals(true, updated.neutered());
        assertEquals(number, updated.registrationNumber());
        assertNotNull(updated.photoVersion());
        assertEquals(updated.photoVersion(), notebook.list(family.member()).pets().getFirst().photoVersion());
        assertEquals(HttpStatus.OK, profile.photo(pet.id(), family.member()).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.photo(pet.id(), unrelated.member())).getStatusCode());

        var removed = profile.update(pet.id(), new PetProfileController.ProfileInput(null, true), null, owner.member());
        assertNull(removed.photoVersion());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.photo(pet.id(), owner.member())).getStatusCode());
    }

    @Test
    void familyManagementPermissionAppliesOnlyToTheSharedPet() {
        var owner = member("note-owner@example.test", '1');
        var family = member("note-family@example.test", '2');
        var ownerBirth = LocalDate.of(1990, 1, 1);
        var firstNumber = "410000000000005";
        var secondNumber = "410000000000006";
        var animal = new AnimalRegistryClient.RegistryAnimal(null, null, null, "dog", null, null);
        when(registry.lookup(firstNumber, "테스트 회원", ownerBirth)).thenReturn(animal);
        when(registry.lookup(secondNumber, "테스트 회원", ownerBirth)).thenReturn(animal);
        registration.verify(new PetRegistrationController.RegistrationInput(firstNumber), owner.member(), owner.session());
        var first = registration.addPet(new PetRegistrationController.PetInput("콩이", "dog", null, firstNumber, null), owner.member(), owner.session());
        registration.verify(new PetRegistrationController.RegistrationInput(secondNumber), owner.member(), owner.session());
        var second = registration.addPet(new PetRegistrationController.PetInput("모모", "dog", null, secondNumber, null), owner.member(), owner.session());

        var read = new PetFamilyController.FamilyPermission(false);
        var edit = new PetFamilyController.FamilyPermission(true);
        sharing.acceptInvite(sharing.createInvite(first.id(), edit, owner.member()), family.member());
        sharing.acceptInvite(sharing.createInvite(second.id(), read, owner.member()), family.member());
        var input = new CareNotes.CareNoteInput("allergy", " 닭고기를 먹으면 긁어요. ");
        var other = careNotes.add(first.id(), new CareNotes.CareNoteInput("other", "간식은 잘게 잘라서 주세요."), owner.member());
        var allergy = careNotes.add(first.id(), input, family.member());
        assertEquals("닭고기를 먹으면 긁어요.", allergy.content());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> careNotes.add(second.id(), input, family.member())).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> careNotes.add(first.id(), new CareNotes.CareNoteInput("unknown", "종류가 없는 글"), owner.member()))
                .getStatusCode());
        // 읽기만 할 수 있는 가족은 고치거나 지울 수 없다.
        var readOnly = careNotes.add(second.id(), input, owner.member());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> careNotes.update(readOnly.id(), input, family.member())).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> careNotes.delete(readOnly.id(), family.member())).getStatusCode());
        // 나중에 적었어도 알레르기가 먼저 보인다.
        assertEquals(List.of(allergy, other), notesOf(first.id(), family.member()));
        careNotes.delete(other.id(), family.member());
        var changed = careNotes.update(allergy.id(), new CareNotes.CareNoteInput("health", "약을 먹어요."), owner.member());
        assertEquals(List.of(changed), notesOf(first.id(), owner.member()));

        var familyId = sharing.listFamily(first.id(), family.member()).getFirst().id();
        var record = new PetNotebookController.EntryInput("record", "medical", "검진", "", LocalDate.now());
        var schedule = new PetNotebookController.EntryInput("schedule", "medical", "다음 검진", "", LocalDate.now());
        var ownersEntry = notebook.addEntry(first.id(), record, owner.member());
        notebook.addEntry(first.id(), record, family.member());
        var familysEntry = notebook.addEntry(first.id(), schedule, family.member());
        // 관리 권한이 있으면 누가 적었든 고칠 수 있다.
        var fixed = notebook.updateEntry(ownersEntry.id(), new PetNotebookController.EntryInput(null, "vaccine",
                " 접종 ", "메모", LocalDate.now()), family.member());
        assertEquals("접종", fixed.title());
        assertEquals("record", fixed.kind(), "종류는 바뀌지 않는다");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> notebook.updateEntry(familysEntry.id(), new PetNotebookController.EntryInput(null, "medical",
                        "다음 검진", "", LocalDate.now().minusDays(1)), owner.member())).getStatusCode(),
                "일정을 지난 날로 옮길 수 없다");
        var edited = profile.update(first.id(), new PetProfileController.ProfileInput(true, false), null, family.member());
        assertEquals(true, edited.neutered());
        assertFalse(edited.owned());
        assertEquals(true, edited.canManagePet());
        assertNotNull(sharing.createInvite(first.id(), read, family.member()));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.update(second.id(), new PetProfileController.ProfileInput(true, false), null, family.member()))
                .getStatusCode());

        sharing.changePermission(first.id(), familyId, read, owner.member());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> careNotes.add(first.id(), input, family.member())).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.addEntry(first.id(), record, family.member())).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> sharing.createInvite(first.id(), edit, family.member())).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> careNotes.delete(changed.id(), family.member())).getStatusCode());
        assertEquals("allergy", careNotes.update(changed.id(), input, owner.member()).category());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.deleteEntry(familysEntry.id(), family.member())).getStatusCode(), "읽기 권한");
        notebook.deleteEntry(familysEntry.id(), owner.member());
        assertFalse(notebook.list(owner.member()).entries().stream().anyMatch(e -> e.id().equals(familysEntry.id())));

        // 병원이 남긴 기록은 주인도 고치거나 지울 수 없다.
        database.update("UPDATE pet_notebook_entries SET written_by = '테스트 병원' WHERE id = ?", ownersEntry.id());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> notebook.updateEntry(ownersEntry.id(), record, owner.member())).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> notebook.deleteEntry(ownersEntry.id(), owner.member())).getStatusCode());
        assertTrue(notebook.list(owner.member()).entries().stream().anyMatch(e -> e.id().equals(ownersEntry.id())));
    }

    @Test
    void notebookShowsOnlyConfirmedReservationsOfMyPetsIncludingPastOnes() {
        var owner = member("reserve-owner@example.test", 'r');
        var stranger = member("reserve-stranger@example.test", 's');
        var petId = UUID.randomUUID();
        database.update("INSERT INTO pets (id, owner_id, name, species) VALUES (?, ?, '콩이', 'dog')",
                petId, owner.member().id());
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status)
                VALUES ('0000000601', ?, '콩이 병원', '대표', ?, '02-000-0000', '주소', 'hospital', 'approved')
                """, stranger.member().id(), LocalDate.of(2020, 1, 1));
        var tomorrow = LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).plusDays(1);
        var confirmed = reservation(owner, petId, "confirmed", tomorrow.atTime(10, 0));
        reservation(owner, petId, "requested", tomorrow.atTime(11, 0));
        reservation(owner, petId, "canceled", tomorrow.atTime(12, 0));
        var visited = reservation(owner, petId, "confirmed", tomorrow.minusDays(3).atTime(9, 0));

        var shown = notebook.list(owner.member()).reservations();
        assertEquals(List.of(visited, confirmed), shown.stream().map(PetNotebookController.ScheduledReservation::id).toList());
        assertEquals("콩이 병원", shown.getFirst().businessName());
        assertEquals(List.of(), notebook.list(stranger.member()).reservations(), "남의 예약");
    }

    @Test
    void scheduleBecomesARecordOnlyWhenItsDayHasCome() {
        var owner = member("complete-owner@example.test", 'o');
        var stranger = member("complete-stranger@example.test", 'p');
        var petId = UUID.randomUUID();
        database.update("INSERT INTO pets (id, owner_id, name, species) VALUES (?, ?, '콩이', 'dog')",
                petId, owner.member().id());
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        var due = notebook.addEntry(petId, new PetNotebookController.EntryInput("schedule", "medication", "약 먹이기",
                "식후", today), owner.member());
        var later = notebook.addEntry(petId, new PetNotebookController.EntryInput("schedule", "vaccine", "접종", "",
                today.plusDays(1)), owner.member());

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.completeEntry(due.id(), stranger.member())).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> notebook.completeEntry(later.id(), owner.member())).getStatusCode(), "아직 오지 않은 날");
        var done = notebook.completeEntry(due.id(), owner.member());
        assertEquals("record", done.kind());
        assertEquals("식후", done.notes());
        assertEquals("record", notebook.completeEntry(due.id(), owner.member()).kind(), "두 번 눌러도 그대로");
        assertEquals("record", notebook.list(owner.member()).entries().stream()
                .filter(entry -> entry.id().equals(due.id())).findFirst().orElseThrow().kind());
    }

    private UUID reservation(Actor guardian, UUID petId, String status, java.time.LocalDateTime startsAt) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO reservations (id, business_number, category, source, status, starts_at, guardian_id, pet_id,
                    customer_name, pet_name, created_at, updated_at)
                VALUES (?, '0000000601', 'hospital', 'petsaeng', ?, ?, ?, ?, '보호자', '콩이', CURRENT_TIMESTAMP,
                    CURRENT_TIMESTAMP)
                """, id, status, startsAt, guardian.member().id(), petId);
        return id;
    }

    /** 로그인한 회원과 그 회원의 세션. */
    private record Actor(MemberPrincipal member, MockHttpSession session) {}

    private Actor member(String email, char marker) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, email, "unused", String.valueOf(marker).repeat(64),
                "테스트 회원", LocalDate.of(1990, 1, 1), "01000000000");
        return new Actor(MemberPrincipal.of(id), new MockHttpSession());
    }

    private List<CareNotes.CareNote> notesOf(UUID petId, MemberPrincipal member) {
        return notebook.list(member).pets().stream().filter(pet -> pet.id().equals(petId)).findFirst().orElseThrow()
                .careNotes();
    }
}
