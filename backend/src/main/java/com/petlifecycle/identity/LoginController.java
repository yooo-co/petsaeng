package com.petlifecycle.identity;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class LoginController {

    private static final String MEMBER_ID = LoginController.class.getName() + ".memberId";

    private final JdbcTemplate database;
    private final Pbkdf2PasswordEncoder passwords = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private final String missingAccountHash = passwords.encode(UUID.randomUUID().toString());

    LoginController(JdbcTemplate database) {
        this.database = database;
    }

    @PostMapping(value = "/api/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(@RequestBody LoginRequest credentials, HttpServletRequest request) {
        var email = credentials.email() == null ? "" : credentials.email().trim().toLowerCase(Locale.ROOT);
        var password = credentials.password();
        if (email.isBlank() || email.length() > 254 || password == null
                || password.isBlank() || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        var account = database.query("""
                SELECT id, password_hash FROM members WHERE email = ?
                """, (row, index) -> new Credentials(row.getObject("id", UUID.class),
                        row.getString("password_hash")), email).stream().findFirst().orElse(null);
        var matches = passwords.matches(password, account == null ? missingAccountHash : account.passwordHash());
        if (!matches || account == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        var previousSession = request.getSession(false);
        if (previousSession != null) {
            previousSession.invalidate();
        }
        request.getSession().setAttribute(MEMBER_ID, account.id());
    }

    @GetMapping("/api/me")
    MemberProfile profile(HttpServletRequest request) {
        var memberId = requireMember(request);
        return database.query("""
                SELECT m.full_name, EXISTS (
                    SELECT 1 FROM businesses b WHERE b.applicant_id = m.id
                ) AS has_business_application, EXISTS (
                    SELECT 1 FROM businesses b WHERE b.applicant_id = m.id AND b.registration_status = 'approved'
                ) AS has_approved_business
                FROM members m WHERE m.id = ?
                """, (row, index) -> new MemberProfile(
                        row.getString("full_name"), row.getBoolean("has_business_application"),
                        row.getBoolean("has_approved_business")), memberId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    @GetMapping("/api/me/business-applications")
    List<BusinessApplicationStatus> applications(HttpServletRequest request) {
        var memberId = requireMember(request);
        return database.query("""
                SELECT business_number, name, registration_status, rejection_reason FROM businesses WHERE applicant_id = ?
                ORDER BY name, business_number
                """, (row, index) -> new BusinessApplicationStatus(
                        row.getString("business_number"), row.getString("name"), row.getString("registration_status"),
                        row.getString("rejection_reason")), memberId);
    }

    @PostMapping(value = "/api/me/business-applications/{businessNumber}/cancel",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelApplication(@PathVariable("businessNumber") String businessNumber, HttpServletRequest request) {
        var memberId = requireMember(request);
        if (database.update("""
                UPDATE businesses SET registration_status = 'canceled'
                WHERE business_number = ? AND applicant_id = ? AND registration_status = 'pending_review'
                """, businessNumber, memberId) != 0) {
            return;
        }

        var status = database.query("""
                SELECT registration_status FROM businesses WHERE business_number = ? AND applicant_id = ?
                """, (row, index) -> row.getString("registration_status"), businessNumber, memberId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!"canceled".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    @PostMapping(value = "/api/logout", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    static UUID requireMember(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null || !(session.getAttribute(MEMBER_ID) instanceof UUID memberId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return memberId;
    }

    record MemberProfile(String name, boolean hasBusinessApplication, boolean hasApprovedBusiness) {}
    record LoginRequest(String email, String password) {}
    record BusinessApplicationStatus(String businessNumber, String name, String status, String rejectionReason) {}
    private record Credentials(UUID id, String passwordHash) {}
}
