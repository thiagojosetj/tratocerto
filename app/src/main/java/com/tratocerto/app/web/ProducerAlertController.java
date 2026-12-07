package com.tratocerto.app.web;

import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.InAppAlertCenterView;
import com.tratocerto.app.service.InAppAlertService;
import com.tratocerto.app.service.OperationalValidationException;
import com.tratocerto.app.service.ResourceNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Controlador SSR da central de avisos internos do produtor, estritamente escopado ao próprio {@code producerId}. */
@Controller
@RequestMapping("/produtor/avisos")
public class ProducerAlertController {

    private final InAppAlertService inAppAlertService;

    public ProducerAlertController(InAppAlertService inAppAlertService) {
        this.inAppAlertService = inAppAlertService;
    }

    /** Exibe avisos internos de reposição, inconsistência e pendências do produtor autenticado. */
    @GetMapping
    public String alerts(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) String filtro,
            Model model) {
        AuthenticatedUser authenticated = requireProducer(user);
        String activeFilter = AlertFilterSupport.normalizeFilter(filtro);
        InAppAlertCenterView center = inAppAlertService.loadProducerAlertCenter(authenticated.requireProducerId());
        model.addAttribute("center", center);
        model.addAttribute("pendingAlerts", AlertFilterSupport.applyFilter(center.pendingAlerts(), activeFilter));
        model.addAttribute(
                "acknowledgedAlerts", AlertFilterSupport.applyFilter(center.acknowledgedAlerts(), activeFilter));
        model.addAttribute("activeFilter", activeFilter);
        model.addAttribute("pendingAlertCount", center.pendingCount());
        return "producer-alerts";
    }

    /** Registra ciência append-only do produtor para aviso ativo de conta própria (404 caso conta alheia). */
    @PostMapping("/{stockAccountId}/ciente")
    public String acknowledge(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stockAccountId,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        AuthenticatedUser authenticated = requireProducer(user);
        try {
            String message = inAppAlertService.acknowledgeForProducer(
                    authenticated.requireProducerId(), authenticated.getUserId(), stockAccountId, note);
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        if ("detail".equals(redirectTo)) {
            redirectAttributes.addAttribute("stockAccountId", stockAccountId);
            return "redirect:/produtor/estoques/{stockAccountId}";
        }
        return "redirect:/produtor/avisos";
    }

    private static AuthenticatedUser requireProducer(AuthenticatedUser user) {
        if (user == null) {
            throw new ResourceNotFoundException();
        }
        user.requireProducerId();
        return user;
    }
}
