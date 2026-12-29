package com.tratocerto.app.web;

import com.tratocerto.app.service.ConsumptionHistoryApplicationService;
import com.tratocerto.app.service.HistoryReportDetailView;
import com.tratocerto.app.service.InAppAlertService;
import com.tratocerto.app.service.SellerHistoryReportCenterView;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Controlador SSR dos relatórios históricos comparativos do vendedor com respeito a LGPD e isolamento 404. */
@Controller
@RequestMapping("/vendedor/relatorios")
public class SellerReportController {

    private final ConsumptionHistoryApplicationService historyService;
    private final InAppAlertService inAppAlertService;

    public SellerReportController(
            ConsumptionHistoryApplicationService historyService, InAppAlertService inAppAlertService) {
        this.historyService = historyService;
        this.inAppAlertService = inAppAlertService;
    }

    /** Exibe o comparativo histórico consolidado por cliente e produto para produtores com LGPD ativo. */
    @GetMapping
    public String reports(
            @RequestParam(required = false) String produtor,
            @RequestParam(required = false) String produto,
            @RequestParam(required = false) String situacao,
            Model model) {
        String activeStatus = ConsumptionHistoryApplicationService.normalizeStatusFilter(situacao);
        SellerHistoryReportCenterView center = historyService.loadSellerReportCenter(produtor, produto, activeStatus);
        model.addAttribute("center", center);
        model.addAttribute("pendingAlertCount", inAppAlertService.countSellerPendingAlerts());
        return "seller-reports";
    }

    /** Exibe o detalhe por período do relatório comparativo de um estoque consentido (404 se negado/inexistente). */
    @GetMapping("/{stockAccountId}")
    public String reportDetail(
            @PathVariable String stockAccountId,
            @RequestParam(name = "completo", defaultValue = "false") boolean showAll,
            Model model) {
        HistoryReportDetailView detail = historyService.loadSellerStockReportDetail(stockAccountId, showAll);
        model.addAttribute("detail", detail);
        model.addAttribute("report", detail.report());
        model.addAttribute("pendingAlertCount", inAppAlertService.countSellerPendingAlerts());
        return "seller-report-detail";
    }
}
