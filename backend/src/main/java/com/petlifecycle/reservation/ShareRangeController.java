package com.petlifecycle.reservation;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 업종별로 업체에 보여 줄 범위(설정 > 정보 공유). 내 반려동물 모두에 똑같이 쓴다.
 * 예약 요청 화면을 채우는 처음 값일 뿐이라, 바꿔도 이미 동의한 예약은 그대로다.
 */
@RestController
@RequestMapping("/api/me/share-ranges")
class ShareRangeController {

    /** 지금 보호자가 예약할 수 있는 업종과 처음 값. 업종을 열 때 여기에 더한다. */
    private static final Map<String, List<String>> DEFAULTS = Map.of(
            "hospital", List.of("profile", "weight", "allergy", "health", "behavior", "vaccine"));

    private final JdbcTemplate database;

    ShareRangeController(JdbcTemplate database) {
        this.database = database;
    }

    /** 업종 → 보여 줄 항목 */
    @GetMapping
    Map<String, List<String>> ranges(@AuthenticationPrincipal MemberPrincipal member) {
        var ranges = new HashMap<>(DEFAULTS);
        database.query("SELECT category, items FROM member_share_ranges WHERE member_id = ?", row -> {
            if (DEFAULTS.containsKey(row.getString("category"))) {
                ranges.put(row.getString("category"), PetSharing.parse(row.getString("items")));
            }
        }, member.id());
        return ranges;
    }

    record Range(List<String> items) {}

    @PutMapping("/{category}")
    @Transactional
    Map<String, List<String>> save(@PathVariable("category") String category, @RequestBody Range input,
            @AuthenticationPrincipal MemberPrincipal member) {
        if (!DEFAULTS.containsKey(category)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (input == null || input.items() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var items = PetSharing.join(input.items());
        var now = Timestamp.from(Instant.now());
        if (database.update("UPDATE member_share_ranges SET items = ?, updated_at = ? WHERE member_id = ? AND category = ?",
                items, now, member.id(), category) == 0) {
            database.update("INSERT INTO member_share_ranges (member_id, category, items, updated_at) VALUES (?, ?, ?, ?)",
                    member.id(), category, items, now);
        }
        return ranges(member);
    }
}
