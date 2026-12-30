package com.petlifecycle.trial;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 체험 계정이 할 수 있는 일을 제한한다. 여러 사람이 같이 쓰는 계정이라 계정 정보·사진처럼 남에게 피해가 갈 수 있는 변경은 막는다.
 *
 * <ul>
 *   <li>조회는 모두 할 수 있다(어떤 자료가 보이는지는 원래 권한 규칙이 정한다).</li>
 *   <li>보호자·병원의 변경은 아래 목록에 있는 것만 할 수 있다. 새 기능의 변경 API는 여기에 더해야 체험에서 쓸 수 있다.</li>
 *   <li>운영자는 보기만 한다.</li>
 *   <li>AI 질문은 체험 계정 전체를 합쳐 하루 {@value #QUESTIONS_PER_DAY}번까지(무료 한도 보호).</li>
 * </ul>
 */
public class TrialGuardFilter extends OncePerRequestFilter {

    /** 화면이 '체험 계정이라 막혔다'를 알아보는 표시 */
    static final String BLOCKED_HEADER = "X-Trial-Blocked";
    static final int QUESTIONS_PER_DAY = 50;

    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");
    private static final String ID = "[0-9a-fA-F-]{36}";

    /** 로그인·로그아웃과 가입처럼 누구나 쓰는 것 */
    private static final List<Pattern> OPEN = patterns("/api/log(in|out)", "/api/operator/login", "/api/trial/login",
            "/api/signup", "/api/identity-verifications/.*", "/api/account-recovery/.*", "/api/businesses/.*",
            "/api/social-login/.*");

    private static final List<Pattern> MEMBER_CHANGES = patterns(
            "/api/pet-notebook/pets/" + ID + "/(entries|care-notes|questions|family-invites|transfer|weights)",
            "/api/pet-notebook/pets/" + ID + "/transfer/member",
            "/api/pet-notebook/transfers/(preview|accept)",
            "/api/pet-notebook/transfers/received/" + ID + "(/accept)?",
            "/api/pet-notebook/pets/" + ID + "/family/" + ID + "/permission",
            "/api/pet-notebook/(entries|care-notes|weights)/" + ID,
            "/api/pet-notebook/entries/" + ID + "/complete",
            "/api/me/share-ranges/[a-z]+",
            "/api/me/reservations/" + ID + "/(accept|cancel|reschedule|sharing)",
            "/api/me/businesses/(" + String.join("|", TrialAccounts.BUSINESSES) + ")/(reservations(/.*)?|place/info)");

    private static final Pattern RESERVE = Pattern.compile("/api/places/(" + ID + ")/reservations");
    private static final Pattern QUESTION = Pattern.compile("/api/pet-notebook/pets/" + ID + "/questions");

    private final TrialData trial;
    private LocalDate questionDay = LocalDate.MIN;
    private int questions;

    public TrialGuardFilter(TrialData trial) {
        this.trial = trial;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        var role = authentication == null ? null : TrialAccounts.roleOf(authentication.getPrincipal());
        if (role != null) {
            trial.touch();
            if (!READS.contains(request.getMethod())) {
                var path = request.getRequestURI();
                var reason = blocked(role, path);
                if (reason != null) {
                    block(response, HttpServletResponse.SC_FORBIDDEN, reason);
                    return;
                }
                if (QUESTION.matcher(path).matches() && !takeQuestion()) {
                    block(response, 429, "오늘 체험용 AI 질문을 모두 썼어요. 내일 다시 물어봐 주세요.");
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }

    /** 막아야 하면 이유, 할 수 있으면 null */
    private String blocked(TrialAccounts.Role role, String path) {
        if (matches(OPEN, path)) return null;
        if (role == TrialAccounts.Role.operator) return "운영자 체험은 보기만 할 수 있어요.";
        if (matches(MEMBER_CHANGES, path)) return null;
        var reserve = RESERVE.matcher(path);
        if (reserve.matches()) {
            return trial.isTrialPlace(reserve.group(1)) ? null : "체험 계정은 '펫생 체험' 병원에만 예약할 수 있어요.";
        }
        return "여러 사람이 같이 쓰는 체험 계정이라 이건 바꿀 수 없어요.";
    }

    private synchronized boolean takeQuestion() {
        var today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        if (!today.equals(questionDay)) {
            questionDay = today;
            questions = 0;
        }
        return ++questions <= QUESTIONS_PER_DAY;
    }

    private static void block(HttpServletResponse response, int status, String reason) throws IOException {
        response.setStatus(status);
        response.setHeader(BLOCKED_HEADER, "true");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8);
        response.getWriter().write("{\"message\":\"" + reason + "\"}");
    }

    private static boolean matches(List<Pattern> patterns, String path) {
        return patterns.stream().anyMatch(pattern -> pattern.matcher(path).matches());
    }

    private static List<Pattern> patterns(String... expressions) {
        return List.of(expressions).stream().map(Pattern::compile).toList();
    }
}
