package com.petlifecycle.trial;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.petlifecycle.common.Sha256;
import com.petlifecycle.place.PetsaengPlaces;

/**
 * 체험 계정의 가상 데이터를 넣고, 여러 사람이 써서 바뀐 것을 처음 상태로 되돌린다.
 *
 * <p>날짜는 모두 '오늘'을 기준으로 만들어서 언제 들어와도 지난 기록과 다가오는 예약이 함께 보인다.
 * 서버가 켜질 때, 그리고 마지막으로 되돌린 지 {@link #STALE}가 지난 뒤 누가 체험을 시작할 때 다시 만든다.
 * 다른 사람이 쓰는 중이면({@link #QUIET} 안에 요청이 있었으면) 미룬다. 되돌리는 대상은 {@link TrialAccounts}의 것뿐이다.
 */
@Component
public class TrialData {

    private static final Logger log = LoggerFactory.getLogger(TrialData.class);
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    static final Duration STALE = Duration.ofHours(1);
    static final Duration QUIET = Duration.ofMinutes(20);
    /** 계속 누가 쓰고 있어도 이만큼 지나면 되돌린다 */
    static final Duration LIMIT = Duration.ofHours(6);

    /** 형식만 맞고 어떤 비밀번호와도 맞지 않는 해시. 체험 계정은 이메일·비밀번호로 로그인할 수 없다. */
    private static final String NO_PASSWORD = "0".repeat(96);

    private final JdbcTemplate database;
    private final TransactionTemplate transaction;
    private final boolean enabled;
    private volatile Instant refreshedAt = Instant.MIN;
    private volatile Instant usedAt = Instant.MIN;
    private volatile Set<String> places = Set.of();

    TrialData(JdbcTemplate database, TransactionTemplate transaction,
            @Value("${petsaeng.trial.enabled:true}") boolean enabled) {
        this.database = database;
        this.transaction = transaction;
        this.enabled = enabled;
    }

    boolean enabled() {
        return enabled;
    }

    /** 체험 계정이 방금 무언가를 했다 */
    void touch() {
        usedAt = Instant.now();
    }

    boolean isTrialPlace(String placeId) {
        return places.contains(placeId.toLowerCase(java.util.Locale.ROOT));
    }

    /** 보호자 체험이 넘겨받을 강아지가 아직 기다리고 있는지 */
    boolean transferWaiting() {
        var waiting = database.queryForObject("SELECT COUNT(*) FROM pet_transfers WHERE token_hash = ? AND accepted_by IS NULL",
                Integer.class, Sha256.hex(TrialAccounts.MOVING_TOKEN));
        return waiting != null && waiting > 0;
    }

    @EventListener(ApplicationReadyEvent.class)
    void prepare() {
        if (!enabled) return;
        try {
            refresh();
        } catch (RuntimeException exception) {
            // 체험 데이터를 못 만들어도 서비스는 켜져 있어야 한다. 누가 체험을 시작할 때 다시 시도한다.
            log.warn("체험 데이터를 만들지 못했어요: {}", exception.getMessage());
        }
    }

    synchronized void refreshIfStale() {
        var now = Instant.now();
        var stale = refreshedAt.isBefore(now.minus(STALE)) && usedAt.isBefore(now.minus(QUIET));
        if (stale || refreshedAt.isBefore(now.minus(LIMIT))) refresh();
    }

    synchronized void refresh() {
        transaction.executeWithoutResult(status -> {
            clear();
            members();
            pets();
            var clinic = hospital(TrialAccounts.CLINIC, "펫생 체험 동물병원", "서울특별시 중구 세종대로 110",
                    "02-0000-0011", 37.5663, 126.9779);
            var nightClinic = hospital(TrialAccounts.NIGHT_CLINIC, "펫생 체험 응급동물센터", "서울특별시 종로구 세종대로 172",
                    "02-0000-0012", 37.5716, 126.9769);
            clinicInfo(clinic);
            nightClinicInfo(nightClinic);
            guardianReservations();
            clinicReservations();
            visitRecords();
            operatorData();
            places = Set.of(clinic.toString(), nightClinic.toString());
        });
        refreshedAt = Instant.now();
        log.info("체험 데이터를 처음 상태로 만들었어요.");
    }

    // ── 지우기 ──────────────────────────────────────────────

