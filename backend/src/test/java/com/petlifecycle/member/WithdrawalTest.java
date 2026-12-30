package com.petlifecycle.member;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.petlifecycle.common.Sha256;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 탈퇴, 30일 안의 복구, 기한이 지난 뒤 삭제를 필터 체인까지 포함해 확인한다. */
@SpringBootTest
@Transactional
class WithdrawalTest {

    private static final String PASSWORD = "some-password";
    private static final String CLINIC = "1112223334";

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;
    @Autowired MemberWithdrawal withdrawal;
    @MockitoBean IdentityVerificationController verification;

    MockMvc mvc;
    UUID owner;
    UUID family;
    UUID pet;
    UUID shared;
    UUID past;
    UUID upcoming;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner = member("owner");
        family = member("family");
        business(CLINIC, member("vet"), "approved");
        pet = pet("코코", owner);
        shared = pet("보리", owner);
        database.update("INSERT INTO pet_family_members (pet_id, member_id, can_manage_pet) VALUES (?, ?, TRUE)", shared, family);
        for (var id : new UUID[] {pet, shared}) {
            database.update("""
                    INSERT INTO pet_notebook_entries (id, pet_id, kind, category, title, entry_date)
                    VALUES (?, ?, 'record', 'medical', '진료', ?)
                    """, UUID.randomUUID(), id, LocalDate.of(2026, 1, 1));
        }
        past = reservation(owner, pet, LocalDateTime.now().minusDays(3));
        upcoming = reservation(owner, pet, LocalDateTime.now().plusDays(3));
    }

    @Test
    void needsTheMemberToConfirmAgain() throws Exception {
        var browser = login("owner");
        withdraw(browser, "[]").andExpect(status().isPreconditionRequired());
        verify(browser, "\"wrong-password\"").andExpect(status().isBadRequest());
        verifiedAs("family");
        verify(browser, "null").andExpect(status().isBadRequest());
        withdraw(browser, "[]").andExpect(status().isPreconditionRequired());
        assertEquals(1, count("SELECT COUNT(*) FROM members WHERE id = ? AND delete_after IS NULL", owner));

        verifiedAs("owner");
        verify(browser, "null").andExpect(status().isNoContent());
        withdraw(browser, "[]").andExpect(status().isOk());
    }

    @Test
    void showsWhatWillHappen() throws Exception {
        mvc.perform(get("/api/me/withdrawal").session(login("owner"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.upcoming").value(1)).andExpect(jsonPath("$.runsBusiness").value(false))
                .andExpect(jsonPath("$.pets.length()").value(2))
                .andExpect(jsonPath("$.pets[?(@.name == '보리')].family[0].name").value("이름family"));
    }

    @Test
    void withdrawingBlocksLoginAndStopsWhatOthersSee() throws Exception {
        var phone = login("owner");
        leave("[]").andExpect(jsonPath("$.restorableUntil").isNotEmpty());

        mvc.perform(get("/api/me").session(phone)).andExpect(status().isUnauthorized());
        tryLogin("owner", PASSWORD).andExpect(status().isGone());
        // 비밀번호를 모르는 사람에게는 탈퇴한 계정인지 알려 주지 않는다.
        tryLogin("owner", "wrong-password").andExpect(status().isUnauthorized());

        assertEquals("canceled", text("SELECT status FROM reservations WHERE id = ?", upcoming));
        assertEquals("confirmed", text("SELECT status FROM reservations WHERE id = ?", past));
        assertNull(text("SELECT shared_items FROM reservations WHERE id = ?", past));
        mvc.perform(get("/api/pet-notebook").session(login("family"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.pets.length()").value(0));
    }

    @Test
    void theSamePersonRestoresTheRecordsWithin30Days() throws Exception {
        leave("[]");
        verifiedAs("owner");
        mvc.perform(post("/api/account-recovery/account").session(new MockHttpSession()).with(csrf()))
                .andExpect(status().isGone());

        verifiedAs("nobody");
        restore().andExpect(status().isNotFound());
        verifiedAs("family");
        restore().andExpect(status().isConflict());

        verifiedAs("owner");
        var browser = session(restore().andExpect(status().isNoContent()));
        mvc.perform(get("/api/pet-notebook").session(browser)).andExpect(status().isOk())
                .andExpect(jsonPath("$.pets.length()").value(2));
        login("owner");
        withdrawal.deleteExpired();
        assertEquals(1, count("SELECT COUNT(*) FROM members WHERE id = ?", owner));
    }

    @Test
    void signingUpAgainWhileKeptPointsToRestoring() throws Exception {
        leave("[]");
        signUpAsOwner().andExpect(status().isConflict()).andExpect(content().json("{\"code\":\"withdrawn_account\"}"));
    }

    @Test
    void after30DaysOnlyThatMembersDataIsDeleted() throws Exception {
        var others = pet("남의개", family);
        var othersReservation = reservation(family, others, LocalDateTime.now().minusDays(1));
        database.update("INSERT INTO member_social_accounts (provider, provider_user_id, member_id) VALUES ('kakao', 'k1', ?)", owner);
        leave("[]");
        withdrawal.deleteExpired();
        assertEquals(1, count("SELECT COUNT(*) FROM members WHERE id = ?", owner));

        database.update("UPDATE members SET delete_after = ? WHERE id = ?", OffsetDateTime.now().minusSeconds(1), owner);
        verifiedAs("owner");
        restore().andExpect(status().isNotFound());
        withdrawal.deleteExpired();

        assertEquals(0, count("SELECT COUNT(*) FROM members WHERE id = ?", owner));
        assertEquals(0, count("SELECT COUNT(*) FROM pets WHERE id IN (?, ?)", pet, shared));
        assertEquals(0, count("SELECT COUNT(*) FROM pet_notebook_entries WHERE pet_id IN (?, ?)", pet, shared));
        assertEquals(0, count("SELECT COUNT(*) FROM member_social_accounts WHERE provider_user_id = 'k1'"));
        assertAnonymous(past);
        assertAnonymous(upcoming);
        assertEquals(1, count("SELECT COUNT(*) FROM pets WHERE id = ?", others));
        assertEquals("이름", text("SELECT customer_name FROM reservations WHERE id = ?", othersReservation));

        // 다시 새로 가입할 수 있다.
        signUpAsOwner().andExpect(status().isCreated());
    }

    @Test
    void deletingKeepsOnlyThePetHandedToFamily() throws Exception {
        var visit = reservation(owner, shared, LocalDateTime.now().minusDays(5));
        database.update("""
                INSERT INTO pet_transfers (id, to_member, pet_id, from_member, created_at, expires_at, accepted_by, accepted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), owner, shared, family, OffsetDateTime.now(), OffsetDateTime.now(), owner, OffsetDateTime.now());
        database.update("INSERT INTO pet_family_invites (token_hash, pet_id, expires_at, accepted_by) VALUES (?, ?, ?, ?)",
                Sha256.hex("invite"), pet("남의개", family), OffsetDateTime.now().plusDays(1), owner);
        leave("[{\"petId\":\"%s\",\"memberId\":\"%s\"}]".formatted(shared, family)).andExpect(status().isOk());
        database.update("UPDATE members SET delete_after = ? WHERE id = ?", OffsetDateTime.now().minusSeconds(1), owner);
        withdrawal.deleteExpired();

        assertEquals(0, count("SELECT COUNT(*) FROM members WHERE id = ?", owner));
        assertEquals(0, count("SELECT COUNT(*) FROM pets WHERE id = ?", pet));
        assertEquals(1, count("SELECT COUNT(*) FROM pets WHERE id = ? AND owner_id = ?", shared, family));
        assertEquals(1, count("SELECT COUNT(*) FROM pet_notebook_entries WHERE pet_id = ?", shared));
        // 넘긴 반려동물이 다녀온 예약은 이어지지만 예약한 사람은 남지 않는다.
        assertEquals("탈퇴한 회원", text("SELECT customer_name FROM reservations WHERE id = ?", visit));
        assertEquals(1, count("SELECT COUNT(*) FROM reservations WHERE id = ? AND pet_id = ? AND pet_name IS NOT NULL", visit, shared));
        // 쓴 초대 링크가 다시 살아나지 않는다.
        assertEquals(0, count("SELECT COUNT(*) FROM pet_family_invites WHERE token_hash = ?", Sha256.hex("invite")));
    }

    @Test
    void petsGoOnlyToTheirOwnFamily() throws Exception {
        leave("[{\"petId\":\"%s\",\"memberId\":\"%s\"}]".formatted(pet, family)).andExpect(status().isBadRequest());
        var others = pet("남의개", family);
        database.update("INSERT INTO pet_family_members (pet_id, member_id) VALUES (?, ?)", others, owner);
        leave("[{\"petId\":\"%s\",\"memberId\":\"%s\"}]".formatted(others, owner)).andExpect(status().isBadRequest());
    }

    @Test
    void approvedBusinessesCannotLeaveButApplicationsAreDropped() throws Exception {
        verifiedAs("vet");
        var vet = login("vet");
        verify(vet, "null").andExpect(status().isNoContent());
        withdraw(vet, "[]").andExpect(status().isConflict());
        assertEquals(1, count("SELECT COUNT(*) FROM businesses WHERE business_number = ?", CLINIC));

        business("5556667778", owner, "pending_review");
        database.update("""
                INSERT INTO business_documents (business_number, file_name, content_type, size_bytes, data, uploaded_at)
                VALUES ('5556667778', 'a.pdf', 'application/pdf', 1, ?, ?)
                """, new byte[] {1}, OffsetDateTime.now());
        leave("[]").andExpect(status().isOk());
        assertEquals(0, count("SELECT COUNT(*) FROM businesses WHERE business_number = '5556667778'"));
    }

    private ResultActions leave(String handovers) throws Exception {
        var browser = login("owner");
        verify(browser, "\"" + PASSWORD + "\"").andExpect(status().isNoContent());
        return withdraw(browser, handovers);
    }

    private ResultActions verify(MockHttpSession browser, String password) throws Exception {
        return send("/api/me/withdrawal/verify", browser, "{\"password\":" + password + "}");
    }

    private ResultActions withdraw(MockHttpSession browser, String handovers) throws Exception {
        return send("/api/me/withdrawal", browser, "{\"handovers\":" + handovers + "}");
    }

    private ResultActions restore() throws Exception {
        return mvc.perform(post("/api/account-recovery/restore").session(new MockHttpSession()).with(csrf()));
    }

    private ResultActions signUpAsOwner() throws Exception {
        verifiedAs("owner");
        return send("/api/signup", new MockHttpSession(),
                "{\"email\":\"again@example.test\",\"password\":\"" + PASSWORD + "\"}");
    }

    private ResultActions send(String path, MockHttpSession browser, String body) throws Exception {
        return mvc.perform(post(path).session(browser).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions tryLogin(String name, String password) throws Exception {
        return send("/api/login", new MockHttpSession(),
                "{\"email\":\"%s@example.test\",\"password\":\"%s\"}".formatted(name, password));
    }

    private MockHttpSession login(String name) throws Exception {
        return session(tryLogin(name, PASSWORD).andExpect(status().isNoContent()));
    }

    private static MockHttpSession session(ResultActions result) {
        return (MockHttpSession) result.andReturn().getRequest().getSession(false);
    }

    private void verifiedAs(String name) {
        when(verification.findSignupCustomer(any())).thenReturn(
                new IdentityVerificationController.VerifiedCustomer("이름", "1990-01-01", "01099999999", name));
    }

    private void assertAnonymous(UUID reservation) {
        assertEquals(1, count("""
                SELECT COUNT(*) FROM reservations WHERE id = ? AND guardian_id IS NULL AND pet_id IS NULL
                    AND customer_name = '탈퇴한 회원' AND customer_phone IS NULL AND pet_name IS NULL
                    AND request_note IS NULL AND business_note IS NULL
                """, reservation));
    }

    private int count(String sql, Object... args) {
        return database.queryForObject(sql, Integer.class, args);
    }

    private String text(String sql, Object... args) {
        return database.queryForObject(sql, String.class, args);
    }

    private UUID member(String name) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, '01000000000')
                """, id, name + "@example.test", passwords.encode(PASSWORD), Sha256.hex(name), "이름" + name,
                LocalDate.of(1990, 1, 1));
        return id;
    }

    private UUID pet(String name, UUID owner) {
        var id = UUID.randomUUID();
        database.update("INSERT INTO pets (id, owner_id, name, species) VALUES (?, ?, ?, 'dog')", id, owner, name);
        return id;
    }

    private void business(String number, UUID applicant, String status) {
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name, opening_date,
                    contact_phone, address, categories, registration_status)
                VALUES (?, ?, '병원', '대표', ?, '0212345678', '서울', 'hospital', ?)
                """, number, applicant, LocalDate.of(2020, 1, 1), status);
    }

    private UUID reservation(UUID guardian, UUID pet, LocalDateTime startsAt) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO reservations (id, business_number, category, source, status, starts_at, guardian_id, pet_id,
                    customer_name, customer_phone, pet_name, request_note, business_note, shared_items, created_at, updated_at)
                VALUES (?, ?, 'hospital', 'petsaeng', 'confirmed', ?, ?, ?, '이름', '01000000000', '코코', '기침', '메모',
                    'basic', ?, ?)
                """, id, CLINIC, startsAt, guardian, pet, OffsetDateTime.now(), OffsetDateTime.now());
        return id;
    }
}
