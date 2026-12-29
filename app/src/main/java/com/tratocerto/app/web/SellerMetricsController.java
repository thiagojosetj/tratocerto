package com.tratocerto.app.web;

import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.app.service.InAppAlertService;
import com.tratocerto.app.service.OperationalValidationException;
import com.tratocerto.app.service.ReferenceDefaultPreset;
import com.tratocerto.app.service.SellerOperationsService;
import com.tratocerto.app.service.SellerProductMetricsView;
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

/** Controlador SSR autenticado para configuração de métricas de consumo por produto da loja (ADR-006). */
@Controller
@RequestMapping("/vendedor/metricas")
public class SellerMetricsController {

    private final SellerOperationsService sellerOperationsService;
    private final InAppAlertService inAppAlertService;

    public SellerMetricsController(
            SellerOperationsService sellerOperationsService, InAppAlertService inAppAlertService) {
        this.sellerOperationsService = sellerOperationsService;
        this.inAppAlertService = inAppAlertService;
    }

    /** Lista o catálogo de produtos da loja e o estado de suas métricas de consumo. */
    @GetMapping
    public String listStoreMetrics(Model model) {
        model.addAttribute("products", sellerOperationsService.listStoreProductMetricSummaries());
        model.addAttribute("pendingAlertCount", inAppAlertService.countSellerPendingAlerts());
        return "seller-metrics-list";
    }

    /** Exibe o formulário de aceitação de padrão de referência, personalização e histórico do produto. */
    @GetMapping("/produtos/{productId}")
    public String productMetrics(@PathVariable String productId, Model model) {
        SellerProductMetricsView metricsView = sellerOperationsService.loadStoreProductMetrics(productId);
        model.addAttribute("metricsView", metricsView);
        if (!model.containsAttribute("metricForm")) {
            ConsumptionMetricProfile prefill =
                    metricsView.activeProfile() != null ? metricsView.activeProfile() : metricsView.latestProfile();
            model.addAttribute("metricForm", MetricFormPayload.fromProfile(prefill, metricsView.today()));
        }
        model.addAttribute("presets", ReferenceDefaultPreset.values());
        model.addAttribute("matterBases", MatterBasis.values());
        model.addAttribute("formulaTypes", FormulaType.values());
        model.addAttribute("pendingAlertCount", inAppAlertService.countSellerPendingAlerts());
        return "seller-product-metrics";
    }

    /** Registra aceitação explícita de um padrão de referência editável na loja. */
    @PostMapping("/produtos/{productId}/padrao")
    public String acceptReferenceDefault(
            @PathVariable String productId,
            @RequestParam ReferenceDefaultPreset preset,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveDate,
            @RequestParam(required = false) String fixedGramsPerHeadRaw,
            RedirectAttributes redirectAttributes) {
        try {
            String message = sellerOperationsService.acceptStoreReferenceDefault(
                    productId, preset, effectiveDate, fixedGramsPerHeadRaw);
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        redirectAttributes.addAttribute("productId", productId);
        return "redirect:/vendedor/metricas/produtos/{productId}";
    }

    /** Registra nova versão personalizada pelo vendedor para o produto na loja ({@code SELLER_METRIC}). */
    @PostMapping("/produtos/{productId}/personalizar")
    public String saveCustomMetric(
            @PathVariable String productId,
            @ModelAttribute("metricForm") MetricFormPayload metricForm,
            RedirectAttributes redirectAttributes) {
        try {
            String message = sellerOperationsService.saveStoreCustomMetric(productId, metricForm.toCommand());
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (OperationalValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            redirectAttributes.addFlashAttribute("metricForm", metricForm);
        }
        redirectAttributes.addAttribute("productId", productId);
        return "redirect:/vendedor/metricas/produtos/{productId}";
    }
}
