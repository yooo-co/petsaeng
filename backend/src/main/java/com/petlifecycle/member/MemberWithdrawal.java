package com.petlifecycle.member;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.reservation.ReservationEvents;

/**
 * 회원 탈퇴와 복구, 기한이 지난 회원 삭제.
 * <ul>
 * <li>탈퇴하면 바로 로그인할 수 없고, 30일 동안 보관한 뒤 회원 정보와 반려동물 기록을 모두 지운다.
 *     그 안에 다시 본인확인하면 복구된다.</li>
 * <li>함께 돌보던 반려동물은 가족 한 명에게 넘길 수 있다. 가족은 이미 기록을 보고 있어 수락을 따로 받지 않고 주인만 바꾼다.
 *     넘긴 반려동물은 보관·삭제 대상이 아니고, 복구해도 돌아오지 않는다.</li>
 * <li>다가오는 예약 취소, 가족 공유와 병원 정보 공유 해제는 탈퇴할 때 바로 하고, 복구해도 되돌리지 않는다.</li>
 * <li>승인된 업체가 있으면 탈퇴할 수 없다(다른 보호자의 예약이 걸려 있다). 승인 전 신청은 탈퇴할 때 지운다.</li>
 * </ul>
 * members를 가리키는 표를 새로 만들면 {@link #delete}도 함께 고친다.
 */
@Component
class MemberWithdrawal {

    static final Duration KEPT = Duration.ofDays(30);
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final Logger log = LoggerFactory.getLogger(MemberWithdrawal.class);

    private final JdbcTemplate database;
    private final TransactionTemplate transaction;
    private final ReservationEvents events;

    MemberWithdrawal(JdbcTemplate database, TransactionTemplate transaction, ReservationEvents events) {
        this.database = database;
        this.transaction = transaction;
        this.events = events;
    }

