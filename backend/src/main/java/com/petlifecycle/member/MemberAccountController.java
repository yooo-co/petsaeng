package com.petlifecycle.member;

import java.util.Locale;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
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

import com.petlifecycle.security.MemberPrincipal;

/**
 * 내 로그인 계정: 가입 이메일 보기·바꾸기, 비밀번호 바꾸기. 둘 다 지금 비밀번호를 다시 확인한다.
 * 업체 화면과 보호자 화면이 같이 쓴다(계정은 하나다).
 */
@RestController
class MemberAccountController {

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;

    MemberAccountController(JdbcTemplate database, PasswordEncoder passwords) {
        this.database = database;
        this.passwords = passwords;
    }

    /** @param phoneNumber 본인확인한 휴대폰 번호(바꾸려면 다시 본인확인해야 해서 여기서는 보여 주기만 한다) */
    record Account(String email, String name, String phoneNumber) {}

    @GetMapping("/api/me/account")
    Account account(@AuthenticationPrincipal MemberPrincipal member) {
        return database.query("SELECT email, full_name, phone_number FROM members WHERE id = ?",
                (row, n) -> new Account(row.getString("email"), row.getString("full_name"),
                        row.getString("phone_number")), member.id()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    record EmailChange(String currentPassword, String newEmail) {}

    /** 다음 로그인부터 새 이메일로 로그인한다. 지금 로그인은 그대로 이어진다. */
    @PostMapping("/api/me/account/email")
    Account changeEmail(@RequestBody EmailChange request, @AuthenticationPrincipal MemberPrincipal member) {
        var email = request == null || request.newEmail() == null ? ""
                : request.newEmail().trim().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !SignupController.EMAIL.matcher(email).matches()) {
            throw invalid("이메일 형식을 확인해 주세요.");
        }
        requirePassword(member, request.currentPassword());
        try {
            database.update("UPDATE members SET email = ? WHERE id = ?", email, member.id());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 다른 계정이 쓰고 있는 이메일이에요.");
        }
        return account(member);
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

    /** 지금 비밀번호가 맞는지 확인하고 저장된 해시를 돌려준다. */
    private String requirePassword(MemberPrincipal member, String currentPassword) {
        var hash = database.query("SELECT password_hash FROM members WHERE id = ?",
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
        var reason = status == HttpStatus.BAD_REQUEST || status == HttpStatus.CONFLICT ? exception.getReason() : null;
        return ResponseEntity.status(status).body(Map.of("message", reason == null ? "" : reason));
    }
}
