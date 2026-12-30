package com.petlifecycle.member;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;

/**
 * 로그인하지 않고 아이디(가입 이메일) 찾기, 비밀번호 재설정, 탈퇴한 계정 복구.
 * 화면이 먼저 본인확인(/api/identity-verifications/start, complete)을 마치고 부른다.
 * 가입할 때 저장한 CI 해시로 찾으므로 휴대폰 번호가 바뀌었어도 같은 사람이면 찾을 수 있다.
 */
@RestController
@RequestMapping("/api/account-recovery")
class AccountRecoveryController {

    static final String RECOVERY = "accountRecovery.verified";
    private static final Duration VALIDITY = Duration.ofMinutes(10);

    private final IdentityVerificationController identityVerification;
    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final MemberWithdrawal withdrawal;
    private final MemberSignIn signIn;

    AccountRecoveryController(IdentityVerificationController identityVerification, JdbcTemplate database,
            PasswordEncoder passwords, MemberWithdrawal withdrawal, MemberSignIn signIn) {
        this.identityVerification = identityVerification;
        this.database = database;
        this.passwords = passwords;
        this.withdrawal = withdrawal;
        this.signIn = signIn;
    }

    /** 본인확인한 사람의 가입 이메일을 알려 주고, 10분 동안 비밀번호를 한 번 재설정할 수 있게 한다. 탈퇴한 회원이면 410 */
    @PostMapping("/account")
    ResponseEntity<FoundAccount> findAccount(HttpSession session) {
        synchronized (session) {
            session.removeAttribute(RECOVERY);
            var member = findVerified(session);
            if (member.withdrawn()) throw new ResponseStatusException(HttpStatus.GONE);
            session.setAttribute(RECOVERY, new Recovery(member.id(), Instant.now().plus(VALIDITY)));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new FoundAccount(member.email(),
                    member.hasPassword(), SocialLoginController.linkedProviders(database, member.id())));
        }
    }

    /** 탈퇴하고 보관 중인 계정을 되살리고 로그인시킨다. 가입한 적이 없거나 보관 기간이 지났으면 404, 탈퇴하지 않았으면 409 */
    @PostMapping("/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void restore(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession();
        synchronized (session) {
            var member = findVerified(session);
            if (!member.withdrawn()) throw new ResponseStatusException(HttpStatus.CONFLICT);
            if (!withdrawal.restore(member.id())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            signIn.signIn(member.id(), request, response);
        }
    }

    /** 방금 본인확인한 사람의 계정. 본인확인은 한 번만 쓴다. 없으면 404 */
    private Member findVerified(HttpSession session) {
        var customer = identityVerification.findSignupCustomer(session);
        session.removeAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP);
        return database.query("""
                        SELECT id, email, password_hash IS NOT NULL AS has_password, delete_after IS NOT NULL AS withdrawn
                        FROM members WHERE ci_hash = ?
                        """,
                        (row, n) -> new Member(row.getObject("id", UUID.class), row.getString("email"),
                                row.getBoolean("has_password"), row.getBoolean("withdrawn")),
                        Sha256.hex(customer.ci())).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 비밀번호를 바꾸고, 전에 로그인한 세션을 모두 끊는다(MemberSessionFilter). */
    @PostMapping(value = "/password", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetPassword(@RequestBody PasswordReset request, HttpSession session) {
        synchronized (session) {
            var recovery = (Recovery) session.getAttribute(RECOVERY);
            if (recovery == null || !Instant.now().isBefore(recovery.expiresAt())) {
                session.removeAttribute(RECOVERY);
                throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED);
            }
            var next = request.newPassword();
            if (next == null || next.isBlank() || next.length() < 8 || next.length() > 128) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            database.update("""
                    UPDATE members SET password_hash = ?, session_version = session_version + 1 WHERE id = ?
                    """, passwords.encode(next), recovery.memberId());
            session.removeAttribute(RECOVERY);
        }
    }

    /** @param hasPassword 소셜로만 가입해 비밀번호가 없으면 false. 이때 재설정은 비밀번호를 처음 만드는 일이 된다. */
    record FoundAccount(String email, boolean hasPassword, List<String> socialProviders) {}
    record PasswordReset(String newPassword) {}
    record Recovery(UUID memberId, Instant expiresAt) {}
    private record Member(UUID id, String email, boolean hasPassword, boolean withdrawn) {}
}
