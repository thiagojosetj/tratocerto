package com.tratocerto.app.web;

import com.tratocerto.app.persistence.UserRole;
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

/** Controlador SSR da central de avisos internos do vendedor com isolamento LGPD e HTTP 404. */
@Controller
@RequestMapping("/vendedor/avisos")
public class SellerAlertController {

    private final InAppAlertService inAppAlertService;

    public SellerAlertController(InAppAlertService inAppAlertService) {
        this.inAppAlertService = inAppAlertService;
    }

    /** Exibe avisos pendentes e cientes de produtores com consentimento LGPD ativo. */
    @GetMapping
    public String alerts(@RequestParam(required = false) String filtro, Model model) {
        String activeFilter = AlertFilterSupport.normalizeFilter(filtro);
        InAppAlertCenterView center = inAppAlertService.loadSellerAlertCenter();
        model.addAttribute("center", center);
        model.addAttribute("pendingAlerts", AlertFilterSupport.applyFilter(center.pendingAlerts(), activeFilter));
        model.addAttribute(
                "acknowledgedAlerts", AlertFilterSupport.applyFilter(center.acknowledgedAlerts(), activeFilter));
        model.addAttribute("activeFilter", activeFilter);
        model.addAttribute("pendingAlertCount", center.pendingCount());
        return "seller-alerts";
    }

    /** Registra ciência append-only do vendedor para aviso ativo de conta consentida (404 caso negado). */
    @PostMapping("/{stockAccountId}/ciente")
    public String acknowledge(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stockAccountId,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        String sellerUserId = requireSellerUserId(user);
        try {
            String message = inAppAlertService.acknowledgeForSeller(sellerUserId, stockAccountId, note);
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        if ("detail".equals(redirectTo)) {
            redirectAttributes.addAttribute("stockAccountId", stockAccountId);
            return "redirect:/vendedor/estoques/{stockAccountId}";
        }
        return "redirect:/vendedor/avisos";
    }

    private static String requireSellerUserId(AuthenticatedUser user) {
        if (user == null || user.getRole() != UserRole.SELLER) {
            throw new ResourceNotFoundException();
        }
        return user.getUserId();
    }
}
