package com.petlifecycle.pet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.ai.AiClient;
import com.petlifecycle.security.MemberPrincipal;

@SpringBootTest
@Transactional
class PetQuestionControllerTest {
    @Autowired JdbcTemplate database;
    @Autowired PetQuestionController questions;
    @MockitoBean AiClient ai;

    @Test
    void answersOnlyFromThePetsOwnRecordsAndDropsMadeUpSources() {
        var owner = member("ask-owner@example.test", 'q');
        var pet = pet(owner, "콩이");
        var other = pet(owner, "보리");
        var vaccine = entry(pet, "record", "vaccine", "종합백신 4차", LocalDate.now().minusDays(20));
        entry(other, "record", "vaccine", "보리 광견병", LocalDate.now().minusDays(5));

        when(ai.answer(eq(PetQuestionController.INSTRUCTIONS), anyString())).thenReturn(
                new AiClient.Answer("최근 접종은 종합백신 4차예요.", true, List.of("e-" + vaccine, "e-made-up")));
        var answer = questions.ask(pet, new PetQuestionController.Question("마지막 접종 언제야?"), owner);

        assertTrue(answer.found());
        assertEquals("최근 접종은 종합백신 4차예요.", answer.answer());
        assertEquals(List.of("e-" + vaccine), answer.sources().stream().map(PetQuestionController.Source::id).toList(),
                "AI가 지어낸 근거는 뺀다");
        assertEquals("예방접종", answer.sources().getFirst().label());
        verify(ai).answer(eq(PetQuestionController.INSTRUCTIONS), contains("종합백신 4차"));
        verify(ai, never()).answer(anyString(), contains("보리 광견병"));
    }

    @Test
    void showsNoGuessWhenThereIsNoEvidence() {
        var owner = member("ask-none@example.test", 'r');
        var pet = pet(owner, "콩이");
        entry(pet, "record", "grooming", "전체 미용", LocalDate.now().minusDays(3));

        when(ai.answer(anyString(), anyString()))
                .thenReturn(new AiClient.Answer("아마 3월쯤 맞았을 거예요.", true, List.of("e-" + UUID.randomUUID())));
        var guessed = questions.ask(pet, new PetQuestionController.Question("접종 언제 했어?"), owner);
        assertFalse(guessed.found(), "근거가 진짜 기록이 아니면 답을 보여 주지 않는다");
        assertEquals(PetQuestionController.NOT_FOUND_ANSWER, guessed.answer());

        var empty = pet(owner, "새로운 강아지");
        var nothing = questions.ask(empty, new PetQuestionController.Question("접종 언제 했어?"), owner);
        assertFalse(nothing.found());
    }

    @Test
    void blocksStrangersBeforeCallingTheModel() {
        var owner = member("ask-owner2@example.test", 's');
        var stranger = member("ask-stranger@example.test", 't');
        var pet = pet(owner, "콩이");
        entry(pet, "record", "medical", "진료", LocalDate.now().minusDays(1));

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> questions.ask(pet, new PetQuestionController.Question("진료 기록 알려줘"), stranger))
                .getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> questions.ask(pet, new PetQuestionController.Question("가".repeat(201)), owner))
                .getStatusCode());
        verify(ai, never()).answer(anyString(), anyString());
    }

    private UUID pet(MemberPrincipal owner, String name) {
        var id = UUID.randomUUID();
        database.update("INSERT INTO pets (id, owner_id, name, species) VALUES (?, ?, ?, 'dog')", id, owner.id(), name);
        return id;
    }

    private UUID entry(UUID pet, String kind, String category, String title, LocalDate date) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date)
                VALUES (?, ?, ?, ?, ?, '', ?)
                """, id, pet, kind, category, title, date);
        return id;
    }

    private MemberPrincipal member(String email, char marker) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, email, "unused", String.valueOf(marker).repeat(64),
                "테스트 회원", LocalDate.of(1990, 1, 1), "01000000000");
        return MemberPrincipal.of(id);
    }
}
