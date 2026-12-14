package com.petlifecycle.business;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class BusinessLookupController {

    private static final String VERIFIED_BUSINESS = BusinessLookupController.class.getName() + ".verified";
    private static final Duration VALIDITY = Duration.ofMinutes(30);

    private final RestClient client;
    private final String serviceKey;

    BusinessLookupController(@Value("${NTS_SERVICE_KEY:}") String serviceKey) {
        this.serviceKey = serviceKey;
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.client = RestClient.builder()
                .baseUrl("https://api.odcloud.kr")
                .requestFactory(factory)
                .build();
    }

    @PostMapping("/api/businesses/status")
    BusinessStatus lookup(@RequestBody LookupRequest request) {
        return new BusinessStatus(fetchStatus(normalizeNumber(request.businessNumber())));
    }

    @PostMapping("/api/businesses/verify")
    BusinessStatus verify(@RequestBody BusinessIdentity request, HttpSession session) {
        var identity = request.normalized();
        synchronized (session) {
            session.removeAttribute(VERIFIED_BUSINESS);
            var status = fetchStatus(identity.businessNumber());
            if (!"active".equals(status)) {
                return new BusinessStatus(status);
            }
            if (!matchesRegistration(identity)) {
                return new BusinessStatus("mismatch");
            }
            session.setAttribute(VERIFIED_BUSINESS, new VerifiedBusiness(identity, Instant.now().plus(VALIDITY)));
            return new BusinessStatus("verified");
        }
    }

    public static void requireVerified(BusinessIdentity identity, HttpSession session) {
        if (!(session.getAttribute(VERIFIED_BUSINESS) instanceof VerifiedBusiness verified)
                || !Instant.now().isBefore(verified.expiresAt())
                || !verified.identity().equals(identity)) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
        }
    }

    public static void clearVerification(HttpSession session) {
        session.removeAttribute(VERIFIED_BUSINESS);
    }

    private boolean matchesRegistration(BusinessIdentity identity) {
        try {
            var item = new NtsBusiness(identity.businessNumber(),
                    identity.openingDate().format(DateTimeFormatter.BASIC_ISO_DATE),
                    identity.representativeName(), "");
            var result = client.post()
                    .uri("/api/nts-businessman/v1/validate?serviceKey={key}", serviceKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new NtsValidationRequest(List.of(item)))
                    .retrieve()
                    .body(NtsValidationResponse.class);
            if (result == null || result.data() == null || result.data().size() != 1) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            var match = result.data().getFirst();
            if (!identity.businessNumber().equals(match.b_no())) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            if ("01".equals(match.valid())) return true;
            if ("02".equals(match.valid())) return false;
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    private String fetchStatus(String number) {
        if (serviceKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }

        try {
            var result = client.post()
                    .uri("/api/nts-businessman/v1/status?serviceKey={key}", serviceKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new NtsRequest(List.of(number)))
                    .retrieve()
                    .body(NtsResponse.class);
            if (result == null || result.data() == null || result.data().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            var code = result.data().getFirst().b_stt_cd();
            return switch (code == null ? "" : code) {
                case "01" -> "active";
                case "02" -> "suspended";
                case "03" -> "closed";
                case "" -> "not_found";
                default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            };
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    public static String normalizeNumber(String number) {
        var normalized = number == null ? "" : number.replaceAll("[\\s-]", "");
        if (!normalized.matches("[0-9]{10}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    public record BusinessIdentity(String businessNumber, String representativeName, LocalDate openingDate) {
        BusinessIdentity normalized() {
            if (representativeName == null || representativeName.isBlank()
                    || representativeName.strip().length() > 30
                    || openingDate == null || openingDate.isAfter(LocalDate.now())
                    || openingDate.getYear() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            return new BusinessIdentity(normalizeNumber(businessNumber), representativeName.strip(), openingDate);
        }
    }

    private record VerifiedBusiness(BusinessIdentity identity, Instant expiresAt) {}

    record NtsBusiness(String b_no, String start_dt, String p_nm, String p_nm2) {}
    record NtsValidationRequest(List<NtsBusiness> businesses) {}
    record NtsValidationResponse(List<NtsMatch> data) {}
    record NtsMatch(String b_no, String valid) {}

    record LookupRequest(String businessNumber) {}
    record BusinessStatus(String status) {}
    record NtsRequest(List<String> b_no) {}
    record NtsResponse(List<NtsStatus> data) {}
    record NtsStatus(String b_stt_cd) {}
}
