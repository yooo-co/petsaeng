package com.petlifecycle.member;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;
import com.petlifecycle.security.MemberDetailsService;

/**
 * 소셜 로그인과 가입.
 *
 * <ol>
 *   <li>{@code start}: 업체 로그인 주소를 준다. 화면이 그 주소로 이동한다.</li>
 *   <li>{@code complete}: 업체에서 돌아온 코드로 누구인지 확인한다. 연결된 회원이면 바로 로그인한다.</li>
 *   <li>{@code finish}: 처음이면 본인확인(/api/identity-verifications)을 마친 뒤 부른다. 같은 사람(CI)이 이미 회원이면
 *       그 계정에 연결하고, 아니면 비밀번호 없는 회원으로 가입시킨다. 실명은 본인확인에서만 받는다.</li>
 * </ol>
 */
@RestController
@RequestMapping("/api/social-login")
class SocialLoginController {

    static final String STARTED = "socialLogin.started";
    static final String PENDING = "socialLogin.pending";
    private static final Duration LOGIN_VALIDITY = Duration.ofMinutes(10);
    private static final Duration SIGNUP_VALIDITY = Duration.ofMinutes(30);

    private final List<SocialProvider> providers;
    private final IdentityVerificationController identityVerification;
    private final MemberDetailsService members;
    private final MemberSignIn signIn;
    private final JdbcTemplate database;

    SocialLoginController(List<SocialProvider> providers, IdentityVerificationController identityVerification,
            MemberDetailsService members, MemberSignIn signIn, JdbcTemplate database) {
        this.providers = providers;
        this.identityVerification = identityVerification;
        this.members = members;
        this.signIn = signIn;
        this.database = database;
    }

