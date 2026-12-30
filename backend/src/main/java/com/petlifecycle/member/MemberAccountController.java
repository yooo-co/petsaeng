package com.petlifecycle.member;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;
import com.petlifecycle.security.MemberPrincipal;

/**
 * 내 로그인 계정: 가입 이메일(로그인 아이디라 바꾸지 않는다) 보기, 비밀번호 바꾸기(지금 비밀번호를 다시 확인한다),
 * 휴대폰 번호 바꾸기(다시 본인확인해서 계정 주인과 같은 사람일 때만).
 * 업체 화면과 보호자 화면이 같이 쓴다(계정은 하나다).
 */
@RestController
class MemberAccountController {

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final IdentityVerificationController identityVerification;

    MemberAccountController(JdbcTemplate database, PasswordEncoder passwords,
            IdentityVerificationController identityVerification) {
        this.database = database;
        this.passwords = passwords;
        this.identityVerification = identityVerification;
    }

    /**
     * @param phoneNumber 본인확인한 휴대폰 번호(바꾸려면 다시 본인확인해야 해서 여기서는 보여 주기만 한다)
     * @param hasPassword 소셜로만 가입해 비밀번호가 없으면 false. 비밀번호 재설정(AccountRecoveryController)으로 만들 수 있다.
     * @param socialProviders 연결된 소셜 업체(kakao 등)
     */
    record Account(String email, String name, String phoneNumber, boolean hasPassword,
            List<String> socialProviders) {}

    @GetMapping("/api/me/account")
    Account account(@AuthenticationPrincipal MemberPrincipal member) {
        var socialProviders = SocialLoginController.linkedProviders(database, member.id());
        return database.query("""
                SELECT email, full_name, phone_number, password_hash IS NOT NULL AS has_password FROM members WHERE id = ?
                """,
                (row, n) -> new Account(row.getString("email"), row.getString("full_name"),
                        row.getString("phone_number"), row.getBoolean("has_password"), socialProviders), member.id()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    record PasswordChange(String currentPassword, String newPassword) {}

    @PostMapping("/api/me/account/password")
    ResponseEntity<Void> changePassword(@RequestBody PasswordChange request,
            @AuthenticationPrincipal MemberPrincipal member) {
        var next = request == null ? null : request.newPassword();
        if (next == null || next.isBlank() || next.length() < 8 || next.length() > 128) {
            throw invalid("새 비밀번호는 8자 이상 128자 이하로 입력해 주세요.");
        }
        var hash = requirePassword(member, request.currentPassword());
        if (passwords.matches(next, hash)) throw invalid("지금 비밀번호와 다른 비밀번호로 바꿔 주세요.");
        database.update("UPDATE members SET password_hash = ? WHERE id = ?", passwords.encode(next), member.id());
        return ResponseEntity.noContent().build();
    }

    /**
     * 휴대폰 번호를 바꾼다. 화면이 먼저 본인확인(/api/identity-verifications/start, complete)을 마치고 부른다.
     * 본인확인한 사람의 CI가 가입할 때와 같아야 한다(다른 사람 명의의 번호로 바꾸지 못하게).
     */
    @PostMapping("/api/me/account/phone")
    Account changePhone(HttpSession session, @AuthenticationPrincipal MemberPrincipal member) {
        var customer = identityVerification.findSignupCustomer(session);
        var ciHash = database.query("SELECT ci_hash FROM members WHERE id = ?", (row, n) -> row.getString("ci_hash"),
                member.id()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        session.removeAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP);
        if (!Sha256.hex(customer.ci()).equals(ciHash)) {
            throw invalid("가입한 분과 다른 사람의 본인확인이에요. 가입한 분 명의의 휴대폰으로 확인해 주세요.");
        }
        database.update("UPDATE members SET phone_number = ? WHERE id = ?", customer.phoneNumber(), member.id());
        return account(member);
    }

    /** 지금 비밀번호가 맞는지 확인하고 저장된 해시를 돌려준다. 소셜로 가입해 비밀번호가 없으면 무엇을 입력해도 맞지 않는다. */
    private String requirePassword(MemberPrincipal member, String currentPassword) {
        var hash = database.query("SELECT COALESCE(password_hash, '') AS password_hash FROM members WHERE id = ?",
                (row, n) -> row.getString("password_hash"), member.id()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (currentPassword == null || !passwords.matches(currentPassword, hash)) {
            throw invalid("지금 비밀번호가 맞지 않아요.");
        }
        return hash;
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        var status = exception.getStatusCode();
        var reason = status == HttpStatus.BAD_REQUEST ? exception.getReason() : null;
        return ResponseEntity.status(status).body(Map.of("message", reason == null ? "" : reason));
    }
}
