package com.tratocerto.app.web;

import com.tratocerto.app.persistence.HerdEventType;
import com.tratocerto.app.persistence.LgpdConsentStatus;
import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.InAppAlertService;
import com.tratocerto.app.service.LgpdConsentService;
import com.tratocerto.app.service.OperationalValidationException;
import com.tratocerto.app.service.PhysicalCheckFeedback;
import com.tratocerto.app.service.ProducerHerdEventCommand;
import com.tratocerto.app.service.ProducerOperationsService;
import com.tratocerto.app.service.ProducerStockDetailView;
import com.tratocerto.app.service.ProducerStocksSummary;
import com.tratocerto.app.service.ResourceNotFoundException;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Controlador SSR autenticado da área do produtor, sempre escopado ao próprio {@code producerId}. */
@Controller
@RequestMapping("/produtor")
public class ProducerStockController {

    private final ProducerOperationsService producerOperationsService;
    private final LgpdConsentService lgpdConsentService;
    private final InAppAlertService inAppAlertService;

    public ProducerStockController(
            ProducerOperationsService producerOperationsService,
            LgpdConsentService lgpdConsentService,
            InAppAlertService inAppAlertService) {
        this.producerOperationsService = producerOperationsService;
        this.lgpdConsentService = lgpdConsentService;
        this.inAppAlertService = inAppAlertService;
    }

    /** Redireciona a raiz da área do produtor para a listagem mobile dos seus estoques. */
    @GetMapping
    public String home() {
        return "redirect:/produtor/estoques";
    }

    /** Lista todos os estoques do produtor autenticado ordenados por urgência com status LGPD. */
    @GetMapping("/estoques")
    public String listStocks(@AuthenticationPrincipal AuthenticatedUser user, Model model) {
        String producerId = requireProducerId(user);
        ProducerStocksSummary summary = producerOperationsService.loadStocksSummary(producerId);
        model.addAttribute("summary", summary);
        model.addAttribute("views", summary.views());
        model.addAttribute("pendingAlertCount", summary.pendingAlertCount());
        return "producer-stocks";
    }

    /** Exibe a projeção, premissas explícitas e ações rápidas de um estoque do produtor (404 caso alheio). */
    @GetMapping("/estoques/{stockAccountId}")
    public String stockDetail(
            @AuthenticationPrincipal AuthenticatedUser user, @PathVariable String stockAccountId, Model model) {
        String producerId = requireProducerId(user);
        ProducerStockDetailView detail = producerOperationsService.loadStockDetail(producerId, stockAccountId);
        model.addAttribute("detail", detail);
        model.addAttribute("view", detail.projectionView());
        model.addAttribute("pendingAlertCount", inAppAlertService.countProducerPendingAlerts(producerId));
        return "producer-stock-detail";
    }

    /** Registra conferência física rápida em nome do produtor ({@code EventAuthor.PRODUCER}). */
    @PostMapping("/estoques/{stockAccountId}/conferencia")
    public String recordPhysicalCheck(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stockAccountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkDate,
            @RequestParam(required = false) Long wholePackages,
            @RequestParam(required = false) String extraKgRaw,
            RedirectAttributes redirectAttributes) {
        String producerId = requireProducerId(user);
        try {
            PhysicalCheckFeedback feedback = producerOperationsService.recordPhysicalCheck(
                    producerId, stockAccountId, checkDate, wholePackages, extraKgRaw);
            redirectAttributes.addFlashAttribute(
                    feedback.warning() ? "warningMessage" : "successMessage", feedback.message());
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        redirectAttributes.addAttribute("stockAccountId", stockAccountId);
        return "redirect:/produtor/estoques/{stockAccountId}";
    }

    /** Registra declaração ou evento raro de rebanho pelo produtor ({@code EventAuthor.PRODUCER}). */
    @PostMapping("/estoques/{stockAccountId}/rebanho")
    public String recordHerdEvent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stockAccountId,
            @RequestParam(required = false) HerdEventType eventType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveDate,
            @RequestParam(required = false) String lotId,
            @RequestParam(required = false) String targetLotId,
            @RequestParam(required = false) String targetStockAccountId,
            @RequestParam(required = false) Integer headCount,
            @RequestParam(required = false) String averageWeightKgRaw,
            @RequestParam(required = false) String dailyWeightGainKgRaw,
            @RequestParam(required = false) String reason,
            RedirectAttributes redirectAttributes) {
        String producerId = requireProducerId(user);
        try {
            String message = producerOperationsService.recordProducerHerdEvent(
                    producerId,
                    stockAccountId,
                    new ProducerHerdEventCommand(
                            eventType,
                            effectiveDate,
                            lotId,
                            targetLotId,
                            targetStockAccountId,
                            headCount,
                            averageWeightKgRaw,
                            dailyWeightGainKgRaw,
                            reason));
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        redirectAttributes.addAttribute("stockAccountId", stockAccountId);
        return "redirect:/produtor/estoques/{stockAccountId}";
    }

    /** Exibe o estado atual e o histórico imutável de consentimento LGPD do produtor. */
    @GetMapping("/consentimento")
    public String consentPage(@AuthenticationPrincipal AuthenticatedUser user, Model model) {
        String producerId = requireProducerId(user);
        model.addAttribute("granted", lgpdConsentService.isSellerVisibilityGranted(producerId));
        model.addAttribute("history", lgpdConsentService.historyForProducer(producerId));
        model.addAttribute("pendingAlertCount", inAppAlertService.countProducerPendingAlerts(producerId));
        return "producer-consent";
    }

    /** Registra decisão append-only de concessão ou revogação de consentimento LGPD. */
    @PostMapping("/consentimento")
    public String updateConsent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam LgpdConsentStatus status,
            @RequestParam(required = false) String note,
            RedirectAttributes redirectAttributes) {
        lgpdConsentService.recordConsentDecision(requireProducerId(user), status, note);
        String msg = status == LgpdConsentStatus.GRANTED
                ? "Consentimento LGPD concedido. O vendedor agora pode acompanhar suas projeções."
                : "Consentimento LGPD revogado. Seus estoques ficaram ocultos para o vendedor.";
        redirectAttributes.addFlashAttribute("successMessage", msg);
        return "redirect:/produtor/consentimento";
    }

    private static String requireProducerId(AuthenticatedUser user) {
        if (user == null) {
            throw new ResourceNotFoundException();
        }
        return user.requireProducerId();
    }
}
