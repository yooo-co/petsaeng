package com.petlifecycle.pet;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 보호자가 바뀔 때 반려동물과 기록이 새 보호자에게 넘어간다. */
@SpringBootTest
@Transactional
class PetTransferControllerTest {

    @Autowired JdbcTemplate database;
    @Autowired PetTransferController transfers;
    @Autowired PetNotebookController notebook;

    @Test
    void newGuardianTakesOverTheSameProfileAndHealthRecords() {
        var from = member("transfer-from@example.test");
        var to = member("transfer-to@example.test");
        var family = member("transfer-family@example.test");
        var pet = pet(from);
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, TRUE)", pet, family.id());
        entry(pet, "vaccine", "접종", null);
        entry(pet, "other", "우리끼리 이야기", null);
        entry(pet, "other", "병원이 쓴 기타 기록", "콩이 병원");
        note(pet, "allergy", "닭고기");
        note(pet, "other", "개인 메모");
        var past = reservation(from, pet, LocalDateTime.now().minusDays(5));
        var upcoming = reservation(from, pet, LocalDateTime.now().plusDays(5));

        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.create(pet, new PetTransferController.TransferInput(List.of()), family),
                "관리 권한이 있는 가족도 넘길 수 없다");
        var token = transfers.create(pet, new PetTransferController.TransferInput(List.of()), from);
        assertNotNull(transfers.state(pet, from).expiresAt());
        assertEquals(1, transfers.state(pet, from).family());
        assertEquals(1, transfers.state(pet, from).upcoming());
        assertStatus(HttpStatus.CONFLICT, () -> transfers.preview(token, from), "내가 만든 링크");
        var preview = transfers.preview(token, to);
        assertEquals(2, preview.health(), "접종과 병원이 쓴 기록");
        assertEquals(0, preview.daily(), "넘기지 않기로 한 기록");
        assertEquals(1, preview.notes());

        assertEquals(pet, transfers.accept(token, to).petId(), "새 프로필을 만들지 않는다");
        var taken = notebook.list(to);
        assertTrue(taken.pets().getFirst().owned());
        assertEquals(2, taken.entries().size());
        assertTrue(taken.entries().stream().noneMatch(entry -> entry.title().equals("우리끼리 이야기")));
        assertEquals(List.of("닭고기"), taken.pets().getFirst().careNotes().stream().map(CareNotes.CareNote::content).toList());
        assertEquals(List.of(past), taken.reservations().stream().map(PetNotebookController.ScheduledReservation::id).toList(),
                "이전 보호자의 다가오는 예약은 넘어오지 않는다");
        assertEquals(List.of(), notebook.list(from).pets());
        assertEquals(List.of(), notebook.list(family).pets());
        assertNull(database.queryForObject("SELECT pet_id FROM reservations WHERE id = ?", UUID.class, upcoming));
        assertNull(database.queryForObject("SELECT shared_items FROM reservations WHERE id = ?", String.class, past));
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.accept(token, family), "한 번 받은 링크");
    }

    @Test
    void stoppedReplacedAndExpiredLinksCannotBeUsed() {
        var from = member("transfer-stop@example.test");
        var to = member("transfer-stop-to@example.test");
        var pet = pet(from);
        var all = new PetTransferController.TransferInput(PetTransferController.OPTIONAL);
        var first = transfers.create(pet, all, from);
        var second = transfers.create(pet, all, from);
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.accept(first, to), "새로 만들면 앞의 링크는 못 쓴다");
        transfers.cancel(pet, from);
        assertNull(transfers.state(pet, from).expiresAt());
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.accept(second, to), "멈춘 링크");
        var third = transfers.create(pet, all, from);
        database.update("UPDATE pet_transfers SET expires_at = ? WHERE pet_id = ?",
                java.time.OffsetDateTime.now().minusMinutes(1), pet);
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.accept(third, to), "기간이 끝난 링크");
        assertStatus(HttpStatus.BAD_REQUEST, () -> transfers.create(pet,
                new PetTransferController.TransferInput(List.of("medical")), from), "건강 기록은 고르는 항목이 아니다");
    }

    @Test
    void memberReceivesOnlyWhatWasSentToThemAndDecides() {
        var from = member("transfer-direct@example.test");
        var to = member("transfer-direct-to@example.test");
        var other = member("transfer-direct-other@example.test");
        var pet = pet(from);
        entry(pet, "vaccine", "접종", null);

        transfers.sendToMember(pet, direct("  Transfer-Direct-To@example.test "), from);
        assertEquals("transfer-direct-to@example.test", transfers.state(pet, from).email());
        assertEquals(List.of(), transfers.received(other));
        assertEquals(List.of(), transfers.received(from));
        var offer = transfers.received(to).getFirst();
        assertEquals("콩이", offer.name());
        assertEquals(1, transfers.previewReceived(offer.id(), to).health());
        for (var stranger : List.of(other, from)) {
            assertStatus(HttpStatus.NOT_FOUND, () -> transfers.previewReceived(offer.id(), stranger), "남에게 온 것");
            assertStatus(HttpStatus.NOT_FOUND, () -> transfers.acceptReceived(offer.id(), stranger), "남에게 온 것");
            assertStatus(HttpStatus.NOT_FOUND, () -> transfers.decline(offer.id(), stranger), "남에게 온 것");
        }

        transfers.decline(offer.id(), to);
        assertNull(transfers.state(pet, from).expiresAt());
        assertTrue(notebook.list(from).pets().getFirst().owned(), "받지 않으면 그대로 남는다");

        transfers.sendToMember(pet, direct("transfer-direct-to@example.test"), from);
        var again = transfers.received(to).getFirst();
        assertEquals(pet, transfers.acceptReceived(again.id(), to).petId());
        assertTrue(notebook.list(to).pets().getFirst().owned());
        assertEquals(List.of(), notebook.list(from).pets());
        assertEquals(List.of(), transfers.received(to));
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.acceptReceived(again.id(), to), "한 번 받은 것");
    }

    @Test
    void directTransferIsStoppedByCancelingResendingOrExpiring() {
        var from = member("transfer-direct-stop@example.test");
        var to = member("transfer-direct-stop-to@example.test");
        var next = member("transfer-direct-stop-next@example.test");
        var pet = pet(from);
        transfers.sendToMember(pet, direct("transfer-direct-stop-to@example.test"), from);
        var first = transfers.received(to).getFirst().id();
        transfers.cancel(pet, from);
        assertEquals(List.of(), transfers.received(to));
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.acceptReceived(first, to), "취소한 것");

        var link = transfers.create(pet, new PetTransferController.TransferInput(List.of()), from);
        transfers.sendToMember(pet, direct("transfer-direct-stop-to@example.test"), from);
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.accept(link, next), "회원에게 보내면 앞의 링크는 못 쓴다");
        transfers.sendToMember(pet, direct("transfer-direct-stop-next@example.test"), from);
        assertEquals(List.of(), transfers.received(to), "다른 회원에게 보내면 앞의 회원은 받을 수 없다");
        var last = transfers.received(next).getFirst().id();
        database.update("UPDATE pet_transfers SET expires_at = ? WHERE pet_id = ?",
                java.time.OffsetDateTime.now().minusMinutes(1), pet);
        assertEquals(List.of(), transfers.received(next));
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.acceptReceived(last, next), "기간이 끝난 것");
    }

    @Test
    void wrongEmailsKeepThePendingTransferAndAreLimited() {
        var from = member("transfer-email@example.test");
        var to = member("transfer-email-to@example.test");
        var family = member("transfer-email-family@example.test");
        var pet = pet(from);
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, TRUE)", pet, family.id());
        assertStatus(HttpStatus.NOT_FOUND, () -> transfers.sendToMember(pet, direct("transfer-email-to@example.test"), family),
                "관리 권한이 있는 가족도 넘길 수 없다");
        assertStatus(HttpStatus.BAD_REQUEST, () -> transfers.sendToMember(pet, direct(" "), from), "빈 이메일");

        transfers.sendToMember(pet, direct("transfer-email-to@example.test"), from);
        assertStatus(HttpStatus.CONFLICT, () -> transfers.sendToMember(pet, direct("transfer-email@example.test"), from), "내 이메일");
        for (var sent = 2; sent < PetTransferController.MEMBER_SENDS_PER_DAY; sent++) {
            assertStatus(HttpStatus.UNPROCESSABLE_CONTENT,
                    () -> transfers.sendToMember(pet, direct("nobody@example.test"), from), "가입하지 않은 이메일");
        }
        assertStatus(HttpStatus.TOO_MANY_REQUESTS,
                () -> transfers.sendToMember(pet, direct("transfer-email-to@example.test"), from), "하루 횟수를 넘김");
        assertEquals(1, transfers.received(to).size(), "잘못 보내도 앞서 보낸 것은 그대로다");
    }

    @Test
    void trialAndRealMembersCannotSendToEachOther() {
        var real = member("transfer-real@example.test");
        var trial = MemberPrincipal.of(UUID.fromString("7e57ac00-0000-4000-8000-000000000001"));
        member("transfer-trial@example.test", trial.id());
        var realPet = pet(real);
        var trialPet = pet(trial);
        assertStatus(HttpStatus.UNPROCESSABLE_CONTENT,
                () -> transfers.sendToMember(realPet, direct("transfer-trial@example.test"), real), "실제 회원이 체험 계정에게");
        assertStatus(HttpStatus.UNPROCESSABLE_CONTENT,
                () -> transfers.sendToMember(trialPet, direct("transfer-real@example.test"), trial), "체험 계정이 실제 회원에게");
    }

    private static PetTransferController.MemberTransferInput direct(String email) {
        return new PetTransferController.MemberTransferInput(PetTransferController.OPTIONAL, email);
    }

    private static void assertStatus(HttpStatus status, org.junit.jupiter.api.function.Executable call, String reason) {
        assertEquals(status, assertThrows(ResponseStatusException.class, call).getStatusCode(), reason);
    }

    private MemberPrincipal member(String email) {
        return member(email, UUID.randomUUID());
    }

    private MemberPrincipal member(String email, UUID id) {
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

    private void entry(UUID pet, String category, String title, String writtenBy) {
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date, written_by)
                VALUES (?, ?, 'record', ?, ?, '', ?, ?)
                """, UUID.randomUUID(), pet, category, title, LocalDate.of(2026, 1, 2), writtenBy);
    }

    private void note(UUID pet, String category, String content) {
        database.update("INSERT INTO pet_care_notes (id, pet_id, category, content, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), pet, category, content);
    }

    private UUID reservation(MemberPrincipal guardian, UUID pet, LocalDateTime startsAt) {
        if (database.queryForObject("SELECT COUNT(*) FROM businesses WHERE business_number = '0000000611'", Integer.class) == 0) {
            database.update("""
                    INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                        contact_phone, address, categories, registration_status)
                    VALUES ('0000000611', ?, '콩이 병원', '대표', ?, '02-000-0000', '주소', 'hospital', 'approved')
                    """, member("transfer-clinic@example.test").id(), LocalDate.of(2020, 1, 1));
        }
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO reservations (id, business_number, category, source, status, starts_at, guardian_id, pet_id,
                    customer_name, pet_name, shared_items, created_at, updated_at)
                VALUES (?, '0000000611', 'hospital', 'petsaeng', 'confirmed', ?, ?, ?, '보호자', '콩이', 'profile',
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, id, startsAt, guardian.id(), pet);
        return id;
    }
}
