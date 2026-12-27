package com.petlifecycle.pet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.pet.PetWeights.WeightInput;
import com.petlifecycle.security.MemberPrincipal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class PetWeightControllerTest {

    @Autowired JdbcTemplate database;
    @Autowired PetWeightController weights;
    @Autowired PetNotebookController notebook;

    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));

    @Test
    void keepsOneWeightPerDayNewestFirst() {
        var owner = member("weight-owner@example.test");
        var pet = pet(owner);
        weights.add(pet, input("5.2", today.minusDays(30)), owner);
        weights.add(pet, input("5.3", today), owner);
        var list = weights.add(pet, input("5.4", today), owner);
        assertEquals(2, list.size(), "같은 날 다시 적으면 바뀐다");
        assertKg("5.4", list.getFirst());
        assertEquals(list, notebook.list(owner).pets().getFirst().weights(), "수첩에도 최근 것부터 담긴다");

        assertStatus(HttpStatus.CONFLICT, () -> weights.update(list.getLast().id(), input("5.2", today), owner));
        assertKg("5.25", weights.update(list.getLast().id(), input("5.25", today.minusDays(29)), owner).getLast());
        assertEquals(1, weights.delete(list.getFirst().id(), owner).size());
    }

    @Test
    void rejectsImpossibleWeights() {
        var owner = member("weight-check@example.test");
        var pet = pet(owner);
        for (var kg : List.of("0", "-1", "150.1", "5.123")) {
            assertStatus(HttpStatus.BAD_REQUEST, () -> weights.add(pet, input(kg, today), owner));
        }
        assertStatus(HttpStatus.BAD_REQUEST, () -> weights.add(pet, input("5", today.plusDays(1)), owner));
        assertStatus(HttpStatus.BAD_REQUEST, () -> weights.add(pet, new WeightInput(null, today), owner));
    }

    @Test
    void onlyPeopleWhoManageThePetCanChangeWeights() {
        var owner = member("weight-main@example.test");
        var reader = member("weight-reader@example.test");
        var stranger = member("weight-stranger@example.test");
        var pet = pet(owner);
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, FALSE)", pet, reader.id());
        var made = weights.add(pet, input("5", today), owner).getFirst();
        assertEquals(1, notebook.list(reader).pets().getFirst().weights().size(), "읽기만 하는 가족도 볼 수 있다");
        for (var member : List.of(reader, stranger)) {
            assertStatus(HttpStatus.NOT_FOUND, () -> weights.add(pet, input("6", today), member));
            assertStatus(HttpStatus.NOT_FOUND, () -> weights.update(made.id(), input("6", today), member));
            assertStatus(HttpStatus.NOT_FOUND, () -> weights.delete(made.id(), member));
        }
        assertTrue(notebook.list(stranger).pets().isEmpty());
    }

    private static WeightInput input(String kg, LocalDate date) {
        return new WeightInput(new BigDecimal(kg), date);
    }

    private static void assertKg(String kg, PetWeights.Weight weight) {
        assertEquals(0, new BigDecimal(kg).compareTo(weight.kg()));
    }

    private static void assertStatus(HttpStatus status, org.junit.jupiter.api.function.Executable call) {
        assertEquals(status, assertThrows(ResponseStatusException.class, call).getStatusCode());
    }

    private MemberPrincipal member(String email) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, '테스트 회원', ?, '01000000000')
                """, id, email, id.toString().replace("-", "").repeat(2), LocalDate.of(1990, 1, 1));
        return MemberPrincipal.of(id);
    }

    private UUID pet(MemberPrincipal owner) {
        var id = UUID.randomUUID();
        database.update("INSERT INTO pets (id, owner_id, name, species) VALUES (?, ?, '콩이', 'dog')", id, owner.id());
        return id;
    }
}