    private void clear() {
        // 넘겨주기로 주인이 바뀌었어도 체험용 반려동물은 모두 처음부터 다시 만든다.
        for (var pet : TrialAccounts.PETS) database.update("DELETE FROM pets WHERE id = ?", pet);
        for (var member : TrialAccounts.MEMBERS) {
            database.update("DELETE FROM reservations WHERE guardian_id = ?", member);
            database.update("DELETE FROM pets WHERE owner_id = ?", member);
            database.update("DELETE FROM pet_family_members WHERE member_id = ?", member);
            database.update("DELETE FROM member_share_ranges WHERE member_id = ?", member);
        }
        for (var number : TrialAccounts.BUSINESSES) {
            database.update("DELETE FROM reservations WHERE business_number = ?", number);
            database.update("DELETE FROM reservation_blocks WHERE business_number = ?", number);
            database.update("DELETE FROM reservation_settings WHERE business_number = ?", number);
            database.update("DELETE FROM business_documents WHERE business_number = ?", number);
            database.update("DELETE FROM businesses WHERE business_number = ?", number);
        }
    }

    // ── 사람 ──────────────────────────────────────────────

    private void members() {
        member(TrialAccounts.GUARDIAN, "trial-guardian@example.test", "이하루", LocalDate.of(1994, 5, 12), "01000000011");
        member(TrialAccounts.HOSPITAL, "trial-hospital@example.test", "박다온", LocalDate.of(1983, 9, 3), "01000000012");
        member(TrialAccounts.FAMILY, "trial-family@example.test", "이바다", LocalDate.of(1997, 2, 20), "01000000013");
        member(TrialAccounts.APPLICANT, "trial-applicant@example.test", "최새봄", LocalDate.of(1990, 11, 8), "01000000014");
    }

