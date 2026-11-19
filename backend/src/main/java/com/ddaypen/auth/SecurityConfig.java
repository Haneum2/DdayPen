package com.ddaypen.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/** 세션 + HttpOnly 쿠키 로그인. 상태를 바꾸는 요청은 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 보내야 한다. */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository contextRepository)
            throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/me").authenticated()
                        .requestMatchers("/api/health", "/api/auth/**").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        // 그 밖은 프론트 파일·화면 주소(한 서버로 서비스, web/SpaConfig). 데이터는 모두 /api 뒤에 있다
                        .anyRequest().permitAll())
                .securityContext(sc -> sc.securityContextRepository(contextRepository))
                .csrf(csrf -> csrf.spa())
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler()));
        return http.build();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /**
     * 로그인 세션 쿠키(Spring Session JDBC). 테스트·실서버·배포에서 똑같이 나오도록 직접 정한다:
     * HttpOnly(스크립트에서 못 읽음), SameSite=Lax, 세션 유지 시간만큼 브라우저를 닫아도 남김. HTTPS 배포에서는 secure-cookie=true
     */
    @Bean
    org.springframework.session.web.http.CookieSerializer sessionCookie(
            @org.springframework.beans.factory.annotation.Value("${spring.session.timeout}") java.time.Duration timeout,
            @org.springframework.beans.factory.annotation.Value("${ddaypen.session.secure-cookie:false}") boolean secure) {
        org.springframework.session.web.http.DefaultCookieSerializer c =
                new org.springframework.session.web.http.DefaultCookieSerializer();
        c.setCookieName("SESSION");
        c.setCookiePath("/");
        c.setUseHttpOnlyCookie(true);
        c.setSameSite("Lax");
        c.setCookieMaxAge((int) timeout.toSeconds());
        c.setUseSecureCookie(secure);
        return c;
    }

    /** 기본 BCrypt. 저장값에 {bcrypt} 접두사가 붙어 나중에 알고리즘을 바꿀 수 있다. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