    /**
     * 탈퇴한다. 업체를 운영하면 409, 넘겨받을 사람이 그 반려동물의 가족이 아니면 400
     *
     * @param handovers 반려동물과 넘겨받을 가족
     * @return 이때까지 복구할 수 있다
     */
    @Transactional
    OffsetDateTime withdraw(UUID member, Map<UUID, UUID> handovers) {
        if (database.query("SELECT id FROM members WHERE id = ? AND delete_after IS NULL FOR UPDATE",
                (row, n) -> row.getObject("id", UUID.class), member).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        // 먼저 지우고 남은 것을 본다. 그 사이 운영자가 승인했으면 남아 있어 탈퇴가 취소된다.
        database.update("""
                DELETE FROM business_documents WHERE business_number IN (
                    SELECT business_number FROM businesses WHERE applicant_id = ? AND registration_status <> 'approved')
                """, member);
        database.update("DELETE FROM businesses WHERE applicant_id = ? AND registration_status <> 'approved'", member);
        if (count("SELECT COUNT(*) FROM businesses WHERE applicant_id = ?", member) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }

        cancelUpcomingReservations(member);
        // 병원 정보 공유를 멈춘다. 가족이 내 반려동물로 잡은 예약도 마찬가지다.
        database.update("""
                UPDATE reservations SET shared_items = NULL, shared_at = NULL
                WHERE guardian_id = ? OR pet_id IN (SELECT id FROM pets WHERE owner_id = ?)
                """, member, member);
        dropPendingTransfers(member);
        database.update("DELETE FROM pet_family_invites WHERE pet_id IN (SELECT id FROM pets WHERE owner_id = ?)", member);
        handovers.forEach((pet, receiver) -> handOver(member, pet, receiver));

        // 넘기지 않은 반려동물은 가족에게도 더 보이지 않는다.
        var family = database.query("""
                SELECT f.member_id FROM pet_family_members f JOIN pets p ON p.id = f.pet_id WHERE p.owner_id = ?
                """, (row, n) -> row.getObject("member_id", UUID.class), member);
        database.update("""
                DELETE FROM pet_family_members
                WHERE member_id = ? OR pet_id IN (SELECT id FROM pets WHERE owner_id = ?)
                """, member, member);
        events.publishToMembers(family, "transferred");

        var deleteAfter = OffsetDateTime.now().plus(KEPT);
        database.update("UPDATE members SET delete_after = ?, session_version = session_version + 1 WHERE id = ?",
                deleteAfter, member);
        return deleteAfter;
    }

    /** 보관 기간이 남은 회원을 되살린다. 되살렸으면 true */
    boolean restore(UUID member) {
        return database.update("UPDATE members SET delete_after = NULL WHERE id = ? AND delete_after > ?",
                member, OffsetDateTime.now()) > 0;
    }

    /** 서버가 켜지고 조금 뒤, 그리고 한 시간마다 지운다. 무료 서버는 잠들 수 있어서 정해진 시각에만 돌리지 않는다. */
    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteExpired() {
        var expired = database.query("SELECT id FROM members WHERE delete_after <= ?",
                (row, n) -> row.getObject("id", UUID.class), OffsetDateTime.now());
        for (var member : expired) {
            try {
                transaction.executeWithoutResult(status -> {
                    // 막 복구한 회원을 지우지 않게 잠그고 다시 확인한다.
                    if (!database.query("SELECT id FROM members WHERE id = ? AND delete_after <= ? FOR UPDATE",
                            (row, n) -> row.getObject("id", UUID.class), member, OffsetDateTime.now()).isEmpty()) {
                        delete(member);
                    }
                });
                log.info("보관 기간이 지난 탈퇴 회원 1명을 지웠다");
            } catch (RuntimeException exception) {
                log.error("탈퇴 회원 삭제 실패({}): 다음에 다시 시도한다", member, exception);
            }
        }
    }

    private void cancelUpcomingReservations(UUID member) {
        var upcoming = "guardian_id = ? AND status IN ('requested', 'confirmed') AND starts_at > ?";
        var now = LocalDateTime.now(KOREA);
        var businesses = database.queryForList("SELECT DISTINCT business_number FROM reservations WHERE " + upcoming,
                String.class, member, now);
        database.update("""
                UPDATE reservations SET status = 'canceled', canceled_by = 'guardian', updated_at = CURRENT_TIMESTAMP
                WHERE\s""" + upcoming, member, now);
        businesses.forEach(business -> events.publish(business, "canceled"));
    }

    /** 내가 보냈거나 나에게 온, 아직 받지 않은 기록 넘겨주기를 없앤다. */
    private void dropPendingTransfers(UUID member) {
        var others = database.query("""
                SELECT CASE WHEN from_member = ? THEN to_member ELSE from_member END AS other FROM pet_transfers
                WHERE accepted_by IS NULL AND (from_member = ? OR to_member = ?)
                """, (row, n) -> row.getObject("other", UUID.class), member, member, member);
        database.update("DELETE FROM pet_transfers WHERE accepted_by IS NULL AND (from_member = ? OR to_member = ?)",
                member, member);
        events.publishToMembers(others, "transfer");
    }

    /** 다른 가족은 그대로 함께 본다. */
    private void handOver(UUID owner, UUID pet, UUID receiver) {
        if (database.update("DELETE FROM pet_family_members WHERE pet_id = ? AND member_id = ?", pet, receiver) == 0
                || database.update("UPDATE pets SET owner_id = ? WHERE id = ? AND owner_id = ?", receiver, pet, owner) == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "가족이 바뀌었어요. 새로고침하고 다시 골라 주세요.");
        }
        events.publishToMembers(List.of(receiver), "transferred");
    }

    /**
     * 회원과 반려동물 기록을 지운다. 병원의 예약 목록에는 예약이 있었다는 것(시각, 종류, 상태)만 남기고
     * 누구의 예약인지 알 수 있는 내용은 지운다.
     */
    private void delete(UUID member) {
        // 가족에게 넘긴 반려동물은 새 주인의 것이라, 다녀온 예약과의 연결과 이름을 남긴다.
        database.update("""
                UPDATE reservations SET pet_name = NULL, pet_species_note = NULL WHERE guardian_id = ?
                    AND (pet_id IS NULL OR pet_id IN (SELECT id FROM pets WHERE owner_id = ?))
                """, member, member);
        database.update("""
                UPDATE reservations SET guardian_id = NULL, customer_name = '탈퇴한 회원', customer_phone = NULL,
                    request_note = NULL, business_note = NULL, shared_items = NULL, shared_at = NULL
                WHERE guardian_id = ?
                """, member);
        database.update("DELETE FROM pet_transfers WHERE from_member = ? OR to_member = ? OR accepted_by = ?",
                member, member, member);
        database.update("DELETE FROM pet_family_invites WHERE accepted_by = ?", member);
        // 수첩 기록, 메모, 몸무게는 반려동물과 함께 지워진다.
        database.update("DELETE FROM pets WHERE owner_id = ?", member);
        database.update("UPDATE place_details SET updated_by_member = NULL WHERE updated_by_member = ?", member);
        database.update("UPDATE businesses SET reviewed_by = NULL WHERE reviewed_by = ?", member);
        // 간편 로그인 연결과 업종별 공유 범위는 회원과 함께 지워진다.
        database.update("DELETE FROM members WHERE id = ?", member);
    }

    private int count(String sql, Object... args) {
        var count = database.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}
