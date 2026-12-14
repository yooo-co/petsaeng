package com.petlifecycle.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpSession;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class SignupController {

    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");

    private final IdentityVerificationController identityVerification;
    private final JdbcTemplate database;
    private final Pbkdf2PasswordEncoder passwords = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    SignupController(IdentityVerificationController identityVerification, JdbcTemplate database) {
        this.identityVerification = identityVerification;
        this.database = database;
    }

    @PostMapping(value = "/api/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    void signup(@RequestBody SignupRequest request, HttpSession session) {
        var email = request.email() == null ? "" : request.email().trim().toLowerCase(Locale.ROOT);
        var password = request.password();
        if (email.length() > 254 || !EMAIL.matcher(email).matches()
                || password == null || password.isBlank() || password.length() < 8 || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        var business = request.business() == null ? null : request.business().validated();

        synchronized (session) {
            if (business != null) {
                var identity = new BusinessLookupController.BusinessIdentity(
                        business.businessNumber(), business.representativeName(), business.openingDate());
                BusinessLookupController.requireVerified(identity, session);
            }
            var customer = identityVerification.findSignupCustomer(session);
            var memberId = UUID.randomUUID();
            try {
                database.update("""
                        INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, memberId, email, passwords.encode(password), hashCi(customer.ci()),
                        customer.name(), LocalDate.parse(customer.birthDate()), customer.phoneNumber());
                if (business != null) {
                    try {
                        database.update("""
                            INSERT INTO businesses (business_number, applicant_id, name, representative_name,
                                                    opening_date, contact_phone, address, categories)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                            """, business.businessNumber(), memberId, business.name(),
                            business.representativeName(), business.openingDate(), business.contactPhone(),
                            business.address(), String.join(",", business.categories()));
                    } catch (DuplicateKeyException exception) {
                        throw new BusinessAlreadyRegistered();
                    }
                }
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            } catch (DateTimeParseException exception) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            if (business != null) BusinessLookupController.clearVerification(session);
            session.removeAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP);
        }
    }

    @ExceptionHandler(BusinessAlreadyRegistered.class)
    ResponseEntity<SignupError> businessAlreadyRegistered() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new SignupError("business_already_registered"));
    }

    private static class BusinessAlreadyRegistered extends RuntimeException {}

    record SignupError(String code) {}

    private static String hashCi(String ci) {
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(ci.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    record SignupRequest(String email, String password, BusinessApplication business) {
        SignupRequest(String email, String password) {
            this(email, password, null);
        }
    }

    record BusinessApplication(String businessNumber, String name, String representativeName,
            LocalDate openingDate, String contactPhone, String address, List<String> categories) {

        private static final Set<String> CATEGORIES = Set.of(
                "hospital", "grooming", "daycare", "hotel", "shop", "other");

        BusinessApplication validated() {
            if (openingDate == null || openingDate.isAfter(LocalDate.now())
                    || categories == null || categories.isEmpty()
                    || categories.stream().anyMatch(category -> category == null || !CATEGORIES.contains(category))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            var phone = required(contactPhone, 30);
            if (!phone.matches("[+0-9() .-]+") || phone.replaceAll("[^0-9]", "").length() < 8) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            return new BusinessApplication(BusinessLookupController.normalizeNumber(businessNumber),
                    required(name, 120), required(representativeName, 30), openingDate, phone,
                    required(address, 250), categories.stream().distinct().toList());
        }

        private static String required(String value, int limit) {
            if (value == null || value.isBlank() || value.strip().length() > limit) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            return value.strip();
        }
    }
}
