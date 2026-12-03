package com.tratocerto.app.web;

import com.tratocerto.app.service.StockProjectionApplicationService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

/** Controlador autenticado da área do vendedor respeitando consentimento LGPD ativo. */
@Controller
@RequestMapping("/vendedor")
public class SellerStockController {

    private final StockProjectionApplicationService projectionService;

    public SellerStockController(StockProjectionApplicationService projectionService) {
        this.projectionService = projectionService;
    }

    /** Exibe a projeção de um estoque para o vendedor apenas quando há consentimento LGPD vigente. */
    @GetMapping("/estoques/{stockAccountId}")
    public String stockDetail(@PathVariable String stockAccountId, Model model) {
        model.addAttribute("view", projectionService.projectForSeller(stockAccountId));
        return "seller-stock-detail";
    }

    /** Exibe a fila de reposição ordenada contendo somente produtores com consentimento LGPD ativo. */
    @GetMapping("/fila")
    public String reorderQueue(Model model) {
        model.addAttribute("views", projectionService.sellerReorderQueue());
        return "seller-queue";
    }
}
