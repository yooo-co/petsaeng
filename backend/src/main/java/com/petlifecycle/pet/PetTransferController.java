package com.petlifecycle.pet;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;
import com.petlifecycle.reservation.ReservationEvents;
import com.petlifecycle.security.MemberPrincipal;
import com.petlifecycle.trial.TrialAccounts;

/**
 * 보호자가 바뀔 때(입양·양도) 반려동물과 기록을 새 보호자에게 넘긴다.
 * <ul>
 * <li>주인만 링크를 만들고 멈출 수 있다. 링크는 7일 동안 한 명이 받을 수 있고, 새로 만들면 앞의 것은 못 쓴다.</li>
 * <li>건강에 필요한 기록(진료·건강검진·예방접종·투약, 병원이 남긴 기록, 알레르기·질병·성격, 몸무게)은 늘 넘긴다.
 *     직접 적은 미용·기타 기록과 기타 특이사항은 뺄 수 있고, 빼면 수락할 때 지운다.</li>
 * <li>수락하면 새 프로필을 만들지 않고 주인만 바꾼다. 이전 보호자와 가족은 더 볼 수 없고, 병원 정보 공유도 멈춘다.</li>
 * <li>이전 보호자의 다가오는 예약은 넘기지 않는다. 새 보호자에게는 이전 보호자의 개인정보를 보여 주지 않는다.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetTransferController {

    static final List<String> OPTIONAL = List.of("daily", "care_other");
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final int DAYS = 7;

    private final JdbcTemplate database;
    private final ReservationEvents events;

    PetTransferController(JdbcTemplate database, ReservationEvents events) {
        this.database = database;
        this.events = events;
    }

    /**
     * 넘겨주기 창에 보일 지금 상태
     *
     * @param expiresAt 아직 받지 않은 링크가 끝나는 때. 없으면 null
     * @param family 함께 돌보는 가족 수(넘기면 더 볼 수 없다)
     * @param upcoming 내가 잡아 둔 다가오는 예약 수(넘어가지 않는다)
     */
    record State(OffsetDateTime expiresAt, int family, int upcoming) {}

    record TransferInput(List<String> items) {}
    record Token(String token) {}

    /**
     * 받는 사람이 수락하기 전에 보는 내용. 이전 보호자가 누구인지는 담지 않는다.
     *
     * @param health 건강 기록 수(진료·건강검진·예방접종·투약, 병원이 남긴 기록)
     * @param daily 함께 넘어오는 미용·기타 기록 수
     * @param notes 함께 넘어오는 특이사항 수
     */
    record Preview(String name, String species, String breed, String sex, LocalDate birthDate, int health, int daily,
            int notes, OffsetDateTime expiresAt) {}

    @GetMapping("/pets/{petId}/transfer")
    State state(@PathVariable("petId") UUID petId, @AuthenticationPrincipal MemberPrincipal member) {
        requireOwner(petId, member, false);
        var pending = database.query("""
                SELECT expires_at FROM pet_transfers
                WHERE pet_id = ? AND accepted_by IS NULL AND expires_at > CURRENT_TIMESTAMP
                """, (row, n) -> row.getObject("expires_at", OffsetDateTime.class), petId).stream().findFirst().orElse(null);
        return new State(pending, count("SELECT COUNT(*) FROM pet_family_members WHERE pet_id = ?", petId),
                count("""
                        SELECT COUNT(*) FROM reservations
                        WHERE pet_id = ? AND status IN ('requested', 'confirmed') AND starts_at > ?
                        """, petId, LocalDateTime.now(KOREA)));
    }

    @PostMapping(value = "/pets/{petId}/transfer", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Token create(@PathVariable("petId") UUID petId, @RequestBody TransferInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        requireOwner(petId, member, true);
        if (input == null || input.items() == null || !OPTIONAL.containsAll(input.items())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        dropPending(petId);
        var token = UUID.randomUUID().toString();
        var now = OffsetDateTime.now();
        database.update("""
                INSERT INTO pet_transfers (id, token_hash, pet_id, from_member, items, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), Sha256.hex(token), petId, member.id(),
                String.join(",", OPTIONAL.stream().filter(input.items()::contains).toList()), now, now.plusDays(DAYS));
        return new Token(token);
    }

    /** 보낸 링크를 멈춘다. */
    @DeleteMapping("/pets/{petId}/transfer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void cancel(@PathVariable("petId") UUID petId, @AuthenticationPrincipal MemberPrincipal member) {
        requireOwner(petId, member, true);
        dropPending(petId);
    }

    @PostMapping(value = "/transfers/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    Preview preview(@RequestBody Token input, @AuthenticationPrincipal MemberPrincipal member) {
        var transfer = find(input, member, false);
        return database.queryForObject("""
                SELECT p.name, p.species, p.breed, p.sex, p.birth_date,
                    (SELECT COUNT(*) FROM pet_notebook_entries e WHERE e.pet_id = p.id AND e.kind = 'record'
                        AND (e.written_by IS NOT NULL OR e.category NOT IN ('grooming', 'other'))) AS health,
                    (SELECT COUNT(*) FROM pet_notebook_entries e WHERE e.pet_id = p.id AND e.kind = 'record'
                        AND e.written_by IS NULL AND e.category IN ('grooming', 'other')) AS daily,
                    (SELECT COUNT(*) FROM pet_care_notes n WHERE n.pet_id = p.id AND n.category <> 'other') AS notes,
                    (SELECT COUNT(*) FROM pet_care_notes n WHERE n.pet_id = p.id AND n.category = 'other') AS other_notes
                FROM pets p WHERE p.id = ?
                """, (row, n) -> new Preview(row.getString("name"), row.getString("species"), row.getString("breed"),
                        row.getString("sex"), row.getObject("birth_date", LocalDate.class), row.getInt("health"),
                        transfer.items().contains("daily") ? row.getInt("daily") : 0,
                        row.getInt("notes") + (transfer.items().contains("care_other") ? row.getInt("other_notes") : 0),
                        transfer.expiresAt()), transfer.petId());
    }

    @PostMapping(value = "/transfers/accept", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    Accepted accept(@RequestBody Token input, @AuthenticationPrincipal MemberPrincipal member) {
        var transfer = find(input, member, true);
        var pet = transfer.petId();
        var family = database.query("SELECT member_id FROM pet_family_members WHERE pet_id = ?",
                (row, n) -> row.getObject("member_id", UUID.class), pet);
        if (!transfer.items().contains("daily")) {
            database.update("""
                    DELETE FROM pet_notebook_entries
                    WHERE pet_id = ? AND written_by IS NULL AND category IN ('grooming', 'other')
                    """, pet);
        }
        if (!transfer.items().contains("care_other")) {
            database.update("DELETE FROM pet_care_notes WHERE pet_id = ? AND category = 'other'", pet);
        }
        database.update("DELETE FROM pet_family_members WHERE pet_id = ?", pet);
        database.update("DELETE FROM pet_family_invites WHERE pet_id = ?", pet);
        // 이전 보호자의 다가오는 예약은 그 사람 것으로 남기고 수첩과만 떼어 놓는다. 병원 정보 공유는 모두 멈춘다.
        database.update("UPDATE reservations SET shared_items = NULL, shared_at = NULL WHERE pet_id = ?", pet);
        database.update("UPDATE reservations SET pet_id = NULL WHERE pet_id = ? AND starts_at > ?", pet,
                LocalDateTime.now(KOREA));
        database.update("UPDATE pets SET owner_id = ? WHERE id = ?", member.id(), pet);
        database.update("UPDATE pet_transfers SET accepted_by = ?, accepted_at = ? WHERE id = ?", member.id(),
                OffsetDateTime.now(), transfer.id());
        // 이전 보호자와 가족의 열린 수첩에서도 바로 사라지게 한다.
        events.publishToMembers(family, "transferred");
        events.publishToMembers(List.of(transfer.from()), "transferred");
        return new Accepted(pet);
    }

    record Accepted(UUID petId) {}

    private record Transfer(UUID id, UUID petId, UUID from, List<String> items, OffsetDateTime expiresAt) {}

    /** 지금 받을 수 있는 링크. 없거나 쓰였거나 끝났으면 404, 내가 만든 링크면 409 */
    private Transfer find(Token input, MemberPrincipal member, boolean lock) {
        if (input == null || input.token() == null || !input.token().matches("[0-9a-f-]{36}")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var transfer = database.query("""
                SELECT t.id, t.pet_id, t.from_member, t.items, t.expires_at FROM pet_transfers t
                JOIN pets p ON p.id = t.pet_id AND p.owner_id = t.from_member
                WHERE t.token_hash = ? AND t.accepted_by IS NULL AND t.expires_at > CURRENT_TIMESTAMP
                """ + (lock ? " FOR UPDATE" : ""), (row, n) -> new Transfer(row.getObject("id", UUID.class),
                        row.getObject("pet_id", UUID.class), row.getObject("from_member", UUID.class),
                        List.of(row.getString("items").split(",")), row.getObject("expires_at", OffsetDateTime.class)),
                Sha256.hex(input.token())).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (transfer.from().equals(member.id())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        // 체험 계정은 여러 사람이 같이 쓰고 데이터가 지워지므로, 체험과 실제 회원 사이로는 넘길 수 없다.
        if (TrialAccounts.isMember(transfer.from()) != TrialAccounts.isMember(member.id())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return transfer;
    }

    private void dropPending(UUID petId) {
        database.update("DELETE FROM pet_transfers WHERE pet_id = ? AND accepted_by IS NULL", petId);
    }

    /** 주인만 넘길 수 있다(관리 권한이 있는 가족도 안 된다). 아니면 404 */
    private void requireOwner(UUID petId, MemberPrincipal member, boolean lock) {
        if (database.query("SELECT id FROM pets WHERE id = ? AND owner_id = ?" + (lock ? " FOR UPDATE" : ""),
                (row, n) -> row.getObject("id", UUID.class), petId, member.id()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private int count(String sql, Object... args) {
        var count = database.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}