    @PostMapping("/start")
    LoginPage start(@RequestBody StartRequest request, HttpSession session) {
        var provider = provider(request.provider());
        if (!provider.configured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        requireCallback(request.redirectUri(), provider.id());
        var started = new Started(provider.id(), UUID.randomUUID().toString(), request.redirectUri(),
                Instant.now().plus(LOGIN_VALIDITY));
        session.setAttribute(STARTED, started);
        return new LoginPage(provider.authorizeUrl(started.redirectUri(), started.state()));
    }

    @PostMapping("/complete")
    LoginResult complete(@RequestBody CompleteRequest input, HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession();
        Started started;
        synchronized (session) {
            started = (Started) session.getAttribute(STARTED);
            // 이 브라우저에서 시작한 로그인이 맞는지(state). 다른 사람의 카카오 계정이 끼어들지 못하게 한다.
            if (started == null || !started.state().equals(input.state()) || input.code() == null
                    || !Instant.now().isBefore(started.expiresAt())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            session.removeAttribute(STARTED);
        }
        var user = provider(started.provider()).fetchUser(input.code(), started.redirectUri(), started.state());
        var member = database.query("""
                SELECT member_id FROM member_social_accounts WHERE provider = ? AND provider_user_id = ?
                """, (row, n) -> row.getObject("member_id", UUID.class), started.provider(), user.id())
                .stream().findFirst().orElse(null);
        if (member != null) {
            signIn(member, request, response);
            return new LoginResult(true);
        }
        session.setAttribute(PENDING, new Pending(started.provider(), user.id(),
                SignupController.normalizedEmail(user.email()), Instant.now().plus(SIGNUP_VALIDITY)));
        return new LoginResult(false);
    }

    /** 가입 마무리 화면에 보일 내용. 없거나 시간이 지났으면 404 */
    @GetMapping("/pending")
    PendingSignup pending(HttpSession session) {
        var pending = findPending(session);
        if (pending == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return new PendingSignup(pending.provider(), pending.email());
    }

    @PostMapping("/finish")
    @Transactional
    FinishResult finish(@RequestBody FinishRequest input, HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession();
        synchronized (session) {
            var pending = findPending(session);
            if (pending == null) throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
            var customer = identityVerification.findSignupCustomer(session);
            var ciHash = Sha256.hex(customer.ci());

            var existing = database.query("SELECT id, email FROM members WHERE ci_hash = ?",
                    (row, n) -> new Member(row.getObject("id", UUID.class), row.getString("email")), ciHash)
                    .stream().findFirst().orElse(null);
            if (existing != null) {
                link(pending, existing.id());
                signIn(existing.id(), request, response);
                return new FinishResult(FinishStatus.linked, existing.email());
            }

            var typed = input.email() != null && !input.email().isBlank();
            var email = typed ? SignupController.normalizedEmail(input.email()) : pending.email();
            if (typed && email == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            if (email == null) return new FinishResult(FinishStatus.email_required, null);
            if (database.queryForObject("SELECT COUNT(*) FROM members WHERE email = ?", Integer.class, email) > 0) {
                return new FinishResult(FinishStatus.email_taken, email);
            }
            var id = UUID.randomUUID();
            try {
                database.update("""
                        INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                        VALUES (?, ?, NULL, ?, ?, ?, ?)
                        """, id, email, ciHash, customer.name(), LocalDate.parse(customer.birthDate()),
                        customer.phoneNumber());
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            } catch (DateTimeParseException exception) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            link(pending, id);
            signIn(id, request, response);
            return new FinishResult(FinishStatus.created, email);
        }
    }

    /** 회원마다 업체별로 하나만 연결한다. 다른 카카오 계정으로 다시 본인확인하면 새 계정으로 바뀐다. */
    private void link(Pending pending, UUID member) {
        database.update("DELETE FROM member_social_accounts WHERE member_id = ? AND provider = ?",
                member, pending.provider());
        try {
            database.update("INSERT INTO member_social_accounts (provider, provider_user_id, member_id) VALUES (?, ?, ?)",
                    pending.provider(), pending.userId(), member);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    /** 회원에게 연결된 소셜 업체 이름(kakao 등) */
    static List<String> linkedProviders(JdbcTemplate database, UUID member) {
        return database.queryForList("SELECT provider FROM member_social_accounts WHERE member_id = ? ORDER BY provider",
                String.class, member);
    }

    private void signIn(UUID id, HttpServletRequest request, HttpServletResponse response) {
        var member = members.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        signIn.signIn(UsernamePasswordAuthenticationToken.authenticated(member, null, member.getAuthorities()),
                request, response);
    }

    private static Pending findPending(HttpSession session) {
        var pending = (Pending) session.getAttribute(PENDING);
        return pending != null && Instant.now().isBefore(pending.expiresAt()) ? pending : null;
    }

    private SocialProvider provider(String id) {
        return providers.stream().filter(provider -> provider.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** 돌아올 주소는 우리 화면의 /login/{업체}여야 한다. 어느 도메인을 허용할지는 업체 콘솔에 등록한 주소로 정해진다. */
    private static void requireCallback(String redirectUri, String provider) {
        try {
            var uri = URI.create(redirectUri == null ? "" : redirectUri);
            if (List.of("http", "https").contains(String.valueOf(uri.getScheme())) && uri.getHost() != null
                    && ("/login/" + provider).equals(uri.getPath()) && uri.getQuery() == null
                    && uri.getFragment() == null) {
                return;
            }
        } catch (IllegalArgumentException exception) {
            // 아래에서 400으로 알린다.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    record StartRequest(String provider, String redirectUri) {}
    record LoginPage(String url) {}
    record CompleteRequest(String code, String state) {}
    /** @param signedIn 바로 로그인했는지. false면 본인확인을 거쳐 finish를 불러야 한다. */
    record LoginResult(boolean signedIn) {}
    record PendingSignup(String provider, String email) {}
    record FinishRequest(String email) {}
    record FinishResult(FinishStatus status, String email) {}

    /** linked: 기존 계정에 연결, created: 새로 가입, email_*: 이메일을 (다시) 입력받아 finish를 한 번 더 부른다. */
    enum FinishStatus { linked, created, email_required, email_taken }

    record Started(String provider, String state, String redirectUri, Instant expiresAt) {}
    record Pending(String provider, String userId, String email, Instant expiresAt) {}
    private record Member(UUID id, String email) {}
}
