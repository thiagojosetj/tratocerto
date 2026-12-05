package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tratocerto.app.persistence.AppUserEntity;
import com.tratocerto.app.persistence.AppUserRepository;
import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.ConsumptionMetricProfileRepository;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.LgpdConsentStatus;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.StockEventEntity;
import com.tratocerto.app.persistence.StockEventRepository;
import com.tratocerto.app.persistence.StockEventType;
import com.tratocerto.app.persistence.UserRole;
import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.LgpdConsentService;
import com.tratocerto.app.service.ResourceNotFoundException;
import com.tratocerto.app.service.SellerOperationsService;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingUnit;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
class SellerPortalIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final LocalDate AS_OF_DATE = LocalDate.of(2026, 11, 10);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock businessClock() {
            return Clock.fixed(
                    AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant(), BusinessTime.ZONE_ID);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ProducerRepository producerRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockAccountRepository stockAccountRepository;

    @Autowired
    private StockEventRepository stockEventRepository;

    @Autowired
    private HerdEventRepository herdEventRepository;

    @Autowired
    private ConsumptionMetricProfileRepository metricProfileRepository;

    @Autowired
    private LgpdConsentService lgpdConsentService;

    @Autowired
    private SellerOperationsService sellerOperationsService;

    private AuthenticatedUser sellerPrincipal;
    private AuthenticatedUser producerAlphaPrincipal;
    private AuthenticatedUser producerRevPrincipal;

