package com.petlifecycle.dev;

import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.petlifecycle.common.Sha256;
import com.petlifecycle.place.PetsaengPlaces;

/**
 * 로컬 개발용 데이터. bootRun으로 띄울 때만 돈다(build.gradle의 petsaeng.demo-data).
 *
 * <ul>
 *   <li>가상 동물병원 업체 하나를 승인된 상태로 만든다. 공공데이터 목록에 없던 병원이라 펫생이 직접 등록한 병원으로 올린다.</li>
 *   <li>그 병원에 예약 몇 건을 넣는다(확인할 요청 하나, 오늘·내일 확정 예약).</li>
 *   <li>예전 개발용 테스트 업체 계정(business-approved@example.test)과 그 데이터를 지운다.</li>
 *   <li>예전 긴 테스트 아이디를 짧게 바꾼다(demo-hospital → hospital, business-pending → pending).</li>
 * </ul>
 * 여러 번 돌아도 결과가 같다.
 */
@Component
@ConditionalOnProperty(name = "petsaeng.demo-data", havingValue = "true")
class DemoData implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoData.class);

    static final String DEMO_EMAIL = "hospital@example.test";
    /** 예전 아이디 → 지금 아이디 */
    static final Map<String, String> RENAMED = Map.of(
            "demo-hospital@example.test", DEMO_EMAIL,
            "business-pending@example.test", "pending@example.test");
    static final String DEMO_PASSWORD = "00000000";
    static final String DEMO_BUSINESS_NUMBER = "9990000001";
    static final String OLD_TEST_EMAIL = "business-approved@example.test";

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final TransactionTemplate transaction;

    DemoData(JdbcTemplate database, PasswordEncoder passwords, TransactionTemplate transaction) {
        this.database = database;
        this.passwords = passwords;
        this.transaction = transaction;
    }

    @Override
    public void run(ApplicationArguments args) {
        transaction.executeWithoutResult(status -> {
            removeMember(OLD_TEST_EMAIL);
            RENAMED.forEach(this::renameMember);
            createDemoHospital();
            createDemoReservations();
        });
    }

    /** 새 아이디가 아직 없을 때만 바꾼다(여러 번 돌아도 같다). */
    private void renameMember(String from, String to) {
        var changed = database.update("""
                UPDATE members SET email = ? WHERE email = ?
                  AND NOT EXISTS (SELECT 1 FROM members WHERE email = ?)
                """, to, from, to);
        if (changed > 0) log.info("테스트 아이디를 바꿨어요: {} → {}", from, to);
    }

    private void createDemoHospital() {
        var exists = database.queryForObject("SELECT COUNT(*) FROM businesses WHERE business_number = ?",
                Integer.class, DEMO_BUSINESS_NUMBER);
        if (exists != null && exists > 0) return;

        var memberId = database.query("SELECT id FROM members WHERE email = ?",
                (row, n) -> row.getObject("id", UUID.class), DEMO_EMAIL).stream().findFirst().orElseGet(() -> {
            var id = UUID.randomUUID();
            database.update("""
                    INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, id, DEMO_EMAIL, passwords.encode(DEMO_PASSWORD), Sha256.hex("petsaeng-demo-hospital-ci"),
                    "김펫생", LocalDate.of(1988, 3, 15), "01000000001");
            return id;
        });

        var name = "펫생 데모 동물병원";
        var address = "서울특별시 마포구 월드컵북로 400 1층";
        var phone = "02-6000-0000";
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status, reviewed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'hospital', 'approved', ?)
                """, DEMO_BUSINESS_NUMBER, memberId, name, "김펫생", LocalDate.of(2026, 11, 2), phone, address,
                Timestamp.from(Instant.now()));
        var placeId = PetsaengPlaces.create(database, DEMO_BUSINESS_NUMBER, name, address, phone, 37.5794, 126.8894);
        database.update("UPDATE businesses SET place_id = ? WHERE business_number = ?", placeId, DEMO_BUSINESS_NUMBER);

        // 업체가 직접 넣은 운영 정보: 평일 09–19(점심 13–14), 토 09–15, 일 휴무
        database.update("""
                INSERT INTO place_details (place_id, open_24_hours, night_care, emergency, note, source, verified_on,
                    updated_by_member, updated_at)
                VALUES (?, FALSE, FALSE, FALSE, ?, 'business', ?, ?, ?)
                """, placeId, "공휴일은 휴진해요. 첫 방문은 전화로 예약해 주세요.",
                LocalDate.now(ZoneId.of("Asia/Seoul")), memberId, Timestamp.from(Instant.now()));
        for (var day = 1; day <= 6; day++) {
            var saturday = day == 6;
            database.update("""
                    INSERT INTO place_hours (place_id, day_of_week, opens, closes, break_starts, break_ends)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, placeId, day, Time.valueOf(LocalTime.of(9, 0)), Time.valueOf(LocalTime.of(saturday ? 15 : 19, 0)),
                    saturday ? null : Time.valueOf(LocalTime.of(13, 0)), saturday ? null : Time.valueOf(LocalTime.of(14, 0)));
        }
        log.info("가상 동물병원 업체를 만들었어요: {} ({})", name, DEMO_EMAIL);
    }

    /** 가상 병원에 예약 몇 건(확인할 요청 하나, 오늘·내일 확정 예약). 예약이 하나도 없을 때만 넣는다. */
    private void createDemoReservations() {
        var count = database.queryForObject("SELECT COUNT(*) FROM reservations WHERE business_number = ?",
                Integer.class, DEMO_BUSINESS_NUMBER);
        if (count == null || count > 0) return;
        var today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        reservation("petsaeng", "requested", today.plusDays(2).atTime(10, 30), "이보호", "01012345678", "콩이",
                "며칠째 밥을 잘 안 먹어요. 진료 받고 싶어요.");
        reservation("phone", "confirmed", today.atTime(17, 0), "박하루", "01098765432", "보리", "예방접종");
        reservation("naver", "confirmed", today.plusDays(1).atTime(11, 0), "최다온", "01055556666", "나비",
                "중성화 상담");
    }

    private void reservation(String source, String status, LocalDateTime startsAt, String customer, String phone,
            String pet, String note) {
        var now = Timestamp.from(Instant.now());
        database.update("""
                INSERT INTO reservations (id, business_number, category, source, status, starts_at, customer_name,
                    customer_phone, pet_name, request_note, created_at, updated_at)
                VALUES (?, ?, 'hospital', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), DEMO_BUSINESS_NUMBER, source, status, startsAt, customer, phone, pet, note,
                now, now);
    }

    /** 회원과 그 회원이 만든 업체·반려동물 데이터를 지운다. */
    private void removeMember(String email) {
        var ids = database.query("SELECT id FROM members WHERE email = ?",
                (row, n) -> row.getObject("id", UUID.class), email);
        for (var id : ids) {
            database.update("DELETE FROM reservations WHERE guardian_id = ?", id);
            database.update("DELETE FROM reservations WHERE business_number IN "
                    + "(SELECT business_number FROM businesses WHERE applicant_id = ?)", id);
            database.update("""
                    DELETE FROM business_documents WHERE business_number IN
                        (SELECT business_number FROM businesses WHERE applicant_id = ?)
                    """, id);
            database.update("DELETE FROM businesses WHERE applicant_id = ?", id);
            database.update("UPDATE businesses SET reviewed_by = NULL WHERE reviewed_by = ?", id);
            database.update("UPDATE place_details SET updated_by_member = NULL WHERE updated_by_member = ?", id);
            database.update("DELETE FROM pet_family_members WHERE member_id = ?", id);
            database.update("UPDATE pet_family_invites SET accepted_by = NULL WHERE accepted_by = ?", id);
            database.update("DELETE FROM pets WHERE owner_id = ?", id);
            database.update("DELETE FROM members WHERE id = ?", id);
            log.info("개발용 테스트 계정을 지웠어요: {}", email);
        }
    }
}
