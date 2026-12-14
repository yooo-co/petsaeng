package com.petlifecycle.identity;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
class LoginControllerTest {

    @Autowired
    JdbcTemplate database;

    @Autowired
    LoginController login;

    @Test
    void onlyShowsApplicationsOwnedByTheSignedInMember() {
        var password = "example-password";
        var hash = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password);
        addApplication("applicant-one@example.test", hash, "1", "0000000011", "First clinic");
        addApplication("applicant-two@example.test", hash, "2", "0000000012", "Second clinic");
        var request = new MockHttpServletRequest();

        assertEquals(HttpStatus.UNAUTHORIZED,
                assertThrows(ResponseStatusException.class, () -> login.applications(request)).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                assertThrows(ResponseStatusException.class, () -> login.login(
                        new LoginController.LoginRequest("applicant-one@example.test", "wrong-password"),
                        request)).getStatusCode());

        login.login(new LoginController.LoginRequest(" Applicant-One@example.test ", password), request);
        assertEquals(List.of(new LoginController.BusinessApplicationStatus("0000000011", "First clinic", "pending_review", null)),
                login.applications(request));

        login.logout(request);
        assertEquals(HttpStatus.UNAUTHORIZED,
                assertThrows(ResponseStatusException.class, () -> login.applications(request)).getStatusCode());
    }

    @Test
    void onlyOperatorCanDecideAndApplicantSeesTheResult() {
        var password = "example-password";
        var hash = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password);
        addApplication("review-applicant@example.test", hash, "3", "0000000013", "Applicant clinic");
        addApplication("review-operator@example.test", hash, "4", "0000000014", "Operator clinic");
        var operatorId = database.queryForObject("SELECT id FROM members WHERE email = ?",
                UUID.class, "review-operator@example.test");
        var review = new BusinessReviewController(database, operatorId.toString());
        var applicant = new MockHttpServletRequest();
        var operator = new MockHttpServletRequest();
        login.login(new LoginController.LoginRequest("review-applicant@example.test", password), applicant);
        login.login(new LoginController.LoginRequest("review-operator@example.test", password), operator);

        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(ResponseStatusException.class, () -> review.list(applicant)).getStatusCode());
        var rejection = new BusinessReviewController.Decision("rejected", "Please verify the business address.");
        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(ResponseStatusException.class,
                        () -> review.decide("0000000013", rejection, applicant)).getStatusCode());
        assertEquals("pending_review", review.detail("0000000013", operator).status());
        review.decide("0000000013", rejection, operator);
        assertEquals(List.of(new LoginController.BusinessApplicationStatus(
                "0000000013", "Applicant clinic", "rejected", rejection.reason())), login.applications(applicant));

        var approval = new BusinessReviewController.Decision("approved", null);
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class,
                        () -> review.decide("0000000013", approval, operator)).getStatusCode());
        review.decide("0000000014", approval, operator);
        assertEquals(List.of(new LoginController.BusinessApplicationStatus(
                "0000000014", "Operator clinic", "approved", null)), login.applications(operator));
    }

    @Test
    void profileSeparatesExistingGuardianFromBusinessApplicant() {
        var password = "example-password";
        var hash = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password);
        insertMember("only-guardian@example.test", hash, "5");
        addApplication("has-business@example.test", hash, "6", "0000000016", "Example clinic");
        var guardian = new MockHttpServletRequest();
        var applicant = new MockHttpServletRequest();
        login.login(new LoginController.LoginRequest("only-guardian@example.test", password), guardian);
        login.login(new LoginController.LoginRequest("has-business@example.test", password), applicant);

        assertEquals(new LoginController.MemberProfile("Example", false, false), login.profile(guardian));
        assertEquals(new LoginController.MemberProfile("Example", true, false), login.profile(applicant));
        database.update("UPDATE businesses SET registration_status = 'approved' WHERE business_number = ?",
                "0000000016");
        assertEquals(new LoginController.MemberProfile("Example", true, true), login.profile(applicant));
    }

    @Test
    void onlyApplicantCanCancelPendingApplication() {
        var password = "example-password";
        var hash = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password);
        addApplication("cancel-owner@example.test", hash, "7", "0000000017", "Pending clinic");
        addApplication("cancel-other@example.test", hash, "8", "0000000018", "Approved clinic");
        database.update("UPDATE businesses SET registration_status = 'approved' WHERE business_number = ?",
                "0000000018");
        var owner = new MockHttpServletRequest();
        var other = new MockHttpServletRequest();
        login.login(new LoginController.LoginRequest("cancel-owner@example.test", password), owner);
        login.login(new LoginController.LoginRequest("cancel-other@example.test", password), other);

        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class,
                        () -> login.cancelApplication("0000000017", other)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class,
                        () -> login.cancelApplication("0000000018", other)).getStatusCode());

        login.cancelApplication("0000000017", owner);
        login.cancelApplication("0000000017", owner);
        assertEquals(List.of(new LoginController.BusinessApplicationStatus(
                "0000000017", "Pending clinic", "canceled", null)), login.applications(owner));
    }

    private void addApplication(String email, String passwordHash, String ci, String number, String name) {
        var id = insertMember(email, passwordHash, ci);
        database.update("""
                INSERT INTO businesses (business_number, applicant_id, name, representative_name,
                                        opening_date, contact_phone, address, categories)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, number, id, name, "Example", LocalDate.of(2020, 1, 1), "0200000000", "Example Street", "hospital");
    }

    private UUID insertMember(String email, String passwordHash, String ci) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, email, passwordHash, ci.repeat(64), "Example", LocalDate.of(1990, 1, 1), "01000000000");
        return id;
    }
}