    @BeforeEach
    void seedSellerPortalFixturesOnce() {
        if (!producerRepository.existsById("p3-prod-alpha")) {
            Instant now = AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
            PackagingUnit sack30 = PackagingUnit.sack(30);
            PackagingUnit sack25 = PackagingUnit.sack(25);

            producerRepository.saveAndFlush(new ProducerEntity("p3-prod-alpha", "Fazenda Horizonte", now));
            producerRepository.saveAndFlush(new ProducerEntity("p3-prod-beta", "Sitio Aurora", now));
            producerRepository.saveAndFlush(new ProducerEntity("p3-prod-hidden", "Estancia Oculta", now));
            producerRepository.saveAndFlush(new ProducerEntity("p3-prod-rev", "Fazenda Revogavel", now));

            productRepository.saveAndFlush(new ProductEntity(
                    "p3-racao", "Racao Recria 18", sack30.label(), sack30.type(), sack30.unitGrams(), now));
            productRepository.saveAndFlush(new ProductEntity(
                    "p3-sal", "Sal Mineral 80", sack25.label(), sack25.type(), sack25.unitGrams(), now));
            productRepository.saveAndFlush(new ProductEntity(
                    "p3-nucleo", "Nucleo Futuro", sack25.label(), sack25.type(), sack25.unitGrams(), now));

            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p3-u-seller",
                    "p3-vendedor",
                    passwordEncoder.encode("segredo-teste-1"),
                    UserRole.SELLER,
                    null,
                    true,
                    now));
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p3-u-alpha",
                    "p3-alpha",
                    passwordEncoder.encode("segredo-teste-2"),
                    UserRole.PRODUCER,
                    "p3-prod-alpha",
                    true,
                    now));
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p3-u-rev",
                    "p3-rev",
                    passwordEncoder.encode("segredo-teste-3"),
                    UserRole.PRODUCER,
                    "p3-prod-rev",
                    true,
                    now));

            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p3-sa-alpha-racao", "p3-prod-alpha", "p3-racao", "cocho-novilhas", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p3-sa-alpha-reserva", "p3-prod-alpha", "p3-racao", "cocho-reserva", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p3-sa-alpha-sal", "p3-prod-alpha", "p3-sal", "cocho-pasto", 4, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p3-sa-beta-racao", "p3-prod-beta", "p3-racao", "cocho-beta", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p3-sa-hidden", "p3-prod-hidden", "p3-racao", "cocho-oculto", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p3-sa-rev", "p3-prod-rev", "p3-racao", "cocho-rev", 5, 2, 5, 1, 10, 1, now));

            lgpdConsentService.recordConsentDecision("p3-prod-alpha", LgpdConsentStatus.GRANTED, "Permitido");
            lgpdConsentService.recordConsentDecision("p3-prod-beta", LgpdConsentStatus.GRANTED, "Permitido");
            lgpdConsentService.recordConsentDecision("p3-prod-rev", LgpdConsentStatus.GRANTED, "Permitido");
        }

        sellerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p3-vendedor").orElseThrow());
        producerAlphaPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p3-alpha").orElseThrow());
        producerRevPrincipal =
                new AuthenticatedUser(appUserRepository.findByUsername("p3-rev").orElseThrow());
    }

    @Test
    void supportsFullSellerWorkflowFromMetricsAndPurchaseVsDeliveryToInconsistencyAndIsolation() throws Exception {
        // 1. Sem métrica configurada, estoque com entrega e rebanho fica bloqueado em MISSING_CONSUMPTION_METRIC
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/eventos-estoque")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "PURCHASE_ORDERED")
                        .param("eventDate", "2026-11-08")
                        .param("expectedDeliveryDate", "2026-11-12")
                        .param("wholePackages", "5")
                        .param("extraKgRaw", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/estoques/p3-sa-alpha-racao"))
                .andExpect(flash().attributeExists("successMessage"));

        String afterPurchaseHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        // Compra registrada aparece no histórico, mas saldo base permanece 0 sacos!
        assertTrue(afterPurchaseHtml.contains("Compra registrada (não soma saldo)"));
        assertTrue(afterPurchaseHtml.contains("0 sacos"));

        // Entrega física: 12 sacos (30 kg) + 12 kg = 372 kg -> "12 sacos e 12 kg" (ADR-008)
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/eventos-estoque")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "STOCK_DELIVERED")
                        .param("eventDate", "2026-11-10")
                        .param("wholePackages", "12")
                        .param("extraKgRaw", "12"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // Declara lote de 10 novilhas (200 kg, GMD 0,8 kg/dia) -> ainda sem métrica
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-novilhas")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "10")
                        .param("averageWeightKgRaw", "200")
                        .param("dailyWeightGainKgRaw", "0,8"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String missingMetricHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(missingMetricHtml.contains("12 sacos e 12 kg"));
        assertTrue(missingMetricHtml.contains("taxa ou métrica de consumo não configurada/aceita"));

        // 2. Aceitar padrão de referência na loja (v1) destrava projeção com origem explícita
        // Antes disso, validar que versão com vigência futura NÃO aparece como vigente hoje e que cobertura incompleta
        // é rejeitada
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-nucleo/padrao")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("preset", "FIXED_CORE_PER_HEAD")
                        .param("effectiveDate", "2026-12-01")
                        .param("fixedGramsPerHeadRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/vendedor/metricas/produtos/p3-nucleo/padrao")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("preset", "FIXED_CORE_PER_HEAD")
                        .param("effectiveDate", "2026-12-01")
                        .param("fixedGramsPerHeadRaw", "150"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String futureListHtml = mockMvc.perform(get("/vendedor/metricas").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(futureListHtml.contains("Vigência futura (2026-12-01)"));

        String futureProductHtml = mockMvc.perform(
                        get("/vendedor/metricas/produtos/p3-nucleo").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(futureProductHtml.contains("agendada para vigência futura em"));

        // Rejeita curva que não inicia em 0 kg ou sem última faixa aberta
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-01")
                        .param("matterBasis", "AS_FED")
                        .param("adLibitum", "false")
                        .param("defaultGmdKgRaw", "0,8")
                        .param("ruleDescription", "Sem inicio zero")
                        .param("bracketCount", "1")
                        .param("brackets[0].minWeightKgRaw", "100")
                        .param("brackets[0].maxWeightKgRaw", "")
                        .param("brackets[0].watersFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].watersMinRaw", "1000")
                        .param("brackets[0].dryFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].dryMinRaw", "1000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-01")
                        .param("matterBasis", "AS_FED")
                        .param("adLibitum", "false")
                        .param("defaultGmdKgRaw", "0,8")
                        .param("ruleDescription", "Ultima fechada")
                        .param("bracketCount", "1")
                        .param("brackets[0].minWeightKgRaw", "0")
                        .param("brackets[0].maxWeightKgRaw", "300")
                        .param("brackets[0].watersFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].watersMinRaw", "1000")
                        .param("brackets[0].dryFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].dryMinRaw", "1000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        String metricsListHtml = mockMvc.perform(get("/vendedor/metricas").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(metricsListHtml.contains("Racao Recria 18"));
        assertTrue(metricsListHtml.contains("Não configurada"));

        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/padrao")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("preset", "GROWTH_FEED_PERCENT_LW")
                        .param("effectiveDate", "2026-11-01"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/metricas/produtos/p3-racao"))
                .andExpect(flash().attributeExists("successMessage"));

        String afterDefaultHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(afterDefaultHtml.contains("Projeção:"));
        assertTrue(afterDefaultHtml.contains("Padrão de referência (aceito)"));
        assertTrue(afterDefaultHtml.contains("v1"));

        // Personalizar curva da loja com 2 faixas contíguas -> v2 no mesmo profileId canônico
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-05")
                        .param("matterBasis", "AS_FED")
                        .param("adLibitum", "false")
                        .param("defaultGmdKgRaw", "0,9")
                        .param("ruleDescription", "Curva loja 2 faixas <script>xss</script>")
                        .param("bracketCount", "2")
                        .param("brackets[0].minWeightKgRaw", "0")
                        .param("brackets[0].maxWeightKgRaw", "210")
                        .param("brackets[0].watersFormulaType", "PROPORTIONAL_TO_WEIGHT")
                        .param("brackets[0].watersMinRaw", "1,00")
                        .param("brackets[0].dryFormulaType", "PROPORTIONAL_TO_WEIGHT")
                        .param("brackets[0].dryMinRaw", "1,00")
                        .param("brackets[1].minWeightKgRaw", "210")
                        .param("brackets[1].maxWeightKgRaw", "")
                        .param("brackets[1].watersFormulaType", "PROPORTIONAL_TO_WEIGHT")
                        .param("brackets[1].watersMinRaw", "1,50")
                        .param("brackets[1].dryFormulaType", "PROPORTIONAL_TO_WEIGHT")
                        .param("brackets[1].dryMinRaw", "1,50"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        List<ConsumptionMetricProfileEntity> storeVersions =
                metricProfileRepository.findByScopeTypeAndProductIdOrderByEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.STORE_PRODUCT, "p3-racao");
        assertEquals(2, storeVersions.size());
        assertEquals(storeVersions.get(0).getProfileId(), storeVersions.get(1).getProfileId());
        assertEquals(2, storeVersions.get(0).getVersion());
        assertEquals(MetricSource.SELLER_METRIC, storeVersions.get(0).getMetricSource());

        String productMetricsHtml = mockMvc.perform(
                        get("/vendedor/metricas/produtos/p3-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(productMetricsHtml.contains("<script>xss</script>"));
        assertTrue(productMetricsHtml.contains("&lt;script&gt;xss&lt;/script&gt;"));
        assertTrue(productMetricsHtml.contains("Métrica do vendedor"));

        // 3. Configurar sal mineral ad libitum (rejeita min >= max; aceita faixa min < max) e validar faixa na fila
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-sal/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-01")
                        .param("matterBasis", "AS_FED")
                        .param("adLibitum", "true")
                        .param("defaultGmdKgRaw", "0,4")
                        .param("ruleDescription", "Sal faixa invalida")
                        .param("bracketCount", "1")
                        .param("brackets[0].minWeightKgRaw", "0")
                        .param("brackets[0].maxWeightKgRaw", "")
                        .param("brackets[0].watersFormulaType", "PROPORTIONAL_TO_WEIGHT")
                        .param("brackets[0].watersMinRaw", "0,025")
                        .param("brackets[0].watersMaxRaw", "0,020")
                        .param("brackets[0].dryFormulaType", "PROPORTIONAL_TO_WEIGHT")
                        .param("brackets[0].dryMinRaw", "0,025")
                        .param("brackets[0].dryMaxRaw", "0,045"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/vendedor/metricas/produtos/p3-sal/padrao")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("preset", "MINERAL_SALT_AD_LIBITUM")
                        .param("effectiveDate", "2026-11-01"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-sal/eventos-estoque")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "STOCK_DELIVERED")
                        .param("eventDate", "2026-11-10")
                        .param("wholePackages", "2")
                        .param("extraKgRaw", ""))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-sal/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-sal")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "25")
                        .param("averageWeightKgRaw", "300")
                        .param("dailyWeightGainKgRaw", "0,4"))
                .andExpect(status().is3xxRedirection());

        // Beta recebe entrega pequena para ficar mais urgente na fila
        mockMvc.perform(post("/vendedor/estoques/p3-sa-beta-racao/eventos-estoque")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "STOCK_DELIVERED")
                        .param("eventDate", "2026-11-10")
                        .param("wholePackages", "1")
                        .param("extraKgRaw", ""))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/vendedor/estoques/p3-sa-beta-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-beta")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "10")
                        .param("averageWeightKgRaw", "300")
                        .param("dailyWeightGainKgRaw", "0"))
                .andExpect(status().is3xxRedirection());

        // Sobrescrita específica em Alpha NÃO afeta Beta
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/metricas/sobrescrever")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-10")
                        .param("matterBasis", "DRY_MATTER")
                        .param("adLibitum", "false")
                        .param("defaultGmdKgRaw", "1,0")
                        .param("ruleDescription", "Ajuste exclusivo Fazenda Horizonte")
                        .param("bracketCount", "1")
                        .param("brackets[0].minWeightKgRaw", "0")
                        .param("brackets[0].maxWeightKgRaw", "")
                        .param("brackets[0].watersFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].watersMinRaw", "2000")
                        .param("brackets[0].dryFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].dryMinRaw", "2000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // GET na página de métricas do cliente exibe comparativo loja vs cliente, sem preencher max no modo controlado
        String clientMetricsHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao/metricas").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(clientMetricsHtml.contains("Sobrescrito/declarado no cliente"));
        assertTrue(clientMetricsHtml.contains("Ajuste exclusivo Fazenda Horizonte"));

        // Edição controlada subsequente sem reenviar max funciona (campos max vêm vazios no modo controlado)
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/metricas/sobrescrever")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-10")
                        .param("matterBasis", "DRY_MATTER")
                        .param("adLibitum", "false")
                        .param("defaultGmdKgRaw", "1,0")
                        .param("ruleDescription", "Ajuste exclusivo Fazenda Horizonte v2")
                        .param("bracketCount", "1")
                        .param("brackets[0].minWeightKgRaw", "0")
                        .param("brackets[0].maxWeightKgRaw", "")
                        .param("brackets[0].watersFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].watersMinRaw", "2200")
                        .param("brackets[0].watersMaxRaw", "")
                        .param("brackets[0].dryFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].dryMinRaw", "2200")
                        .param("brackets[0].dryMaxRaw", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String alphaOverrideHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(alphaOverrideHtml.contains("Sobrescrito/declarado no cliente"));

        String betaStoreHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-beta-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(betaStoreHtml.contains("Métrica do vendedor"));
        assertFalse(betaStoreHtml.contains("Sobrescrito/declarado no cliente"));

        // Fila exibe urgente (Beta) antes de Alpha e mostra faixa explícita ad libitum do sal, ocultando Estancia
        // Oculta
        String queueHtml = mockMvc.perform(get("/vendedor/fila").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(queueHtml.contains("Sitio Aurora"));
        assertTrue(queueHtml.contains("Fazenda Horizonte"));
        assertTrue(queueHtml.contains("Projeção: entre "));
        assertFalse(queueHtml.contains("Estancia Oculta"));
        assertTrue(queueHtml.indexOf("(cocho-beta)") < queueHtml.indexOf("(cocho-novilhas)"));

        // 4. Demais eventos de rebanho pelo vendedor (entrada, saída, peso, transferência, troca de cocho e erro
        // amigável)
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_ADDED")
                        .param("lotId", "lote-novilhas")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "2")
                        .param("averageWeightKgRaw", "240"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_REMOVED")
                        .param("lotId", "lote-novilhas")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "1")
                        .param("reason", "Venda <script>x</script>"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // Remover mais cabeças que existem não persiste e retorna errorMessage
        int herdCountBeforeInvalid = herdEventRepository
                .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p3-prod-alpha")
                .size();
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_REMOVED")
                        .param("lotId", "lote-novilhas")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "999")
                        .param("reason", "Erro proposital"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        assertEquals(
                herdCountBeforeInvalid,
                herdEventRepository
                        .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p3-prod-alpha")
                        .size());

        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_WEIGHT_UPDATED")
                        .param("lotId", "lote-novilhas")
                        .param("effectiveDate", "2026-11-10")
                        .param("averageWeightKgRaw", "230")
                        .param("dailyWeightGainKgRaw", "1,0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // Transferência entre lotes e troca de cocho dentro do mesmo produtor (sem dupla contagem)
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-reserva/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-reserva")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "5")
                        .param("averageWeightKgRaw", "250")
                        .param("dailyWeightGainKgRaw", "0,5"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_TRANSFERRED")
                        .param("lotId", "lote-novilhas")
                        .param("targetLotId", "lote-reserva")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-reserva/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_STOCK_CHANGED")
                        .param("lotId", "lote-reserva")
                        .param("effectiveDate", "2026-11-10")
                        .param("targetStockAccountId", "p3-sa-alpha-racao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // LOT_STOCK_CHANGED apontando para conta de OUTRO produtor retorna HTTP 404!
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_STOCK_CHANGED")
                        .param("lotId", "lote-novilhas")
                        .param("effectiveDate", "2026-11-10")
                        .param("targetStockAccountId", "p3-sa-beta-racao"))
                .andExpect(status().isNotFound());

        // 5. Conferência física gerando UNRESOLVED_INCONSISTENCY e resolução explícita append-only
        // Alpha tinha 372 kg entregues em 10/11; contar 500 kg em 10/11 excede máximo disponível
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/conferencia")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "16")
                        .param("extraKgRaw", "20"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String inconsistentHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(inconsistentHtml.contains("Inconsistência Física Pendente de Resolução"));

        // Data de entrega após a conferência é rejeitada com erro amigável
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/inconsistencia/registrar-entrega")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("deliveryDate", "2026-11-11")
                        .param("wholePackages", "5")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        // Entrega retroativa em 2026-11-09 (5 sacos = 150 kg -> total 522 kg > 500 kg) resolve mantendo histórico!
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/inconsistencia/registrar-entrega")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("deliveryDate", "2026-11-09")
                        .param("wholePackages", "5")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String resolvedHtml = mockMvc.perform(
                        get("/vendedor/estoques/p3-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(resolvedHtml.contains("Inconsistência Física Pendente de Resolução"));
        assertTrue(resolvedHtml.contains("Projeção:"));
        // Conferência original permanece preservada no histórico append-only
        List<StockEventEntity> alphaEvents =
                stockEventRepository.findByStockAccountIdOrderByEventDateAscEventIdAsc("p3-sa-alpha-racao");
        assertTrue(alphaEvents.stream().anyMatch(e -> e.getEventType() == StockEventType.PHYSICAL_INVENTORY_CHECK));
    }

    @Test
    void enforcesHttp404OnUnconsentedOrMissingAccountsAndRoleCsrfBoundariesAcrossAllSellerEndpoints() throws Exception {
        // Produtor sem consentimento LGPD e conta inexistente devem retornar HTTP 404 em TODOS GETs e POSTs
        for (String targetId : List.of("p3-sa-hidden", "conta-inexistente")) {
            mockMvc.perform(get("/vendedor/estoques/" + targetId).with(user(sellerPrincipal)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/vendedor/estoques/" + targetId + "/metricas").with(user(sellerPrincipal)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/vendedor/estoques/" + targetId + "/eventos-estoque")
                            .with(user(sellerPrincipal))
                            .with(csrf())
                            .param("eventType", "STOCK_DELIVERED")
                            .param("eventDate", "2026-11-10")
                            .param("wholePackages", "1"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/vendedor/estoques/" + targetId + "/conferencia")
                            .with(user(sellerPrincipal))
                            .with(csrf())
                            .param("checkDate", "2026-11-10")
                            .param("wholePackages", "1"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/vendedor/estoques/" + targetId + "/inconsistencia/registrar-entrega")
                            .with(user(sellerPrincipal))
                            .with(csrf())
                            .param("deliveryDate", "2026-11-10")
                            .param("wholePackages", "1"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/vendedor/estoques/" + targetId + "/rebanho")
                            .with(user(sellerPrincipal))
                            .with(csrf())
                            .param("eventType", "LOT_DECLARED")
                            .param("lotId", "lote-x")
                            .param("effectiveDate", "2026-11-10")
                            .param("headCount", "5")
                            .param("averageWeightKgRaw", "200")
                            .param("dailyWeightGainKgRaw", "0"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/vendedor/estoques/" + targetId + "/metricas/sobrescrever")
                            .with(user(sellerPrincipal))
                            .with(csrf())
                            .param("effectiveDate", "2026-11-10")
                            .param("matterBasis", "AS_FED")
                            .param("adLibitum", "false")
                            .param("defaultGmdKgRaw", "0,5")
                            .param("ruleDescription", "Nao pode gravar")
                            .param("bracketCount", "1")
                            .param("brackets[0].minWeightKgRaw", "0")
                            .param("brackets[0].watersFormulaType", "FIXED_PER_HEAD")
                            .param("brackets[0].watersMinRaw", "100")
                            .param("brackets[0].dryFormulaType", "FIXED_PER_HEAD")
                            .param("brackets[0].dryMinRaw", "100"))
                    .andExpect(status().isNotFound());
        }

        // Nada foi gravado para conta oculta
        assertTrue(stockEventRepository
                .findByStockAccountIdOrderByEventDateAscEventIdAsc("p3-sa-hidden")
                .isEmpty());
        assertTrue(herdEventRepository
                .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p3-prod-hidden")
                .isEmpty());

        // Produto inexistente -> HTTP 404 (GET e POSTs)
        mockMvc.perform(get("/vendedor/metricas/produtos/produto-inexistente").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/vendedor/metricas/produtos/produto-inexistente/padrao")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("preset", "GROWTH_FEED_PERCENT_LW")
                        .param("effectiveDate", "2026-11-10"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/vendedor/metricas/produtos/produto-inexistente/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "2026-11-10")
                        .param("matterBasis", "AS_FED")
                        .param("adLibitum", "false")
                        .param("defaultGmdKgRaw", "0,8")
                        .param("ruleDescription", "Inexistente")
                        .param("bracketCount", "1")
                        .param("brackets[0].minWeightKgRaw", "0")
                        .param("brackets[0].watersFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].watersMinRaw", "100")
                        .param("brackets[0].dryFormulaType", "FIXED_PER_HEAD")
                        .param("brackets[0].dryMinRaw", "100"))
                .andExpect(status().isNotFound());

        // Binding inválido (data malformada e índice de faixa acima de 256) retorna HTTP 400 limpo (sem 500)
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("effectiveDate", "data-invalida")
                        .param("matterBasis", "AS_FED")
                        .param("ruleDescription", "Teste")
                        .param("defaultGmdKgRaw", "0,8")
                        .param("bracketCount", "1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/personalizar")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("brackets[256].minWeightKgRaw", "0"))
                .andExpect(status().isBadRequest());

        // Anônimo redireciona para /login, PRODUCER recebe 403 e POST sem CSRF recebe 403 nas novas rotas
        mockMvc.perform(get("/vendedor/metricas/produtos/p3-racao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/vendedor/estoques/p3-sa-alpha-racao/metricas"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/vendedor/metricas").with(user(producerAlphaPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/vendedor/metricas/produtos/p3-racao").with(user(producerAlphaPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/vendedor/estoques/p3-sa-alpha-racao/metricas").with(user(producerAlphaPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/vendedor/metricas/produtos/p3-racao/padrao")
                        .with(user(sellerPrincipal))
                        .param("preset", "GROWTH_FEED_PERCENT_LW")
                        .param("effectiveDate", "2026-11-10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/vendedor/estoques/p3-sa-alpha-racao/eventos-estoque")
                        .with(user(sellerPrincipal))
                        .param("eventType", "STOCK_DELIVERED")
                        .param("eventDate", "2026-11-10")
                        .param("wholePackages", "1"))
                .andExpect(status().isForbidden());

        // Login real e logout do vendedor com CSRF
        MvcResult sellerLogin = mockMvc.perform(
                        formLogin("/login").user("p3-vendedor").password("segredo-teste-1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();
        HttpSession sellerSession = sellerLogin.getRequest().getSession(false);
        mockMvc.perform(get("/vendedor/metricas").session((MockHttpSession) sellerSession))
                .andExpect(status().isOk());
        mockMvc.perform(post("/logout").session((MockHttpSession) sellerSession).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
        mockMvc.perform(get("/vendedor/metricas").session((MockHttpSession) sellerSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // Concorrência serializada: revogação LGPD vs escrita simultânea do vendedor em p3-prod-rev
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerRevPrincipal))
                        .with(csrf())
                        .param("status", "GRANTED")
                        .param("note", "Ativo antes da corrida"))
                .andExpect(status().is3xxRedirection());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Future<?> revokeFuture = pool.submit(() -> {
            ready.countDown();
            go.await();
            lgpdConsentService.recordConsentDecision("p3-prod-rev", LgpdConsentStatus.REVOKED, "Concorrente");
            return null;
        });
        Future<Boolean> writeFuture = pool.submit(() -> {
            ready.countDown();
            go.await();
            try {
                sellerOperationsService.recordPurchaseOrDelivery(
                        "p3-sa-rev", StockEventType.STOCK_DELIVERED, AS_OF_DATE, null, 1L, "0");
                return true;
            } catch (ResourceNotFoundException expectedWhenRevokedFirst) {
                return false;
            }
        });
        ready.await();
        go.countDown();
        revokeFuture.get();
        boolean wroteBeforeRevoke = writeFuture.get();
        pool.shutdown();
        assertEquals(
                wroteBeforeRevoke ? 1 : 0,
                stockEventRepository
                        .findByStockAccountIdOrderByEventDateAscEventIdAsc("p3-sa-rev")
                        .size());

        // Após revogação LGPD vigente, leitura e escrita do vendedor retornam HTTP 404 imediatamente
        mockMvc.perform(get("/vendedor/estoques/p3-sa-rev").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/vendedor/estoques/p3-sa-rev/eventos-estoque")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "STOCK_DELIVERED")
                        .param("eventDate", "2026-11-10")
                        .param("wholePackages", "1"))
                .andExpect(status().isNotFound());
    }
}
