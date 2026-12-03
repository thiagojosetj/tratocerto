package com.tratocerto.app.web;

import com.tratocerto.app.persistence.LgpdConsentStatus;
import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.LgpdConsentService;
import com.tratocerto.app.service.ResourceNotFoundException;
import com.tratocerto.app.service.StockProjectionApplicationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Controlador autenticado da área do produtor, sempre escopado ao próprio {@code producerId}. */
@Controller
@RequestMapping("/produtor")
public class ProducerStockController {

    private final StockProjectionApplicationService projectionService;
    private final LgpdConsentService lgpdConsentService;

    public ProducerStockController(
            StockProjectionApplicationService projectionService, LgpdConsentService lgpdConsentService) {
        this.projectionService = projectionService;
        this.lgpdConsentService = lgpdConsentService;
    }

    /** Exibe a projeção de um estoque pertencente ao produtor autenticado (404 caso alheio). */
    @GetMapping("/estoques/{stockAccountId}")
    public String stockDetail(
            @AuthenticationPrincipal AuthenticatedUser user, @PathVariable String stockAccountId, Model model) {
        String producerId = requireProducerId(user);
        model.addAttribute("view", projectionService.projectForProducer(producerId, stockAccountId));
        return "producer-stock-detail";
    }

    /** Exibe o estado atual e o histórico imutável de consentimento LGPD do produtor. */
    @GetMapping("/consentimento")
    public String consentPage(@AuthenticationPrincipal AuthenticatedUser user, Model model) {
        String producerId = requireProducerId(user);
        model.addAttribute("granted", lgpdConsentService.isSellerVisibilityGranted(producerId));
        model.addAttribute("history", lgpdConsentService.historyForProducer(producerId));
        return "producer-consent";
    }

    /** Registra decisão append-only de concessão ou revogação de consentimento LGPD. */
    @PostMapping("/consentimento")
    public String updateConsent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam LgpdConsentStatus status,
            @RequestParam(required = false) String note) {
        lgpdConsentService.recordConsentDecision(requireProducerId(user), status, note);
        return "redirect:/produtor/consentimento";
    }

    private static String requireProducerId(AuthenticatedUser user) {
        if (user == null) {
            throw new ResourceNotFoundException();
        }
        return user.requireProducerId();
    }
}
