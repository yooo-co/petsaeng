package com.petlifecycle.member;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
 * 휴대폰 번호 바꾸기(다시 본인확인해서 계정 주인과 같은 사람일 때만), 탈퇴하기({@link MemberWithdrawal}).
 * 업체 화면과 보호자 화면이 같이 쓴다(계정은 하나다).
 */
@RestController
class MemberAccountController {

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final IdentityVerificationController identityVerification;
    private final MemberWithdrawal withdrawal;

    MemberAccountController(JdbcTemplate database, PasswordEncoder passwords,
            IdentityVerificationController identityVerification, MemberWithdrawal withdrawal) {
        this.database = database;
        this.passwords = passwords;
        this.identityVerification = identityVerification;
        this.withdrawal = withdrawal;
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
        var customer = requireSamePerson(session, member);
        database.update("UPDATE members SET phone_number = ? WHERE id = ?", customer.phoneNumber(), member.id());
        return account(member);
    }

    /**
     * 탈퇴 화면에 보일 내용
     *
     * @param pets 내가 주인인 반려동물과, 넘겨받을 수 있는 가족
     * @param upcoming 탈퇴하면 취소되는 예약 수
     * @param runsBusiness 승인된 업체가 있어 화면에서 탈퇴할 수 없는지
     * @param businessApplication 탈퇴하면 지워지는, 승인되지 않은 업체 신청이 있는지
     */
    record WithdrawalInfo(List<OwnedPet> pets, int upcoming, boolean runsBusiness, boolean businessApplication,
            boolean hasPassword) {}
    record OwnedPet(UUID id, String name, List<Family> family) {}
    record Family(UUID id, String name) {}

    @GetMapping("/api/me/withdrawal")
    WithdrawalInfo withdrawalInfo(@AuthenticationPrincipal MemberPrincipal member) {
        var pets = database.query("SELECT id, name FROM pets WHERE owner_id = ? ORDER BY name, id",
                (row, n) -> new OwnedPet(row.getObject("id", UUID.class), row.getString("name"), List.of()), member.id())
                .stream().map(pet -> new OwnedPet(pet.id(), pet.name(), database.query("""
                        SELECT m.id, m.full_name FROM pet_family_members f JOIN members m ON m.id = f.member_id
                        WHERE f.pet_id = ? ORDER BY m.full_name, m.id
                        """, (row, n) -> new Family(row.getObject("id", UUID.class), row.getString("full_name")),
                        pet.id()))).toList();
        return database.queryForObject("""
                SELECT password_hash IS NOT NULL AS has_password,
                    (SELECT COUNT(*) FROM reservations WHERE guardian_id = m.id
                        AND status IN ('requested', 'confirmed') AND starts_at > ?) AS upcoming,
                    EXISTS (SELECT 1 FROM businesses WHERE applicant_id = m.id
                        AND registration_status = 'approved') AS runs_business,
                    EXISTS (SELECT 1 FROM businesses WHERE applicant_id = m.id
                        AND registration_status <> 'approved') AS business_application
                FROM members m WHERE id = ?
                """, (row, n) -> new WithdrawalInfo(pets, row.getInt("upcoming"), row.getBoolean("runs_business"),
                        row.getBoolean("business_application"), row.getBoolean("has_password")),
                LocalDateTime.now(ZoneId.of("Asia/Seoul")), member.id());
    }

    static final String WITHDRAWAL = "withdrawal.verifiedUntil";

    record WithdrawalCheck(String password) {}

    /** 탈퇴하기 전에 본인인지 다시 확인한다. 비밀번호를 보내지 않으면 방금 마친 휴대폰 본인확인으로 확인한다. */
    @PostMapping("/api/me/withdrawal/verify")
    ResponseEntity<Void> verifyWithdrawal(@RequestBody WithdrawalCheck request, HttpSession session,
            @AuthenticationPrincipal MemberPrincipal member) {
        if (request.password() != null) requirePassword(member, request.password());
        else requireSamePerson(session, member);
        session.setAttribute(WITHDRAWAL, Instant.now().plus(Duration.ofMinutes(10)));
        return ResponseEntity.noContent().build();
    }

    /** @param handovers 가족에게 넘길 반려동물. 없으면 빈 목록 */
    record WithdrawalRequest(List<Handover> handovers) {}
    record Handover(UUID petId, UUID memberId) {}
    /** @param restorableUntil 이때까지 복구할 수 있다 */
    record Withdrawn(OffsetDateTime restorableUntil) {}

    /** 탈퇴하고 로그아웃한다. 다시 확인한 지 10분이 지났으면 428, 업체를 운영하면 409 */
    @PostMapping("/api/me/withdrawal")
    Withdrawn withdraw(@RequestBody WithdrawalRequest request, HttpSession session,
            @AuthenticationPrincipal MemberPrincipal member) {
        var verifiedUntil = (Instant) session.getAttribute(WITHDRAWAL);
        if (verifiedUntil == null || !Instant.now().isBefore(verifiedUntil)) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED);
        }
        var handovers = new HashMap<UUID, UUID>();
        for (var handover : request.handovers() == null ? List.<Handover>of() : request.handovers()) {
            if (handover == null || handover.petId() == null || handover.memberId() == null
                    || handovers.put(handover.petId(), handover.memberId()) != null) {
                throw invalid("넘겨줄 가족을 다시 골라 주세요.");
            }
        }
        var restorableUntil = withdrawal.withdraw(member.id(), handovers);
        session.invalidate();
        return new Withdrawn(restorableUntil);
    }

    /** 방금 본인확인한 사람이 계정 주인과 같은 사람(CI)인지 확인한다. 본인확인은 한 번만 쓴다. */
    private IdentityVerificationController.VerifiedCustomer requireSamePerson(HttpSession session,
            MemberPrincipal member) {
        var customer = identityVerification.findSignupCustomer(session);
        var ciHash = database.query("SELECT ci_hash FROM members WHERE id = ?", (row, n) -> row.getString("ci_hash"),
                member.id()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        session.removeAttribute(IdentityVerificationController.VERIFIED_FOR_SIGNUP);
        if (!Sha256.hex(customer.ci()).equals(ciHash)) {
            throw invalid("가입한 분과 다른 사람의 본인확인이에요. 가입한 분 명의의 휴대폰으로 확인해 주세요.");
        }
        return customer;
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
