package com.petlifecycle.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/identity-verifications")
class IdentityVerificationController {

    private static final String PENDING = "identityVerification.pending";
    static final String VERIFIED_FOR_SIGNUP = "identityVerification.verifiedForSignup";
    private static final Duration VALIDITY = Duration.ofMinutes(10);

    private final String storeId;
    private final String channelKey;
    private final String apiSecret;
    private final RestClient portOne;

    @Autowired
    IdentityVerificationController(
            @Value("${PORTONE_STORE_ID:}") String storeId,
            @Value("${PORTONE_CHANNEL_KEY:}") String channelKey,
            @Value("${PORTONE_API_SECRET:}") String apiSecret) {
        this(storeId, channelKey, apiSecret, portOneClient());
    }

    IdentityVerificationController(String storeId, String channelKey, String apiSecret, RestClient portOne) {
        this.storeId = storeId;
        this.channelKey = channelKey;
        this.apiSecret = apiSecret;
        this.portOne = portOne;
    }

    private static RestClient portOneClient() {
        var requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(Duration.ofSeconds(8));
        return RestClient.builder()
                .baseUrl("https://api.portone.io")
                .requestFactory(requestFactory)
                .build();
    }

    @PostMapping(value = "/start", consumes = MediaType.APPLICATION_JSON_VALUE)
    VerificationStart start(HttpSession session) {
        if (storeId.isBlank() || channelKey.isBlank() || apiSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }

        var pending = new PendingVerification(UUID.randomUUID().toString(), Instant.now().plus(VALIDITY));
        synchronized (session) {
            session.removeAttribute(VERIFIED_FOR_SIGNUP);
            session.setAttribute(PENDING, pending);
        }
        return new VerificationStart(storeId, channelKey, pending.id());
    }

    @PostMapping(value = "/complete", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<VerificationResult> complete(@RequestBody VerificationComplete request, HttpSession session) {
        PendingVerification pending;
        synchronized (session) {
            pending = (PendingVerification) session.getAttribute(PENDING);
            if (pending == null || !pending.id().equals(request.identityVerificationId())
                    || !Instant.now().isBefore(pending.expiresAt())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }

        var verification = fetchVerification(pending.id());
        var customer = verification == null ? null : verification.verifiedCustomer();
        if (verification == null || !"VERIFIED".equals(verification.status())
                || customer == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }

        var missingFields = missingFields(customer);

        var profile = new VerifiedProfile(customer.name(), customer.birthDate(), customer.phoneNumber());
        synchronized (session) {
            if (session.getAttribute(PENDING) != pending || !Instant.now().isBefore(pending.expiresAt())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            session.removeAttribute(PENDING);
            if (missingFields.isEmpty()) {
                var verified = new SignupVerification(pending.id(), Instant.now().plus(VALIDITY));
                session.setAttribute(VERIFIED_FOR_SIGNUP, verified);
            }
        }

        if (!missingFields.isEmpty()) {
            var code = missingFields.contains("ci") ? "CI_UNAVAILABLE" : "PROFILE_INCOMPLETE";
            return ResponseEntity.unprocessableContent().cacheControl(CacheControl.noStore())
                    .body(new VerificationResult(false, code, profile, missingFields));
        }

        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new VerificationResult(true, null, profile, List.of()));
    }

    private PortOneVerification fetchVerification(String id) {
        try {
            return portOne.get()
                    .uri("/identity-verifications/{id}?storeId={storeId}", id, storeId)
                    .header("Authorization", "PortOne " + apiSecret)
                    .retrieve()
                    .body(PortOneVerification.class);
        } catch (RestClientResponseException exception) {
            var status = exception.getStatusCode().value() == 404
                    ? HttpStatus.UNPROCESSABLE_CONTENT
                    : HttpStatus.BAD_GATEWAY;
            throw new ResponseStatusException(status);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    VerifiedCustomer findSignupCustomer(HttpSession session) {
        var signup = (SignupVerification) session.getAttribute(VERIFIED_FOR_SIGNUP);
        if (signup == null || !Instant.now().isBefore(signup.expiresAt())) {
            session.removeAttribute(VERIFIED_FOR_SIGNUP);
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED);
        }

        var result = fetchVerification(signup.id());
        if (result == null || !"VERIFIED".equals(result.status()) || result.verifiedCustomer() == null
                || !missingFields(result.verifiedCustomer()).isEmpty()
                || !Instant.now().isBefore(signup.expiresAt())) {
            session.removeAttribute(VERIFIED_FOR_SIGNUP);
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED);
        }
        return result.verifiedCustomer();
    }

    private static List<String> missingFields(VerifiedCustomer customer) {
        var fields = new ArrayList<String>();
        addMissing(fields, "ci", customer.ci());
        addMissing(fields, "name", customer.name());
        addMissing(fields, "birthDate", customer.birthDate());
        addMissing(fields, "phoneNumber", customer.phoneNumber());
        return fields;
    }

    private static void addMissing(List<String> missingFields, String field, String value) {
        if (value == null || value.isBlank()) {
            missingFields.add(field);
        }
    }

    private record PendingVerification(String id, Instant expiresAt) {}
    record SignupVerification(String id, Instant expiresAt) {}

    record VerificationStart(String storeId, String channelKey, String identityVerificationId) {}
    record VerificationComplete(String identityVerificationId) {}
    record VerificationResult(boolean verified, String code, VerifiedProfile profile, List<String> missingFields) {}
    record VerifiedProfile(String name, String birthDate, String phoneNumber) {}
    record PortOneVerification(String status, VerifiedCustomer verifiedCustomer) {}
    record VerifiedCustomer(String name, String birthDate, String phoneNumber, String ci) {}
}
