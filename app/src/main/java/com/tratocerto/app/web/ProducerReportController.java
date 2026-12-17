package com.tratocerto.app.web;

import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.ConsumptionHistoryApplicationService;
import com.tratocerto.app.service.HistoryReportDetailView;
import com.tratocerto.app.service.InAppAlertService;
import com.tratocerto.app.service.ProducerHistoryReportCenterView;
import com.tratocerto.app.service.ResourceNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Controlador SSR dos relatórios históricos comparativos do produtor, estritamente escopado ao próprio dono. */
@Controller
@RequestMapping("/produtor/relatorios")
public class ProducerReportController {

    private final ConsumptionHistoryApplicationService historyService;
    private final InAppAlertService inAppAlertService;

    public ProducerReportController(
            ConsumptionHistoryApplicationService historyService, InAppAlertService inAppAlertService) {
        this.historyService = historyService;
        this.inAppAlertService = inAppAlertService;
    }

    /** Exibe o comparativo histórico dos estoques do produtor autenticado (mesmo com LGPD revogado). */
    @GetMapping
    public String reports(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) String produto,
            @RequestParam(required = false) String situacao,
            Model model) {
        String producerId = requireProducerId(user);
        String activeStatus = ConsumptionHistoryApplicationService.normalizeStatusFilter(situacao);
        ProducerHistoryReportCenterView center =
                historyService.loadProducerReportCenter(producerId, produto, activeStatus);
        model.addAttribute("center", center);
        model.addAttribute("pendingAlertCount", inAppAlertService.countProducerPendingAlerts(producerId));
        return "producer-reports";
    }

    /** Exibe o detalhe por período do relatório de um estoque do produtor (HTTP 404 caso alheio). */
    @GetMapping("/{stockAccountId}")
    public String reportDetail(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stockAccountId,
            @RequestParam(name = "completo", defaultValue = "false") boolean showAll,
            Model model) {
        String producerId = requireProducerId(user);
        HistoryReportDetailView detail =
                historyService.loadProducerStockReportDetail(producerId, stockAccountId, showAll);
        model.addAttribute("detail", detail);
        model.addAttribute("report", detail.report());
        model.addAttribute("pendingAlertCount", inAppAlertService.countProducerPendingAlerts(producerId));
        return "producer-report-detail";
    }

    private static String requireProducerId(AuthenticatedUser user) {
        if (user == null) {
            throw new ResourceNotFoundException();
        }
        return user.requireProducerId();
    }
}
