package com.petlifecycle.security;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;

/**
 * 세션 기반 인증과 CSRF 보호.
 *
 * <ul>
 *   <li>로그인은 {@code POST /api/login}(JSON)에서 처리하고 SecurityContext를 세션에 저장한다.</li>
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
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository contexts) throws Exception {
        http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/api/health", "/api/csrf", "/api/login", "/api/signup",
                                "/api/identity-verifications/**", "/api/businesses/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/places", "/api/places/**").permitAll()
                        .requestMatchers("/api/operator/**").hasRole(MemberPrincipal.OPERATOR)
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                // CSRF 토큰은 기본값대로 세션에 저장한다. 프런트엔드는 GET /api/csrf로 받아 헤더에 붙인다.
                .securityContext(context -> context.securityContextRepository(contexts))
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

    @Bean
    AuthenticationManager authenticationManager(MemberDetailsService members, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(members);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }
}
