package com.tratocerto.app.web;

import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.domain.BusinessTime;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Controlador inicial da aplicação com atalho contextual por papel autenticado sem alterar redirecionamentos. */
@Controller
public class StatusController {

    /**
     * Exibe a página inicial SSR com fuso horário canônico e acesso rápido conforme o papel autenticado.
     *
     * @param user usuário autenticado opcional
     * @param model modelo da visão Thymeleaf
     * @return nome lógico do template
     */
    @GetMapping("/")
    public String status(@AuthenticationPrincipal AuthenticatedUser user, Model model) {
        model.addAttribute("businessZone", BusinessTime.ZONE_ID.getId());
        model.addAttribute("userRole", user != null ? user.getRole().name() : null);
        return "status";
    }
}
