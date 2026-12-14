package com.petlifecycle.identity;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class IdentityVerificationControllerTest {

    @Test
    void rejectsVerifiedIdentityWithoutCi() {
        assertEquals(
                new IdentityVerificationController.VerificationResult(false, "CI_UNAVAILABLE",
                        new IdentityVerificationController.VerifiedProfile("Demo", null, "01000000000"),
                        List.of("ci", "birthDate")),
                complete("", HttpStatus.UNPROCESSABLE_CONTENT));
    }

    @Test
    void acceptsVerifiedIdentityWithoutGenderAndDoesNotReturnCi() {
        assertEquals(
                new IdentityVerificationController.VerificationResult(true, null,
                        new IdentityVerificationController.VerifiedProfile("Demo", "1995-05-12", "01000000000"), List.of()),
                complete(",\"ci\":\"example-only\",\"birthDate\":\"1995-05-12\"", HttpStatus.OK));
    }

    @Test
    void rejectsVerifiedIdentityMissingRequiredProfileFields() {
        assertEquals(
                new IdentityVerificationController.VerificationResult(false, "PROFILE_INCOMPLETE",
                        new IdentityVerificationController.VerifiedProfile("Demo", null, "01000000000"),
                        List.of("birthDate")),
                complete(",\"ci\":\"example-only\"", HttpStatus.UNPROCESSABLE_CONTENT));
    }

    private IdentityVerificationController.VerificationResult complete(String attributes, HttpStatus expectedStatus) {
        var builder = RestClient.builder().baseUrl("https://api.portone.io");
        var server = MockRestServiceServer.bindTo(builder).build();
        var controller = new IdentityVerificationController("store-test", "channel-test", "test-only", builder.build());
        var session = new MockHttpSession();
        var id = controller.start(session).identityVerificationId();
        var result = """
                {"status":"VERIFIED","verifiedCustomer":{"name":"Demo","phoneNumber":"01000000000"%s}}
                """.formatted(attributes);
        server.expect(requestTo("https://api.portone.io/identity-verifications/" + id + "?storeId=store-test"))
                .andRespond(withSuccess(result, MediaType.APPLICATION_JSON));

        var response = controller.complete(new IdentityVerificationController.VerificationComplete(id), session);
        assertEquals(expectedStatus, response.getStatusCode());
        var sessionIdentity = session.getAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP);
        if (expectedStatus == HttpStatus.OK) {
            var verified = assertInstanceOf(IdentityVerificationController.SignupVerification.class, sessionIdentity);
            assertEquals(id, verified.id());
            assertTrue(verified.expiresAt().isAfter(Instant.now()));
            controller.start(session);
        }
        assertNull(session.getAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP));
        server.verify();
        return response.getBody();
    }
}
