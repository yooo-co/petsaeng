package com.petlifecycle.dev;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 로컬 개발용 데이터: 가상 동물병원을 한 번만 만들고, 예전 테스트 업체 계정은 지운다. */
@SpringBootTest
@Transactional
class DemoDataTest {

    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;
    @Autowired TransactionTemplate transaction;

    @Test
    void createsTheDemoHospitalOnceAndRemovesTheOldTestBusiness() {
        var old = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, 'unused', ?, '옛 테스트', ?, '01000000000')
                """, old, DemoData.OLD_TEST_EMAIL, old.toString().replace("-", "").repeat(2), LocalDate.of(1980, 1, 1));
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status)
                VALUES ('0000000401', ?, '옛 테스트 업체', '옛 테스트', ?, '02-000-0000', '주소', 'hospital', 'approved')
                """, old, LocalDate.of(2020, 1, 1));

        var pending = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, 'business-pending@example.test', 'unused', ?, '심사 대기', ?, '01000000000')
                """, pending, pending.toString().replace("-", "").repeat(2), LocalDate.of(1980, 1, 1));

        var demo = new DemoData(database, passwords, transaction);
        demo.run(null);
        demo.run(null);

        assertEquals(0, database.queryForObject("SELECT COUNT(*) FROM members WHERE email = ?", Integer.class,
                DemoData.OLD_TEST_EMAIL));
        assertEquals(0, database.queryForObject(
                "SELECT COUNT(*) FROM businesses WHERE business_number = '0000000401'", Integer.class));
        var business = database.queryForMap("""
                SELECT b.registration_status, b.place_id, p.source, m.password_hash,
                       (SELECT COUNT(*) FROM place_hours h WHERE h.place_id = p.id) AS days
                FROM businesses b JOIN places p ON p.id = b.place_id JOIN members m ON m.id = b.applicant_id
                WHERE b.business_number = ?
                """, DemoData.DEMO_BUSINESS_NUMBER);
        assertEquals("approved", business.get("registration_status"));
        assertEquals("petsaeng", business.get("source"));
        assertEquals(6L, ((Number) business.get("days")).longValue());
        assertTrue(passwords.matches(DemoData.DEMO_PASSWORD, (String) business.get("password_hash")));
        assertEquals(1, database.queryForObject("SELECT COUNT(*) FROM members WHERE email = ?", Integer.class,
                DemoData.DEMO_EMAIL));
        assertEquals("pending@example.test", database.queryForObject("SELECT email FROM members WHERE id = ?",
                String.class, pending), "긴 테스트 아이디를 짧게 바꾼다");
        assertEquals(3, database.queryForObject("SELECT COUNT(*) FROM reservations WHERE business_number = ?",
                Integer.class, DemoData.DEMO_BUSINESS_NUMBER), "예약은 처음 한 번만 넣는다");

        var second = database.queryForMap("""
                SELECT d.open_24_hours, s.capacity, m.password_hash
                FROM businesses b JOIN place_details d ON d.place_id = b.place_id
                JOIN reservation_settings s ON s.business_number = b.business_number
                JOIN members m ON m.id = b.applicant_id
                WHERE b.business_number = ? AND b.registration_status = 'approved'
                """, DemoData.SECOND_BUSINESS_NUMBER);
        assertEquals(true, second.get("open_24_hours"), "두 번째 병원은 24시간");
        assertEquals(2, ((Number) second.get("capacity")).intValue(), "의사 2명이라 한 칸에 2건");
        assertTrue(passwords.matches(DemoData.DEMO_PASSWORD, (String) second.get("password_hash")));
        assertEquals(2, database.queryForObject("SELECT COUNT(*) FROM reservations WHERE business_number = ?",
                Integer.class, DemoData.SECOND_BUSINESS_NUMBER));
    }
}