    private void member(UUID id, String email, String name, LocalDate birthDate, String phone) {
        if (database.update("UPDATE members SET email = ?, password_hash = ?, full_name = ?, birth_date = ?, phone_number = ? WHERE id = ?",
                email, NO_PASSWORD, name, birthDate, phone, id) > 0) return;
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, email, NO_PASSWORD, Sha256.hex("petsaeng-trial-ci-" + id), name, birthDate, phone);
    }

    // ── 반려동물과 수첩 ──────────────────────────────────────────

    private void pets() {
        var today = today();
        database.update("""
                INSERT INTO pets (id, owner_id, name, species, birth_date, registration_number, sex, breed, neutered,
                    photo_data, photo_content_type, photo_version)
                VALUES (?, ?, '보리', 'dog', ?, '000000000000011', ?, '푸들', TRUE, ?, 'image/png', ?)
                """, TrialAccounts.ADULT_DOG, TrialAccounts.GUARDIAN, today.minusYears(8).minusMonths(3), "female",
                resource("trial/poodle.png"), UUID.randomUUID());
        careNote(TrialAccounts.ADULT_DOG, "allergy", "닭고기를 먹으면 귀와 발을 많이 긁어요.");
        careNote(TrialAccounts.ADULT_DOG, "health", "심장사상충 예방약을 한 달에 한 번 먹어요.");
        careNote(TrialAccounts.ADULT_DOG, "behavior", "진료대에 올라가면 떨어서 안고 있어야 해요.");
        careNote(TrialAccounts.ADULT_DOG, "behavior", "큰 소리를 무서워해요.");
        database.update("""
                INSERT INTO pets (id, owner_id, name, species, birth_date, registration_number, sex, breed, neutered)
                VALUES (?, ?, '콩이', 'dog', ?, '000000000000012', ?, '웰시코기', FALSE)
                """, TrialAccounts.PUPPY, TrialAccounts.GUARDIAN, today.minusDays(150), "male");
        careNote(TrialAccounts.PUPPY, "health", "이갈이 중이라 딱딱한 간식은 주지 않아요.");
        careNote(TrialAccounts.PUPPY, "behavior", "차를 타면 멀미를 해서 병원 가기 전에는 밥을 조금만 줘요.");
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, TRUE)",
                TrialAccounts.ADULT_DOG, TrialAccounts.FAMILY);
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, FALSE)",
                TrialAccounts.PUPPY, TrialAccounts.FAMILY);

        // 보리: 8살. 해마다 하는 관리와 요즘 살펴보는 증상
        var adult = TrialAccounts.ADULT_DOG;
        record(adult, "medical", "뒷다리 절뚝거림 진료", "계단을 내려온 뒤 오른쪽 뒷다리를 절었어요. 촉진과 엑스레이에서 뼈 이상은 없었고, 2주 동안 계단과 점프를 쉬기로 했어요.", 9);
        record(adult, "medication", "심장사상충 예방약", "저녁 먹고 바로 먹였어요. 토하지 않았어요.", 21);
        record(adult, "grooming", "전체 미용", "얼굴은 둥글게, 몸은 짧게. 귀 털도 정리했어요.", 26);
        record(adult, "vaccine", "종합백신 추가접종", "접종 뒤 이상 반응은 없었어요. 다음은 1년 뒤예요.", 40);
        record(adult, "medication", "심장사상충 예방약", "", 51);
        record(adult, "medical", "밤에 토해서 응급 진료", "닭고기 간식을 먹고 두 번 토했어요. 수액을 맞고 다음 날부터 괜찮아졌어요. 닭고기는 피하기로 했어요.", 75);
        record(adult, "grooming", "목욕과 발톱 정리", "", 82);
        record(adult, "medical", "스케일링", "어금니 하나를 뽑았어요. 양치를 하루 한 번으로 늘려요.", 190);
        record(adult, "vaccine", "광견병 예방접종", "", 335);
        record(adult, "checkup", "건강검진", "혈액검사는 모두 정상 범위였어요. 심장 소리도 괜찮다고 했어요.", 350);
        weight(adult, "5.4", 9);
        weight(adult, "5.2", 40);
        weight(adult, "5.1", 190);
        weight(adult, "5.0", 350);
        schedule(adult, "medication", "심장사상충 예방약 먹이기", "저녁 먹고 바로", 9);
        // '했어요'를 눌러 볼 수 있는 지난 일정과 오늘 일정
        schedule(adult, "medication", "관절 영양제 먹이기", "아침 사료에 섞어서", -1);
        schedule(adult, "other", "발톱 깎기", "", 0);
        schedule(adult, "vaccine", "광견병 예방접종", "작년 접종일에서 1년이 되는 날이에요.", 30);
        schedule(adult, "grooming", "미용 예약하기", "", 16);

        // 콩이: 5개월. 예방접종을 차례로 맞는 중
        var puppy = TrialAccounts.PUPPY;
        record(puppy, "vaccine", "종합백신 4차, 켄넬코프 2차", "주사 맞은 자리를 하루 정도 긁었어요.", 14);
        record(puppy, "other", "앞니가 빠졌어요", "이갈이를 시작했어요. 장난감에 피가 조금 묻어 있었어요.", 6);
        record(puppy, "medication", "구충제", "", 18);
        record(puppy, "vaccine", "종합백신 3차, 켄넬코프 1차", "", 28);
        record(puppy, "vaccine", "종합백신 2차, 코로나 장염 2차", "", 42);
        record(puppy, "medical", "무른 변 진료", "사료를 바꾸고 이틀 동안 변이 묽었어요. 검사에서 기생충은 없었고, 사료를 천천히 바꾸기로 했어요.", 50);
        record(puppy, "vaccine", "종합백신 1차, 코로나 장염 1차", "처음 병원에 간 날. 씩씩하게 맞았어요.", 56);
        record(puppy, "other", "우리 집에 온 날", "담요에서 푹 잤어요.", 70);
        weight(puppy, "6.1", 14);
        weight(puppy, "5.2", 28);
        weight(puppy, "4.3", 42);
        weight(puppy, "3.4", 56);
        schedule(puppy, "vaccine", "광견병 예방접종", "", 15);
        schedule(puppy, "medical", "중성화 수술 상담", "6개월이 지나면 상담하기로 했어요.", 35);
        schedule(puppy, "other", "퍼피 클래스 첫 수업", "간식과 긴 리드줄 챙기기", 4);

        // 두부: 이바다가 키우던 강아지. 보호자 체험에서 기록을 넘겨받아 볼 수 있다.
        var moving = TrialAccounts.MOVING_DOG;
        database.update("""
                INSERT INTO pets (id, owner_id, name, species, birth_date, registration_number, sex, breed, neutered)
                VALUES (?, ?, '두부', 'dog', ?, '000000000000013', ?, '비숑 프리제', TRUE)
                """, moving, TrialAccounts.FAMILY, today.minusYears(3).minusMonths(2), "male");
        careNote(moving, "allergy", "소고기를 먹으면 배에 붉은 점이 올라와요.");
        careNote(moving, "behavior", "처음 보는 강아지에게는 천천히 다가가야 해요.");
        record(moving, "vaccine", "종합백신 추가접종", "이상 반응은 없었어요.", 60);
        record(moving, "medical", "슬개골 검사", "왼쪽 1기라 미끄러운 바닥을 조심하라고 했어요.", 60);
        record(moving, "medication", "심장사상충 예방약", "", 24);
        record(moving, "grooming", "전체 미용", "", 30);
        weight(moving, "4.8", 60);
        database.update("""
                INSERT INTO pet_transfers (id, token_hash, pet_id, from_member, items, created_at, expires_at)
                VALUES (?, ?, ?, ?, 'daily,care_other', ?, ?)
                """, UUID.randomUUID(), Sha256.hex(TrialAccounts.MOVING_TOKEN), moving, TrialAccounts.FAMILY, now(),
                Timestamp.from(Instant.now().plus(Duration.ofDays(7))));
    }

    private void record(UUID pet, String category, String title, String notes, int daysAgo) {
        entry(pet, "record", category, title, notes, today().minusDays(daysAgo));
    }

    private void schedule(UUID pet, String category, String title, String notes, int daysLater) {
        entry(pet, "schedule", category, title, notes, today().plusDays(daysLater));
    }

    private void weight(UUID pet, String kg, int daysAgo) {
        database.update("INSERT INTO pet_weights (id, pet_id, weight_kg, measured_on) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), pet, new java.math.BigDecimal(kg), today().minusDays(daysAgo));
    }

    /** 같은 종류끼리는 넣은 순서대로 보인다. */
    private void careNote(UUID pet, String category, String content) {
        database.update("INSERT INTO pet_care_notes (id, pet_id, category, content, created_at) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), pet, category, content, now());
    }

    private void entry(UUID pet, String kind, String category, String title, String notes, LocalDate date) {
        database.update("""
                INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, notes, entry_date)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), pet, kind, category, title, notes, date);
    }

    // ── 병원 ──────────────────────────────────────────────

    private UUID hospital(String number, String name, String address, String phone, double latitude, double longitude) {
        business(number, TrialAccounts.HOSPITAL, name, "박다온", phone, address, "hospital", "approved", null);
        var place = PetsaengPlaces.create(database, number, name, address, phone, latitude, longitude);
        database.update("UPDATE places SET name = ?, operating = TRUE WHERE id = ?", name, place);
        PetsaengPlaces.updateContact(database, place, address, phone, latitude, longitude);
        database.update("UPDATE businesses SET place_id = ? WHERE business_number = ?", place, number);
        database.update("DELETE FROM place_hours WHERE place_id = ?", place);
        database.update("DELETE FROM place_details WHERE place_id = ?", place);
        return place;
    }

    private void business(String number, UUID applicant, String name, String representative, String phone,
            String address, String categories, String status, String rejectionReason) {
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status, rejection_reason, reviewed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, number, applicant, name, representative, LocalDate.of(2024, 3, 4), phone, address, categories,
                status, rejectionReason, "pending_review".equals(status) ? null : ago(Duration.ofDays(30)));
    }

    /** 매일 여는 병원. 평일은 저녁까지, 주말·공휴일은 짧게. 한 시간대에 2건까지 받는다. */
    private void clinicInfo(UUID place) {
        details(place, false, false, false, "첫 방문이면 예전 진료 기록을 가져와 주세요. 주차는 건물 뒤편에 할 수 있어요.");
        database.update("UPDATE place_details SET holiday_mode = 'hours', holiday_opens = ?, holiday_closes = ? WHERE place_id = ?",
                Time.valueOf(LocalTime.of(10, 0)), Time.valueOf(LocalTime.of(15, 0)), place);
        for (var day : DayOfWeek.values()) {
            var weekend = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
            database.update("""
                    INSERT INTO place_hours (place_id, day_of_week, opens, closes, break_starts, break_ends)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, place, day.getValue(), Time.valueOf(LocalTime.of(weekend ? 10 : 9, 0)),
                    Time.valueOf(LocalTime.of(weekend ? 15 : 19, 0)), weekend ? null : Time.valueOf(LocalTime.of(13, 0)),
                    weekend ? null : Time.valueOf(LocalTime.of(14, 0)));
        }
        settings(TrialAccounts.CLINIC, 2);
        block(TrialAccounts.CLINIC, at(9, 0, 0), at(10, 0, 0), "원장 학회 참석");
        block(TrialAccounts.CLINIC, at(5, 14, 0), at(5, 15, 0), "수술");
    }

    private void nightClinicInfo(UUID place) {
        details(place, true, true, true, "24시간 응급 진료해요. 밤에는 오기 전에 전화 주세요.");
        settings(TrialAccounts.NIGHT_CLINIC, 3);
    }

    private void details(UUID place, boolean open24Hours, boolean nightCare, boolean emergency, String note) {
        database.update("""
                INSERT INTO place_details (place_id, open_24_hours, night_care, emergency, note, source, verified_on,
                    updated_by_member, updated_at)
                VALUES (?, ?, ?, ?, ?, 'business', ?, ?, ?)
                """, place, open24Hours, nightCare, emergency, note, today(), TrialAccounts.HOSPITAL, now());
    }

    private void settings(String business, int capacity) {
        database.update("INSERT INTO reservation_settings (business_number, slot_minutes, capacity, updated_at) VALUES (?, 30, ?, ?)",
                business, capacity, now());
    }

    private void block(String business, LocalDateTime from, LocalDateTime to, String note) {
        database.update("""
                INSERT INTO reservation_blocks (id, business_number, starts_at, ends_at, note, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), business, from, to, note, now());
    }

    // ── 예약 ──────────────────────────────────────────────
    // 체험 동물병원은 어느 요일에나 10:00~12:30, 14:00~14:30에 열려 있어서 이 시각만 쓴다.

    /** 보호자의 예약: 화면에 나올 수 있는 상태를 모두 하나씩 이상 */
    private void guardianReservations() {
        var adult = TrialAccounts.ADULT_DOG;
        var puppy = TrialAccounts.PUPPY;
        // 다가오는 예약
        mine(TrialAccounts.CLINIC, puppy, "confirmed", at(1, 11, 0), "예방접종", "종합백신 5차 맞으러 가요.").save();
        mine(TrialAccounts.CLINIC, adult, "requested", at(3, 10, 30), "진료", "오른쪽 뒷다리를 다시 조금 절어요. 지난주에 진료받았어요.").save();
        mine(TrialAccounts.NIGHT_CLINIC, adult, "requested", at(5, 14, 0), "건강검진", "8살이라 심장 초음파도 받고 싶어요.")
                .movedFrom(at(4, 11, 0), "business").answered("그 시간에는 수술이 있어요. 이 시간은 괜찮으세요?").save();
        mine(TrialAccounts.CLINIC, puppy, "requested", at(7, 10, 0), "진료", "한쪽 귀를 자꾸 긁어요.")
                .movedFrom(at(6, 10, 0), "guardian").save();
        mine(TrialAccounts.NIGHT_CLINIC, puppy, "confirmed", at(12, 12, 0), "진료", "중성화 수술 상담을 받고 싶어요.")
                .movedFrom(at(11, 12, 0), "business").save();
        mine(TrialAccounts.CLINIC, adult, "confirmed", at(14, 10, 0), "건강검진", "1년에 한 번 하는 검진이에요.")
                .answered("혈액검사가 있어요. 전날 밤 10시부터는 물만 주세요.").save();
        // 지난 예약. 앞의 둘은 병원 체험에서 방문 기록을 보내 볼 수 있게 기록 없이 둔다.
        mine(TrialAccounts.CLINIC, puppy, "confirmed", at(-1, 11, 30), "건강검진", "우리 집에 온 뒤 첫 건강검진이에요.").save();
        mine(TrialAccounts.CLINIC, adult, "confirmed", at(-3, 10, 0), "진료", "눈곱이 자주 껴요.").save();
        mine(TrialAccounts.CLINIC, adult, "confirmed", at(-9, 10, 30), "진료", "계단을 내려온 뒤부터 다리를 절어요.").save();
        mine(TrialAccounts.CLINIC, puppy, "confirmed", at(-14, 11, 0), "예방접종", "종합백신 4차").save();
        mine(TrialAccounts.CLINIC, puppy, "confirmed", at(-28, 11, 0), "예방접종", "종합백신 3차").save();
        mine(TrialAccounts.CLINIC, adult, "confirmed", at(-40, 14, 0), "예방접종", null).save();
        mine(TrialAccounts.NIGHT_CLINIC, adult, "confirmed", at(-75, 23, 0), "진료", "닭고기 간식을 먹고 두 번 토했어요.").save();
        mine(TrialAccounts.CLINIC, adult, "requested", at(-2, 14, 30), "진료", "발톱이 갈라졌어요.").save();
        // 거절·취소
        mine(TrialAccounts.CLINIC, adult, "declined", at(2, 12, 30), "진료", "다리 상태를 다시 보고 싶어요.")
                .answered("그날은 예약이 모두 찼어요. 다른 날로 다시 요청해 주세요.").save();
        mine(TrialAccounts.CLINIC, puppy, "canceled", at(8, 14, 0), "진료", "예방접종 상담").canceledBy("guardian").save();
        mine(TrialAccounts.NIGHT_CLINIC, adult, "canceled", at(-20, 15, 0), "건강검진", null).canceledBy("business")
                .answered("검사 장비 점검으로 진료가 어려워졌어요. 죄송해요.").save();
        // 가족(이바다)이 보리로 요청한 예약
        booking(TrialAccounts.CLINIC, "petsaeng", "requested", at(4, 14, 30)).customer("이바다", "01000000013")
                .pet("보리", "dog", null).linked(TrialAccounts.FAMILY, adult).service("예방접종", "광견병 접종을 미리 맞을 수 있을까요?").save();
    }

    /** 병원이 보낸 방문 기록. 나머지 지난 예약은 병원 체험에서 직접 보내 볼 수 있게 비워 둔다. */
    private void visitRecords() {
        visitRecord(TrialAccounts.ADULT_DOG, 9, "뒷다리 절뚝거림 진료",
                "촉진과 엑스레이에서 뼈 이상은 없었어요. 염증을 줄이는 주사를 맞았어요.",
                "2주 동안 계단과 점프를 쉬어 주세요. 계속 절면 다시 와 주세요.");
        visitRecord(TrialAccounts.ADULT_DOG, 75, "밤에 토해서 응급 진료",
                "두 번 토한 뒤 탈수가 있어 수액을 맞았어요. 다른 이상은 없었어요.", "닭고기가 든 간식은 피해 주세요.");
        visitRecord(TrialAccounts.PUPPY, 28, "종합백신 3차, 켄넬코프 1차", "몸무게 5.2kg, 심장 소리와 체온은 정상이었어요.",
                "접종한 날은 목욕과 산책을 쉬어 주세요.");
    }

    /** 그날 적어 둔 같은 제목의 기록을, 그날 다녀온 예약의 병원이 보낸 것으로 바꾼다. */
    private void visitRecord(UUID pet, int daysAgo, String title, String notes, String careGuide) {
        var day = today().minusDays(daysAgo);
        database.query("""
                SELECT r.id, b.name FROM reservations r JOIN businesses b ON b.business_number = r.business_number
                WHERE r.pet_id = ? AND r.status = 'confirmed' AND r.starts_at >= ? AND r.starts_at < ?
                """, (row, n) -> database.update("""
                        UPDATE pet_notebook_entries SET notes = ?, care_guide = ?, reservation_id = ?, written_by = ?,
                            written_at = ? WHERE pet_id = ? AND entry_date = ? AND title = ?
                        """, notes, careGuide, row.getObject("id", UUID.class), row.getString("name"),
                        Timestamp.from(day.atTime(23, 30).atZone(KOREA).toInstant()), pet, day, title),
                pet, day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }

    /** 병원 화면에만 보이는 예약: 전화·네이버·카카오·방문으로 받은 것과 강아지가 아닌 동물 */
    private void clinicReservations() {
        guest(TrialAccounts.CLINIC, "phone", 0, 10, 0, "정가람", 21, "나비", "cat", null, "예방접종", "고양이 종합백신");
        guest(TrialAccounts.CLINIC, "naver", 0, 11, 30, "한여름", 22, "초코", "dog", null, "진료", "피부에 빨간 점이 생겼어요.");
        guest(TrialAccounts.CLINIC, "walk_in", 0, 12, 0, "오누리", 23, "두부", "dog", null, "진료", "발바닥을 베였어요.");
        guest(TrialAccounts.CLINIC, "kakao", 0, 14, 30, "서이든", 24, "토토", "rabbit", null, "진료", "앞니가 길게 자랐어요.");
        guest(TrialAccounts.CLINIC, "naver", 1, 10, 0, "강다솜", 25, "밤톨", "other", "고슴도치", "진료", "가시가 많이 빠져요.");
        guest(TrialAccounts.CLINIC, "phone", 1, 11, 0, "문하람", 26, "호두", "dog", null, "예방접종", null);
        guest(TrialAccounts.CLINIC, "kakao", 2, 10, 30, "윤슬기", 27, "치즈", "cat", null, "건강검진", "열 살이라 신장 수치를 보고 싶어요.");
        guest(TrialAccounts.CLINIC, "other", 2, 14, 0, "배도담", 28, "까미", "dog", null, "진료", "동물보호소에서 데려왔어요.");
        guest(TrialAccounts.CLINIC, "phone", 3, 12, 0, "신아라", 29, "뽀송", "small", null, "진료", "햄스터 볼이 부었어요.");
        guest(TrialAccounts.CLINIC, "naver", 6, 11, 0, "조은결", 30, "라떼", "dog", null, "건강검진", null);
        guest(TrialAccounts.CLINIC, "phone", -1, 10, 30, "홍보람", 31, "감자", "dog", null, "진료", null);
        guest(TrialAccounts.CLINIC, "naver", -1, 14, 0, "임누리", 32, "모카", "cat", null, "예방접종", null);
        guest(TrialAccounts.CLINIC, "walk_in", -3, 11, 0, "권마루", 33, "찹쌀", "dog", null, "진료", null);
        guest(TrialAccounts.CLINIC, "kakao", -5, 12, 0, "유나래", 34, "앵두", "bird", null, "진료", "깃털을 자꾸 뽑아요.");
        booking(TrialAccounts.CLINIC, "phone", "canceled", at(2, 11, 0)).customer("노을", "01000000035")
                .pet("망고", "dog", null).service("진료", null).canceledBy("business").answered("보호자가 전화로 취소했어요.").save();

        guest(TrialAccounts.NIGHT_CLINIC, "phone", 0, 21, 0, "정새벽", 41, "초롱", "dog", null, "진료", "저녁부터 숨을 가쁘게 쉬어요.");
        guest(TrialAccounts.NIGHT_CLINIC, "walk_in", 0, 23, 30, "양하늘", 42, "루루", "cat", null, "진료", "비닐을 삼킨 것 같아요.");
        guest(TrialAccounts.NIGHT_CLINIC, "phone", 1, 2, 0, "차미르", 43, "보들", "ferret", null, "진료", "기운이 없어요.");
        guest(TrialAccounts.NIGHT_CLINIC, "naver", -1, 22, 0, "전가온", 44, "쿠키", "dog", null, "진료", null);
    }

    private Booking mine(String business, UUID pet, String status, LocalDateTime startsAt, String service, String note) {
        return booking(business, "petsaeng", status, startsAt).customer("이하루", "01000000011")
                .pet(pet.equals(TrialAccounts.ADULT_DOG) ? "보리" : "콩이", "dog", null)
                .linked(TrialAccounts.GUARDIAN, pet).service(service, note)
                .sharing("profile,weight,allergy,health,behavior,vaccine");
    }

    private void guest(String business, String source, int day, int hour, int minute, String customer, int phone,
            String pet, String species, String speciesNote, String service, String note) {
        booking(business, source, "confirmed", at(day, hour, minute)).customer(customer, "010000000" + phone)
                .pet(pet, species, speciesNote).service(service, note).save();
    }

    private Booking booking(String business, String source, String status, LocalDateTime startsAt) {
        return new Booking(business, source, status, startsAt);
    }

    /** 예약 한 건. 필요한 것만 채우고 {@link #save()}로 넣는다. */
    private final class Booking {
        private final String business;
        private final String source;
        private final String status;
        private final LocalDateTime startsAt;
        private String customer;
        private String phone;
        private String pet;
        private String species;
        private String speciesNote;
        private UUID guardianId;
        private UUID petId;
        private String service;
        private String requestNote;
        private String businessNote;
        private LocalDateTime previousStartsAt;
        private String changedBy;
        private String canceledBy;
        private String sharedItems;

        private Booking(String business, String source, String status, LocalDateTime startsAt) {
            this.business = business;
            this.source = source;
            this.status = status;
            this.startsAt = startsAt;
        }

        Booking customer(String name, String number) {
            customer = name;
            phone = number;
            return this;
        }

        Booking pet(String name, String code, String note) {
            pet = name;
            species = code;
            speciesNote = note;
            return this;
        }

        Booking linked(UUID guardian, UUID linkedPet) {
            guardianId = guardian;
            petId = linkedPet;
            return this;
        }

        Booking service(String name, String note) {
            service = name;
            requestNote = note;
            return this;
        }

        Booking answered(String note) {
            businessNote = note;
            return this;
        }

        Booking movedFrom(LocalDateTime before, String by) {
            previousStartsAt = before;
            changedBy = by;
            return this;
        }

        Booking sharing(String items) {
            sharedItems = items;
            return this;
        }

        Booking canceledBy(String by) {
            canceledBy = by;
            return this;
        }

        void save() {
            // 지난 예약은 그 전에, 다가오는 예약은 요 며칠 사이에 들어온 것으로 한다.
            var past = startsAt.isBefore(LocalDateTime.now(KOREA));
            var created = past ? Timestamp.from(startsAt.minusDays(3).atZone(KOREA).toInstant()) : ago(Duration.ofHours(20));
            var updated = past ? created : ago(Duration.ofHours(3));
            database.update("""
                    INSERT INTO reservations (id, business_number, category, source, status, starts_at, service_name,
                        guardian_id, pet_id, customer_name, customer_phone, pet_name, pet_species, pet_species_note,
                        request_note, business_note, canceled_by, changed_by, previous_starts_at, created_at, updated_at,
                        shared_items, shared_at)
                    VALUES (?, ?, 'hospital', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), business, source, status, startsAt, service, guardianId, petId, customer, phone,
                    pet, species, speciesNote, requestNote, businessNote, canceledBy, changedBy, previousStartsAt,
                    created, updated, sharedItems, sharedItems == null ? null : created);
        }
    }

    // ── 운영자 ──────────────────────────────────────────────

    private void operatorData() {
        if (database.update("""
                UPDATE operators SET password_hash = ?, name = '체험 운영자', role = 'operator',
                    permissions = 'business_review,place_info,operator_admin', active = TRUE, must_change_password = FALSE, deleted_at = NULL
                WHERE id = ?
                """, NO_PASSWORD, TrialAccounts.OPERATOR) == 0) {
            database.update("""
                    INSERT INTO operators (id, login_id, password_hash, name, role, permissions, created_at)
                    VALUES (?, 'trial-operator', ?, '체험 운영자', 'operator', 'business_review,place_info,operator_admin', ?)
                    """, TrialAccounts.OPERATOR, NO_PASSWORD, now());
        }
        colleague(0, "trial-review", "한서준", "운영팀", "과장", "가입 심사 담당", "business_review", true, false);
        colleague(1, "trial-places", "윤가을", "고객지원팀", "대리", "병원 정보 담당", "place_info", true, true);
        colleague(2, "trial-left", "도하진", "운영팀", "사원", "가입 심사 담당", "business_review", false, false);
        business(TrialAccounts.PENDING_CLINIC, TrialAccounts.APPLICANT, "새봄 동물병원 (체험)", "최새봄", "02-0000-0013",
                "서울특별시 중구 세종대로 99", "hospital", "pending_review", null);
        var document = resource("trial/certificate.png");
        database.update("""
                INSERT INTO business_documents (business_number, file_name, content_type, size_bytes, data, uploaded_at)
                VALUES (?, '사업자등록증(체험용).png', 'image/png', ?, ?, ?)
                """, TrialAccounts.PENDING_CLINIC, document.length, document, now());
        business(TrialAccounts.PENDING_SALON, TrialAccounts.APPLICANT, "포근 반려동물 미용실 (체험)", "최새봄", "02-0000-0014",
                "서울특별시 중구 을지로 30", "grooming", "pending_review", null);
        business(TrialAccounts.REJECTED_HOTEL, TrialAccounts.APPLICANT, "달빛 펫호텔 (체험)", "최새봄", "02-0000-0015",
                "서울특별시 종로구 종로 1", "hotel", "rejected", "사업장 주소가 사업자등록 정보와 달라요. 확인한 뒤 다시 신청해 주세요.");
    }

    /** 운영자 관리 화면에 보일 가상 동료. fresh면 아직 임시 비밀번호를 바꾸지 않은 새 운영자 */
    private void colleague(int number, String loginId, String name, String department, String grade, String title,
            String permissions, boolean active, boolean fresh) {
        var id = TrialAccounts.COLLEAGUES.get(number);
        database.update("DELETE FROM operators WHERE id = ?", id);
        database.update("""
                INSERT INTO operators (id, login_id, password_hash, name, email, phone, department, job_grade, job_title,
                    role, permissions, active, must_change_password, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'operator', ?, ?, ?, ?)
                """, id, loginId, NO_PASSWORD, name, loginId + "@example.test", "0100000005" + number, department, grade,
                title, permissions, active, fresh, ago(Duration.ofDays(60 - number * 20L)));
    }

    // ── 도우미 ──────────────────────────────────────────────

    private static LocalDate today() {
        return LocalDate.now(KOREA);
    }

    private static LocalDateTime at(int days, int hour, int minute) {
        return today().plusDays(days).atTime(hour, minute);
    }

    private static Timestamp now() {
        return Timestamp.from(Instant.now());
    }

    private static Timestamp ago(Duration duration) {
        return Timestamp.from(Instant.now().minus(duration));
    }

    private static byte[] resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
