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
 *   <li>가상 동물병원 업체 두 곳을 승인된 상태로 만든다. 공공데이터 목록에 없던 병원이라 펫생이 직접 등록한 병원으로 올린다.
 *       하나는 평일·토요일 진료 병원(의사 1명), 하나는 24시간 응급 병원(의사 2명, 한 칸에 2건)이다.</li>
 *   <li>각 병원에 예약 몇 건을 넣는다(확인할 요청, 오늘·내일 확정 예약).</li>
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
    static final String SECOND_EMAIL = "hospital2@example.test";
    static final String SECOND_BUSINESS_NUMBER = "9990000002";

    /**
     * 가상 병원 하나
     *
     * @param open24Hours 24시간이면 요일별 운영시간 대신 늘 연다
     * @param capacity 한 칸(30분)에 받는 예약 수(진료하는 의사 수)
     */
    record DemoHospital(String email, String businessNumber, String name, String representative, LocalDate birthDate,
            String memberPhone, String address, String phone, double latitude, double longitude, boolean open24Hours,
            boolean nightCare, boolean emergency, String note, int capacity) {}

    static final java.util.List<DemoHospital> HOSPITALS = java.util.List.of(
            new DemoHospital(DEMO_EMAIL, DEMO_BUSINESS_NUMBER, "펫생 데모 동물병원", "김펫생", LocalDate.of(1988, 3, 15),
                    "01000000001", "서울특별시 마포구 월드컵북로 400 1층", "02-6000-0000", 37.5794, 126.8894,
                    false, false, false, "첫 방문은 전화로 예약해 주세요.", 1),
            new DemoHospital(SECOND_EMAIL, SECOND_BUSINESS_NUMBER, "펫생 24시 동물메디컬센터", "이하늘",
                    LocalDate.of(1985, 7, 9), "01000000002", "서울특별시 강남구 테헤란로 152 2층", "02-6000-0002",
                    37.5003, 127.0365, true, true, true, "24시간 응급 진료해요. 밤에는 오기 전에 전화 주세요.", 2));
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
            HOSPITALS.forEach(this::createHospital);
            // 예전 데모 병원은 '공휴일은 휴진해요'를 메모로만 적었다. 공휴일 휴진 설정으로 옮긴다.
            database.update("""
                    UPDATE place_details SET holiday_mode = 'closed', note = ?
                    WHERE note = ? AND holiday_mode = 'open'
                    """, "첫 방문은 전화로 예약해 주세요.", "공휴일은 휴진해요. 첫 방문은 전화로 예약해 주세요.");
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

    private void createHospital(DemoHospital hospital) {
        var exists = database.queryForObject("SELECT COUNT(*) FROM businesses WHERE business_number = ?",
                Integer.class, hospital.businessNumber());
        if (exists != null && exists > 0) return;

        var memberId = database.query("SELECT id FROM members WHERE email = ?",
                (row, n) -> row.getObject("id", UUID.class), hospital.email()).stream().findFirst().orElseGet(() -> {
            var id = UUID.randomUUID();
            database.update("""
                    INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, id, hospital.email(), passwords.encode(DEMO_PASSWORD),
                    Sha256.hex("petsaeng-demo-hospital-ci-" + hospital.businessNumber()), hospital.representative(),
                    hospital.birthDate(), hospital.memberPhone());
            return id;
        });

        var now = Timestamp.from(Instant.now());
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status, reviewed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'hospital', 'approved', ?)
                """, hospital.businessNumber(), memberId, hospital.name(), hospital.representative(),
                LocalDate.of(2026, 11, 2), hospital.phone(), hospital.address(), now);
        var placeId = PetsaengPlaces.create(database, hospital.businessNumber(), hospital.name(), hospital.address(),
                hospital.phone(), hospital.latitude(), hospital.longitude());
        database.update("UPDATE businesses SET place_id = ? WHERE business_number = ?", placeId,
                hospital.businessNumber());

        database.update("""
                INSERT INTO place_details (place_id, open_24_hours, night_care, emergency, note, source, verified_on,
                    updated_by_member, updated_at)
                VALUES (?, ?, ?, ?, ?, 'business', ?, ?, ?)
                """, placeId, hospital.open24Hours(), hospital.nightCare(), hospital.emergency(), hospital.note(),
                LocalDate.now(ZoneId.of("Asia/Seoul")), memberId, now);
        // 24시간 병원은 공휴일에도 평소대로, 아니면 공휴일 휴진
        database.update("UPDATE place_details SET holiday_mode = ? WHERE place_id = ?",
                hospital.open24Hours() ? "open" : "closed", placeId);
        if (!hospital.open24Hours()) {
            // 평일 09–19(점심 13–14), 토 09–15, 일 휴무
            for (var day = 1; day <= 6; day++) {
                var saturday = day == 6;
                database.update("""
                        INSERT INTO place_hours (place_id, day_of_week, opens, closes, break_starts, break_ends)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """, placeId, day, Time.valueOf(LocalTime.of(9, 0)),
                        Time.valueOf(LocalTime.of(saturday ? 15 : 19, 0)),
                        saturday ? null : Time.valueOf(LocalTime.of(13, 0)),
                        saturday ? null : Time.valueOf(LocalTime.of(14, 0)));
            }
        }
        if (hospital.capacity() != 1) {
            database.update("""
                    INSERT INTO reservation_settings (business_number, slot_minutes, capacity, updated_at)
                    VALUES (?, 30, ?, ?)
                    """, hospital.businessNumber(), hospital.capacity(), now);
        }
        log.info("가상 동물병원 업체를 만들었어요: {} ({})", hospital.name(), hospital.email());
    }

    /** 가상 병원마다 예약 몇 건(확인할 요청, 오늘·내일 확정 예약). 그 병원에 예약이 하나도 없을 때만 넣는다. */
    private void createDemoReservations() {
        var today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        if (noReservations(DEMO_BUSINESS_NUMBER)) {
            reservation(DEMO_BUSINESS_NUMBER, "petsaeng", "requested", today.plusDays(2).atTime(10, 30), "이보호",
                    "01012345678", "콩이", "며칠째 밥을 잘 안 먹어요. 진료 받고 싶어요.");
            reservation(DEMO_BUSINESS_NUMBER, "phone", "confirmed", today.atTime(17, 0), "박하루", "01098765432", "보리",
                    "예방접종");
            reservation(DEMO_BUSINESS_NUMBER, "naver", "confirmed", today.plusDays(1).atTime(11, 0), "최다온",
                    "01055556666", "나비", "중성화 상담");
        }
        if (noReservations(SECOND_BUSINESS_NUMBER)) {
            reservation(SECOND_BUSINESS_NUMBER, "phone", "confirmed", today.plusDays(1).atTime(22, 0), "정새벽",
                    "01022223333", "초코", "밤에 구토를 해요");
            reservation(SECOND_BUSINESS_NUMBER, "walk_in", "confirmed", today.plusDays(1).atTime(22, 0), "한여름",
                    "01044445555", "두부", "다리를 절어요");
        }
    }

    private boolean noReservations(String businessNumber) {
        var count = database.queryForObject("SELECT COUNT(*) FROM reservations WHERE business_number = ?",
                Integer.class, businessNumber);
        return count != null && count == 0;
    }

    private void reservation(String businessNumber, String source, String status, LocalDateTime startsAt,
            String customer, String phone, String pet, String note) {
        var now = Timestamp.from(Instant.now());
        database.update("""
                INSERT INTO reservations (id, business_number, category, source, status, starts_at, customer_name,
                    customer_phone, pet_name, request_note, created_at, updated_at)
                VALUES (?, ?, 'hospital', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), businessNumber, source, status, startsAt, customer, phone, pet, note,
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
