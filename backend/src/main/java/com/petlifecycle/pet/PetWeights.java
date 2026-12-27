package com.petlifecycle.pet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/** 반려동물 몸무게(pet_weights)를 읽고 쓴다. 하루에 하나만 남긴다. 권한 검사는 부르는 쪽에서 한다. */
@Repository
class PetWeights {

    static final BigDecimal MAX_KG = new BigDecimal("150");
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private static final RowMapper<Weight> ROW = (row, index) -> new Weight(row.getObject("id", UUID.class),
            row.getObject("pet_id", UUID.class), row.getBigDecimal("weight_kg"),
            row.getObject("measured_on", LocalDate.class));

    private final JdbcTemplate database;

    PetWeights(JdbcTemplate database) {
        this.database = database;
    }

    /** @param kg 몸무게(kg, 소수 둘째 자리까지) */
    record Weight(UUID id, UUID petId, BigDecimal kg, LocalDate date) {}

    record WeightInput(BigDecimal kg, LocalDate date) {}

    /** 최근 것부터 */
    List<Weight> of(UUID petId) {
        return database.query("SELECT id, pet_id, weight_kg, measured_on FROM pet_weights WHERE pet_id = ?"
                + " ORDER BY measured_on DESC", ROW, petId);
    }

    /** 회원이 볼 수 있는(내 것이거나 공유받은) 모든 반려동물의 몸무게. 키는 반려동물 id */
    Map<UUID, List<Weight>> visibleTo(UUID memberId) {
        return database.query("""
                SELECT w.id, w.pet_id, w.weight_kg, w.measured_on FROM pet_weights w JOIN pets p ON p.id = w.pet_id
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.owner_id = ? OR family.member_id IS NOT NULL
                ORDER BY w.measured_on DESC
                """, ROW, memberId, memberId).stream().collect(Collectors.groupingBy(Weight::petId));
    }

    Weight find(UUID id) {
        return database.query("SELECT id, pet_id, weight_kg, measured_on FROM pet_weights WHERE id = ?", ROW, id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 새로 적는다. 그날 적은 것이 있으면 새 값으로 바꾼다. */
    void add(UUID petId, WeightInput input) {
        check(input);
        if (database.update("UPDATE pet_weights SET weight_kg = ? WHERE pet_id = ? AND measured_on = ?", input.kg(), petId,
                input.date()) == 0) {
            database.update("INSERT INTO pet_weights (id, pet_id, weight_kg, measured_on) VALUES (?, ?, ?, ?)",
                    UUID.randomUUID(), petId, input.kg(), input.date());
        }
    }

    void update(Weight current, WeightInput input) {
        check(input);
        var taken = database.queryForObject("""
                SELECT COUNT(*) FROM pet_weights WHERE pet_id = ? AND measured_on = ? AND id <> ?
                """, Integer.class, current.petId(), input.date(), current.id());
        if (taken != null && taken > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "그날 적은 몸무게가 이미 있어요. 다른 날짜를 골라 주세요.");
        }
        database.update("UPDATE pet_weights SET weight_kg = ?, measured_on = ? WHERE id = ?", input.kg(), input.date(),
                current.id());
    }

    void delete(UUID id) {
        database.update("DELETE FROM pet_weights WHERE id = ?", id);
    }

    private static void check(WeightInput input) {
        if (input == null || input.kg() == null || input.kg().signum() <= 0 || input.kg().compareTo(MAX_KG) > 0
                || input.kg().stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "몸무게를 kg으로 적어 주세요. 예: 5.4");
        }
        if (input.date() == null || input.date().isAfter(LocalDate.now(KOREA))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잰 날짜를 확인해 주세요.");
        }
    }
}
