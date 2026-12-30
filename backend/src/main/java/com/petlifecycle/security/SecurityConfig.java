package com.petlifecycle.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;

import com.petlifecycle.trial.TrialData;
import com.petlifecycle.trial.TrialGuardFilter;

/**
 * 세션 기반 인증과 CSRF 보호.
 *
 * <ul>
 *   <li>회원 로그인은 {@code POST /api/login}(이메일), 운영자 로그인은 {@code POST /api/operator/login}(아이디)이고
 *       둘 다 SecurityContext를 세션에 저장한다. 한 세션에는 한쪽만 로그인한다.</li>
 *   <li>CSRF 토큰은 세션에 저장한다. 프런트엔드는 {@code GET /api/csrf}에서 받은 토큰을
 *       상태를 바꾸는 요청의 {@code X-CSRF-TOKEN} 헤더로 보낸다.</li>
 *   <li>로그인하지 않은 API 요청은 401, 권한이 없으면 403을 돌려준다.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
class SecurityConfig {

    static final String CSRF_REJECTED_HEADER = "X-CSRF-Rejected";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository contexts,
            OperatorDetailsService operators, MemberDetailsService members, TrialData trial) throws Exception {
        http
                .authorizeHttpRequests(requests -> requests
                        // SSE(예약 알림)처럼 비동기로 이어지는 응답과 오류 화면은 처음 요청에서 이미 권한을 확인했다.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/health", "/api/csrf", "/api/login", "/api/signup",
                                "/api/identity-verifications/**", "/api/account-recovery/**", "/api/businesses/**",
                                "/api/social-login/**",
                                "/api/trial", "/api/trial/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/places", "/api/places/**").permitAll()
                        // 운영자: 따로 로그인하고, 메뉴마다 권한이 있어야 한다.
                        .requestMatchers(HttpMethod.POST, "/api/operator/login").permitAll()
                        // 최고 관리자는 모든 PERM_*을 가진다. 누가 누구를 관리할 수 있는지는 OperatorAccountPolicy가 정한다.
                        .requestMatchers("/api/operator/accounts", "/api/operator/accounts/**")
                                .hasAuthority(OperatorPermission.OPERATOR_ADMIN.authority())
                        .requestMatchers("/api/operator/business-applications", "/api/operator/business-applications/**")
                                .hasAuthority(OperatorPermission.BUSINESS_REVIEW.authority())
                        .requestMatchers("/api/operator/places", "/api/operator/places/**")
                                .hasAuthority(OperatorPermission.PLACE_INFO.authority())
                        .requestMatchers("/api/operator/**").hasRole(OperatorPrincipal.OPERATOR)
                        // 나머지 API는 회원 전용. 운영자로 로그인한 세션은 쓸 수 없다.
                        .requestMatchers("/api/**").hasRole(MemberPrincipal.MEMBER)
                        .anyRequest().permitAll())
                // CSRF 토큰은 기본값대로 세션에 저장한다. 프런트엔드는 GET /api/csrf로 받아 헤더에 붙인다.
                .securityContext(context -> context.securityContextRepository(contexts))
                .addFilterBefore(new OperatorSessionFilter(operators, contexts), AuthorizationFilter.class)
                .addFilterBefore(new MemberSessionFilter(members), AuthorizationFilter.class)
                .addFilterBefore(new TrialGuardFilter(trial), AuthorizationFilter.class)
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, denied) -> {
                            // CSRF 토큰 때문에 거절한 경우만 표시해서, 프런트엔드가 토큰을 새로 받아 한 번 다시 보내게 한다.
                            if (denied instanceof CsrfException) {
                                response.setHeader(CSRF_REJECTED_HEADER, "true");
                            }
                            response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        }))
                .logout(logout -> logout
                        .logoutUrl("/api/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable());
        return http.build();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** 기존 회원의 비밀번호 해시와 같은 형식을 유지한다. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    /** 회원 로그인(POST /api/login). 이메일로 찾는다. */
    @Bean
    @Primary
    AuthenticationManager authenticationManager(MemberDetailsService members, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(members);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }

    /** 운영자 로그인(POST /api/operator/login). 운영자 아이디로 찾는다. */
    @Bean
    AuthenticationManager operatorAuthenticationManager(OperatorDetailsService operators, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(operators);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }
}
