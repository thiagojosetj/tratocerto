package com.tratocerto.app.security;

import com.tratocerto.app.persistence.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Invalida imediatamente sessões HTTP ativas cujo usuário foi desativado ({@code app_users.enabled = false}),
 * encerrando o achado residual {@code F2-18}.
 *
 * <p>Não deve ser anotado com {@code @Component} nem exposto como {@code @Bean} para não duplicar registro fora
 * da cadeia do Spring Security.
 */
public final class ActiveUserSessionEnforcementFilter extends OncePerRequestFilter {

    private static final RequestMatcher CSS_MATCHER =
            PathPatternRequestMatcher.withDefaults().matcher("/css/**");

    private final AppUserRepository appUserRepository;

    /** Cria o filtro usando consulta em tempo real ao repositório de contas. */
    public ActiveUserSessionEnforcementFilter(AppUserRepository appUserRepository) {
        this.appUserRepository = Objects.requireNonNull(appUserRepository, "appUserRepository");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return CSS_MATCHER.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser
                && !appUserRepository.existsByIdAndEnabledTrue(authenticatedUser.getUserId())) {
            SecurityContextHolder.clearContext();
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            response.sendRedirect(request.getContextPath() + "/login?disabled");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
