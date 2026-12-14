package com.petlifecycle.member;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest
class SignupControllerTest {

    @Autowired
    JdbcTemplate database;

    @Test
    void storesVerifiedMemberAndRejectsSameCiWithDifferentPhone() {
        var builder = RestClient.builder().baseUrl("https://api.portone.io");
        var upstream = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        var verification = new IdentityVerificationController(
                "store-test", "channel-test", "test-only", builder.build());
        var signup = new SignupController(verification, database, Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8());
        var firstSession = new MockHttpSession();
        var secondSession = new MockHttpSession();
        var firstId = verification.start(firstSession).identityVerificationId();
        var secondId = verification.start(secondSession).identityVerificationId();
        expectVerification(upstream, firstId, "01000000000");
        expectVerification(upstream, secondId, "01000000001");

        complete(verification, firstSession, firstId);
        complete(verification, secondSession, secondId);

        var first = new SignupController.SignupRequest("Demo@example.test", "demo-password");
        signup.signup(first, firstSession);
        assertNull(firstSession.getAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP));
        assertEquals(HttpStatus.PRECONDITION_REQUIRED,
                assertThrows(ResponseStatusException.class, () -> signup.signup(first, firstSession)).getStatusCode());

        var saved = database.queryForMap("""
                SELECT email, ci_hash, password_hash, phone_number
                FROM members WHERE email = ?
                """, "demo@example.test");
        assertEquals("01000000000", saved.get("phone_number"));
        assertNotEquals("demo-ci-value", saved.get("ci_hash"));
        assertNotEquals("demo-password", saved.get("password_hash"));
        assertEquals(64, saved.get("ci_hash").toString().length());

        var duplicate = new SignupController.SignupRequest("another@example.test", "demo-password");
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> signup.signup(duplicate, secondSession)).getStatusCode());
        assertEquals(1, database.queryForObject("SELECT count(*) FROM members", Integer.class));
        upstream.verify();
    }

    private static void expectVerification(MockRestServiceServer upstream, String id, String phone) {
        var body = """
                {"status":"VERIFIED","verifiedCustomer":{
                    "name":"Demo","birthDate":"1995-05-12","phoneNumber":"%s","ci":"demo-ci-value"
                }}
                """.formatted(phone);
        upstream.expect(ExpectedCount.twice(),
                        requestTo("https://api.portone.io/identity-verifications/" + id + "?storeId=store-test"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private static void complete(IdentityVerificationController verification, HttpSession session, String id) {
        assertEquals(HttpStatus.OK,
                verification.complete(new IdentityVerificationController.VerificationComplete(id), session).getStatusCode());
    }
}
