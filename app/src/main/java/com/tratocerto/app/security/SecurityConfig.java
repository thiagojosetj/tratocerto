package com.tratocerto.app.security;

import com.tratocerto.app.persistence.AppUserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

/** Configuração explícita de autenticação, papéis, cabeçalhos defensivos e proteção CSRF (ADR-011). */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Define o algoritmo BCrypt para verificação de senhas persistidas. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Configura rotas públicas, isolamento por papel, revogação imediata de sessão e cabeçalhos HTTP seguros. */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AppUserRepository appUserRepository)
            throws Exception {
        return http.authorizeHttpRequests(auth -> auth.requestMatchers("/", "/login", "/error", "/css/**")
                        .permitAll()
                        .requestMatchers("/produtor/**")
                        .hasRole("PRODUCER")
                        .requestMatchers("/vendedor/**")
                        .hasRole("SELLER")
                        .anyRequest()
                        .authenticated())
                .addFilterAfter(
                        new ActiveUserSessionEnforcementFilter(appUserRepository), SecurityContextHolderFilter.class)
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; script-src 'none'; style-src 'self' 'unsafe-inline'; "
                                        + "img-src 'self'; object-src 'none'; base-uri 'self'; "
                                        + "form-action 'self'; frame-ancestors 'none'"))
                        .referrerPolicy(
                                referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
                .formLogin(form -> form.loginPage("/login").permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/login?logout").permitAll())
                .build();
    }
}
