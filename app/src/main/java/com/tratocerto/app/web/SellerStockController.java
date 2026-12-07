package com.tratocerto.app.web;

import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.app.persistence.HerdEventType;
import com.tratocerto.app.persistence.StockEventType;
import com.tratocerto.app.service.InAppAlertService;
import com.tratocerto.app.service.OperationalValidationException;
import com.tratocerto.app.service.PhysicalCheckFeedback;
import com.tratocerto.app.service.SellerHerdEventCommand;
import com.tratocerto.app.service.SellerOperationsService;
import com.tratocerto.app.service.SellerQueueSummary;
import com.tratocerto.app.service.SellerStockDetailView;
import com.tratocerto.app.service.SellerStockMetricsView;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.MatterBasis;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Controlador SSR autenticado da área do vendedor respeitando consentimento LGPD e isolamento 404. */
@Controller
@RequestMapping("/vendedor")
public class SellerStockController {

    private final SellerOperationsService sellerOperationsService;
    private final InAppAlertService inAppAlertService;

    public SellerStockController(SellerOperationsService sellerOperationsService, InAppAlertService inAppAlertService) {
        this.sellerOperationsService = sellerOperationsService;
        this.inAppAlertService = inAppAlertService;
    }

    /** Exibe a fila operacional de reposição ordenada contendo somente produtores com consentimento LGPD ativo. */
    @GetMapping("/fila")
    public String reorderQueue(Model model) {
        SellerQueueSummary summary = sellerOperationsService.loadQueueSummary();
        model.addAttribute("summary", summary);
        model.addAttribute("views", summary.views());
        model.addAttribute("pendingAlertCount", summary.pendingAlertCount());
        return "seller-queue";
    }

    /** Exibe o detalhe completo, base da projeção, históricos e formulários operacionais de um estoque consentido. */
    @GetMapping("/estoques/{stockAccountId}")
    public String stockDetail(@PathVariable String stockAccountId, Model model) {
        SellerStockDetailView detail = sellerOperationsService.loadStockDetail(stockAccountId);
        model.addAttribute("detail", detail);
        model.addAttribute("view", detail.projectionView());
        model.addAttribute("pendingAlertCount", inAppAlertService.countSellerPendingAlerts());
        return "seller-stock-detail";
    }

    /** Registra compra (sem somar saldo) ou entrega física realizada pelo vendedor. */
    @PostMapping("/estoques/{stockAccountId}/eventos-estoque")
    public String recordStockEvent(
            @PathVariable String stockAccountId,
            @RequestParam StockEventType eventType,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate eventDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate expectedDeliveryDate,
            @RequestParam(required = false) Long wholePackages,
            @RequestParam(required = false) String extraKgRaw,
            RedirectAttributes redirectAttributes) {
        try {
            String message = sellerOperationsService.recordPurchaseOrDelivery(
                    stockAccountId, eventType, eventDate, expectedDeliveryDate, wholePackages, extraKgRaw);
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        redirectAttributes.addAttribute("stockAccountId", stockAccountId);
        return "redirect:/vendedor/estoques/{stockAccountId}";
    }

    /** Registra conferência física realizada pelo vendedor (vence projeção ou revela inconsistência). */
    @PostMapping("/estoques/{stockAccountId}/conferencia")
    public String recordPhysicalCheck(
            @PathVariable String stockAccountId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkDate,
            @RequestParam(required = false) Long wholePackages,
            @RequestParam(required = false) String extraKgRaw,
            RedirectAttributes redirectAttributes) {
        try {
            PhysicalCheckFeedback feedback =
                    sellerOperationsService.recordPhysicalCheck(stockAccountId, checkDate, wholePackages, extraKgRaw);
            redirectAttributes.addFlashAttribute(
                    feedback.warning() ? "warningMessage" : "successMessage", feedback.message());
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        redirectAttributes.addAttribute("stockAccountId", stockAccountId);
        return "redirect:/vendedor/estoques/{stockAccountId}";
    }

    /** Resolve explicitamente {@code UNRESOLVED_INCONSISTENCY} via entrega retroativa append-only. */
    @PostMapping("/estoques/{stockAccountId}/inconsistencia/registrar-entrega")
    public String resolveInconsistencyByDelivery(
            @PathVariable String stockAccountId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deliveryDate,
            @RequestParam(required = false) Long wholePackages,
            @RequestParam(required = false) String extraKgRaw,
            RedirectAttributes redirectAttributes) {
        try {
            String message = sellerOperationsService.resolveInconsistencyByDelivery(
                    stockAccountId, deliveryDate, wholePackages, extraKgRaw);
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        redirectAttributes.addAttribute("stockAccountId", stockAccountId);
        return "redirect:/vendedor/estoques/{stockAccountId}";
    }

    /** Registra declaração ou evento de movimentação/peso de rebanho pelo vendedor. */
    @PostMapping("/estoques/{stockAccountId}/rebanho")
    public String recordHerdEvent(
            @PathVariable String stockAccountId,
            @RequestParam HerdEventType eventType,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveDate,
            @RequestParam String lotId,
            @RequestParam(required = false) String targetLotId,
            @RequestParam(required = false) String targetStockAccountId,
            @RequestParam(required = false) Integer headCount,
            @RequestParam(required = false) String averageWeightKgRaw,
            @RequestParam(required = false) String dailyWeightGainKgRaw,
            @RequestParam(required = false) String reason,
            RedirectAttributes redirectAttributes) {
        try {
            String message = sellerOperationsService.recordSellerHerdEvent(
                    stockAccountId,
                    new SellerHerdEventCommand(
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
        return "redirect:/vendedor/estoques/{stockAccountId}";
    }

    /** Exibe o comparativo entre regra da loja e sobrescritas/medições específicas do cliente. */
    @GetMapping("/estoques/{stockAccountId}/metricas")
    public String clientMetrics(@PathVariable String stockAccountId, Model model) {
        SellerStockMetricsView metricsView = sellerOperationsService.loadClientStockMetrics(stockAccountId);
        ConsumptionMetricProfile prefill = metricsView.latestClientProfile() != null
                ? metricsView.latestClientProfile()
                : metricsView.activeStoreProfile();
        model.addAttribute("metricsView", metricsView);
        if (!model.containsAttribute("metricForm")) {
            model.addAttribute("metricForm", MetricFormPayload.fromProfile(prefill, metricsView.today()));
        }
        model.addAttribute("matterBases", MatterBasis.values());
        model.addAttribute("formulaTypes", FormulaType.values());
        model.addAttribute("pendingAlertCount", inAppAlertService.countSellerPendingAlerts());
        return "seller-stock-metrics";
    }

    /** Salva nova versão imutável de sobrescrita por cliente/lote ({@code CLIENT_OVERRIDE}). */
    @PostMapping("/estoques/{stockAccountId}/metricas/sobrescrever")
    public String saveClientOverride(
            @PathVariable String stockAccountId,
            @ModelAttribute("metricForm") MetricFormPayload metricForm,
            RedirectAttributes redirectAttributes) {
        try {
            String message = sellerOperationsService.saveClientMetricOverride(stockAccountId, metricForm.toCommand());
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            redirectAttributes.addFlashAttribute("metricForm", metricForm);
        }
        redirectAttributes.addAttribute("stockAccountId", stockAccountId);
        return "redirect:/vendedor/estoques/{stockAccountId}/metricas";
    }
}
