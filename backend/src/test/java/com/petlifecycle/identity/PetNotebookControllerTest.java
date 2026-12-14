package com.petlifecycle.identity;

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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.mockito.Mockito.when;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
class PetNotebookControllerTest {
    @Autowired JdbcTemplate database;
    @Autowired LoginController login;
    @Autowired PetNotebookController notebook;
    @Autowired PetProfileController profile;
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

        var firstInput = new PetNotebookController.PetInput("콩이", "dog", null, firstNumber, true);
        var secondInput = new PetNotebookController.PetInput("모모", "dog", null, secondNumber, null);
        assertEquals(HttpStatus.PRECONDITION_FAILED, assertThrows(ResponseStatusException.class,
                () -> notebook.addPet(firstInput, owner)).getStatusCode());
        notebook.verifyRegistration(new PetNotebookController.RegistrationInput(firstNumber), owner);
        assertEquals(HttpStatus.PRECONDITION_FAILED, assertThrows(ResponseStatusException.class,
                () -> notebook.addPet(secondInput, owner)).getStatusCode());
        var first = notebook.addPet(firstInput, owner);
        assertEquals(firstNumber, first.registrationNumber());
        assertEquals("등록된 콩이", first.name());
        assertEquals(petBirth, first.birthDate());
        assertEquals("male", first.sex());
        assertEquals("시츄", first.breed());
        assertEquals(true, first.neutered());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> notebook.verifyRegistration(new PetNotebookController.RegistrationInput(firstNumber), stranger))
                .getStatusCode());
        notebook.verifyRegistration(new PetNotebookController.RegistrationInput(secondNumber), owner);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> notebook.addPet(new PetNotebookController.PetInput("모모", "cat", null, secondNumber, null), owner))
                .getStatusCode());
        var second = notebook.addPet(secondInput, owner);
        var clinic = new PetNotebookController.EntryInput("record", "medical", "검진", "건강검진", LocalDate.now());
        var appointment = new PetNotebookController.EntryInput("schedule", "vaccine", "접종", "", LocalDate.now().plusDays(2));
        var record = notebook.addEntry(first.id(), clinic, owner);
        notebook.addEntry(second.id(), appointment, owner);

        assertEquals(2, notebook.list(owner).pets().size());
        assertEquals(2, notebook.list(owner).entries().size());
        assertEquals(List.of(), notebook.list(stranger).entries());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.createInvite(first.id(), null, stranger)).getStatusCode());

        var invitation = notebook.createInvite(first.id(), null, owner);
        notebook.acceptInvite(invitation, family);
        assertEquals(List.of(record), notebook.list(family).entries());
        assertEquals(first.id(), notebook.list(family).pets().getFirst().id());
        assertFalse(notebook.list(family).pets().getFirst().owned());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.updateNeutered(first.id(), new PetNotebookController.NeuterInput(false), family))
                .getStatusCode());
        notebook.updateNeutered(first.id(), new PetNotebookController.NeuterInput(false), owner);
        assertEquals(false, notebook.list(family).pets().getFirst().neutered());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.addEntry(first.id(), clinic, family)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.acceptInvite(invitation, stranger)).getStatusCode());
    }

    @Test
    void ownerCanEditProfileAndSharedFamilyCanOnlyReadThePhoto() throws Exception {
        var owner = member("profile-owner@example.test", 'd');
        var family = member("profile-family@example.test", 'e');
        var unrelated = member("profile-unrelated@example.test", 'f');
        var number = "410000000000004";
        when(registry.lookup(number, "테스트 회원", LocalDate.of(1990, 1, 1)))
                .thenReturn(new AnimalRegistryClient.RegistryAnimal("콩이", LocalDate.of(2021, 3, 4), "female", "dog", "푸들", false));
        notebook.verifyRegistration(new PetNotebookController.RegistrationInput(number), owner);
        var pet = notebook.addPet(new PetNotebookController.PetInput("콩이", "dog", null, number, false), owner);
        notebook.acceptInvite(notebook.createInvite(pet.id(), null, owner), family);

        var input = new PetProfileController.ProfileInput(true, false);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.update(pet.id(), input, null, family)).getStatusCode());
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var photo = new MockMultipartFile("photo", "dog.png", "image/png", bytes.toByteArray());
        var updated = profile.update(pet.id(), input, photo, owner);

        assertEquals("콩이", updated.name());
        assertEquals("푸들", updated.breed());
        assertEquals(LocalDate.of(2021, 3, 4), updated.birthDate());
        assertEquals("female", updated.sex());
        assertEquals(true, updated.neutered());
        assertEquals(number, updated.registrationNumber());
        assertNotNull(updated.photoVersion());
        assertEquals(updated.photoVersion(), notebook.list(family).pets().getFirst().photoVersion());
        assertEquals(HttpStatus.OK, profile.photo(pet.id(), family).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.photo(pet.id(), unrelated)).getStatusCode());

        var removed = profile.update(pet.id(), new PetProfileController.ProfileInput(null, true), null, owner);
        assertNull(removed.photoVersion());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.photo(pet.id(), owner)).getStatusCode());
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
        notebook.verifyRegistration(new PetNotebookController.RegistrationInput(firstNumber), owner);
        var first = notebook.addPet(new PetNotebookController.PetInput("콩이", "dog", null, firstNumber, null), owner);
        notebook.verifyRegistration(new PetNotebookController.RegistrationInput(secondNumber), owner);
        var second = notebook.addPet(new PetNotebookController.PetInput("모모", "dog", null, secondNumber, null), owner);

        var read = new PetNotebookController.FamilyPermission(false);
        var edit = new PetNotebookController.FamilyPermission(true);
        notebook.acceptInvite(notebook.createInvite(first.id(), edit, owner), family);
        notebook.acceptInvite(notebook.createInvite(second.id(), read, owner), family);
        var note = new PetNotebookController.CareNote("간식은 잘게 잘라서 주세요.");
        assertEquals(note, notebook.updateCareNote(first.id(), note, family));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.updateCareNote(second.id(), note, family)).getStatusCode());
        assertEquals("", notebook.list(owner).pets().stream()
                .filter(pet -> pet.id().equals(second.id())).findFirst().orElseThrow().careNote());
        assertEquals(note.note(), notebook.list(family).pets().stream()
                .filter(pet -> pet.id().equals(first.id())).findFirst().orElseThrow().careNote());

        var familyId = notebook.listFamily(first.id(), family).getFirst().id();
        var record = new PetNotebookController.EntryInput("record", "medical", "검진", "", LocalDate.now());
        var schedule = new PetNotebookController.EntryInput("schedule", "medical", "다음 검진", "", LocalDate.now());
        notebook.addEntry(first.id(), record, family);
        notebook.addEntry(first.id(), schedule, family);
        var edited = profile.update(first.id(), new PetProfileController.ProfileInput(true, false), null, family);
        assertEquals(true, edited.neutered());
        assertFalse(edited.owned());
        assertEquals(true, edited.canManagePet());
        assertNotNull(notebook.createInvite(first.id(), read, family));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> profile.update(second.id(), new PetProfileController.ProfileInput(true, false), null, family))
                .getStatusCode());

        notebook.changeFamilyPermission(first.id(), familyId, read, owner);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.updateCareNote(first.id(), note, family)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.addEntry(first.id(), record, family)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> notebook.createInvite(first.id(), edit, family)).getStatusCode());
        assertEquals(note, notebook.updateCareNote(first.id(), note, owner));
    }

    private MockHttpServletRequest member(String email, char marker) {
        var password = "example-password";
        var hash = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password);
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), email, hash, String.valueOf(marker).repeat(64),
                "테스트 회원", LocalDate.of(1990, 1, 1), "01000000000");
        var request = new MockHttpServletRequest();
        login.login(new LoginController.LoginRequest(email, password), request);
        return request;
    }
}
