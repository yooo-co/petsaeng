package com.petlifecycle.pet;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/** 반려동물 특이사항(pet_care_notes)을 읽고 쓴다. 권한 검사는 부르는 쪽에서 한다. */
@Repository
class CareNotes {

    /** 화면과 AI에 보이는 이름. 보여 주는 순서도 이 순서다(몸에 탈이 나는 것 먼저). */
    static final Map<String, String> LABELS = new LinkedHashMap<>();
    static {
        LABELS.put("allergy", "알레르기");
        LABELS.put("health", "질병·약");
        LABELS.put("behavior", "성격·주의");
        LABELS.put("other", "기타");
    }

    private static final int MAX_PER_PET = 20;
    private static final int MAX_CONTENT = 500;

    private static final String ORDER = """
             ORDER BY CASE n.category WHEN 'allergy' THEN 1 WHEN 'health' THEN 2 WHEN 'behavior' THEN 3 ELSE 4 END,
                      n.created_at, n.id
            """;

    private static final RowMapper<CareNote> ROW = (row, index) -> new CareNote(row.getObject("id", UUID.class),
            row.getObject("pet_id", UUID.class), row.getString("category"), row.getString("content"));

    private final JdbcTemplate database;

    CareNotes(JdbcTemplate database) {
        this.database = database;
    }

    /** @param category allergy, health, behavior, other */
    record CareNote(UUID id, UUID petId, String category, String content) {}

    record CareNoteInput(String category, String content) {}

    List<CareNote> of(UUID petId) {
        return database.query("SELECT n.id, n.pet_id, n.category, n.content FROM pet_care_notes n WHERE n.pet_id = ?"
                + ORDER, ROW, petId);
    }

    /** 회원이 볼 수 있는(내 것이거나 공유받은) 모든 반려동물의 특이사항. 키는 반려동물 id */
    Map<UUID, List<CareNote>> visibleTo(UUID memberId) {
        return database.query("""
                SELECT n.id, n.pet_id, n.category, n.content FROM pet_care_notes n JOIN pets p ON p.id = n.pet_id
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                """ + ORDER, ROW, memberId, memberId).stream().collect(Collectors.groupingBy(CareNote::petId));
    }

    CareNote find(UUID id) {
        return database.query("SELECT n.id, n.pet_id, n.category, n.content FROM pet_care_notes n WHERE n.id = ?",
                ROW, id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    CareNote add(UUID petId, CareNoteInput input) {
        var content = check(input);
        var count = database.queryForObject("SELECT COUNT(*) FROM pet_care_notes WHERE pet_id = ?", Integer.class, petId);
        if (count != null && count >= MAX_PER_PET) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "특이사항은 " + MAX_PER_PET + "개까지 남길 수 있어요.");
        }
        var note = new CareNote(UUID.randomUUID(), petId, input.category(), content);
        database.update("INSERT INTO pet_care_notes (id, pet_id, category, content, created_at) VALUES (?, ?, ?, ?, ?)",
                note.id(), petId, note.category(), content, Timestamp.from(Instant.now()));
        return note;
    }

    CareNote update(CareNote current, CareNoteInput input) {
        var content = check(input);
        database.update("UPDATE pet_care_notes SET category = ?, content = ? WHERE id = ?", input.category(), content,
                current.id());
        return new CareNote(current.id(), current.petId(), input.category(), content);
    }

    void delete(UUID id) {
        database.update("DELETE FROM pet_care_notes WHERE id = ?", id);
    }

    private static String check(CareNoteInput input) {
        if (input == null || input.category() == null || !LABELS.containsKey(input.category())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return Inputs.required(input.content(), MAX_CONTENT);
    }
}
