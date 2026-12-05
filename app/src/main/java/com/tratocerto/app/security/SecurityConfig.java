package com.tratocerto.app.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/** Configuração explícita de autenticação, papéis e proteção CSRF (ADR-011). */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Define o algoritmo BCrypt para verificação de senhas persistidas. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Configura rotas públicas, isolamento por papel e autenticação por formulário. */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth.requestMatchers("/", "/login", "/error", "/css/**")
                        .permitAll()
                        .requestMatchers("/produtor/**")
                        .hasRole("PRODUCER")
                        .requestMatchers("/vendedor/**")
                        .hasRole("SELLER")
                        .anyRequest()
                        .authenticated())
                .formLogin(form -> form.loginPage("/login").permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/login?logout").permitAll())
                .build();
    }
}
