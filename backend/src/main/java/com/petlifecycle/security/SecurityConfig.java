package com.petlifecycle.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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

/**
 * 세션 기반 인증과 CSRF 보호.
 *
 * <ul>
 *   <li>로그인은 {@code POST /api/login}(JSON)에서 처리하고 SecurityContext를 세션에 저장한다.</li>
 *   <li>CSRF 토큰은 {@code XSRF-TOKEN} 쿠키로 내려가며, 프런트엔드는 상태를 바꾸는 요청에
 *       {@code X-XSRF-TOKEN} 헤더로 돌려준다.</li>
 *   <li>로그인하지 않은 API 요청은 401, 권한이 없으면 403을 돌려준다.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository contexts) throws Exception {
        http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/api/health", "/api/csrf", "/api/login", "/api/signup",
                                "/api/identity-verifications/**", "/api/businesses/**").permitAll()
                        .requestMatchers("/api/operator/**").hasRole(MemberPrincipal.OPERATOR)
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .csrf(csrf -> csrf.spa())
                .securityContext(context -> context.securityContextRepository(contexts))
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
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
