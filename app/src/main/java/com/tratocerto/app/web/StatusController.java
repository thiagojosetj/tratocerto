package com.tratocerto.app.web;

import com.tratocerto.domain.BusinessTime;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Controlador inicial da Fase 0 para comprovar renderização Thymeleaf e ligação com {@code domain}. */
@Controller
public class StatusController {

    /**
     * Exibe a página mínima de verificação da fundação.
     *
     * @param model modelo da visão Thymeleaf
     * @return nome lógico do template
     */
    @GetMapping("/")
    public String status(Model model) {
        model.addAttribute("businessZone", BusinessTime.ZONE_ID.getId());
        return "status";
    }
}
