package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tratocerto.app.persistence.AlertAcknowledgementEntity;
import com.tratocerto.app.persistence.AlertAcknowledgementRepository;
import com.tratocerto.app.persistence.AppUserEntity;
import com.tratocerto.app.persistence.AppUserRepository;
import com.tratocerto.app.persistence.LgpdConsentEventEntity;
import com.tratocerto.app.persistence.LgpdConsentEventRepository;
import com.tratocerto.app.persistence.LgpdConsentStatus;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.UserRole;
import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.StockWriteService;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.InAppAlertCategory;
import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.MatterBasis;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import com.tratocerto.domain.WeightBracketRule;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
class InAppAlertsIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final LocalDate AS_OF_DATE = LocalDate.of(2026, 11, 10);
    private static final Instant FIXED_NOW =
            AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock businessClock() {
            return Clock.fixed(FIXED_NOW, BusinessTime.ZONE_ID);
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
    private LgpdConsentEventRepository consentEventRepository;

    @Autowired
    private AlertAcknowledgementRepository acknowledgementRepository;

    @Autowired
    private StockWriteService writeService;

    private AuthenticatedUser sellerPrincipal;

    @BeforeEach
    void ensureSharedCatalogAndSellerExist() {
        if (!productRepository.existsById("p5-racao-ctrl")) {
            LocalDate nov01 = LocalDate.of(2026, 11, 1);
            PackagingUnit sack30 = PackagingUnit.sack(30);
            PackagingUnit sack25 = PackagingUnit.sack(25);

            productRepository.saveAndFlush(new ProductEntity(
                    "p5-racao-ctrl",
                    "Racao Controle 30",
                    sack30.label(),
                    sack30.type(),
                    sack30.unitGrams(),
                    FIXED_NOW));
            productRepository.saveAndFlush(new ProductEntity(
                    "p5-sal-adlib", "Mineral AdLib 25", sack25.label(), sack25.type(), sack25.unitGrams(), FIXED_NOW));

            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p5-u-seller",
                    "p5-vendedor",
                    passwordEncoder.encode("senha-vendedor-p5"),
                    UserRole.SELLER,
                    null,
                    true,
                    FIXED_NOW));

            ConsumptionMetricProfile ctrlMetric =
                    ReferenceConsumptionDefaults.fixedCorePerHead("p5-prof-ctrl", nov01, EventAuthor.SELLER, 2_000L);
            writeService.saveSellerMetricProfileVersion(
                    ctrlMetric, MetricScopeType.STORE_PRODUCT, "p5-racao-ctrl", null);

            ConsumptionMetricProfile adLibMetric = new ConsumptionMetricProfile(
                    "p5-prof-adlib",
                    1,
                    nov01,
                    EventAuthor.SELLER,
                    MetricSource.SELLER_METRIC,
                    "Mineral ad libitum 200-400 g/cab/dia",
                    true,
                    MatterBasis.AS_FED,
                    Mass.ZERO,
                    List.of(new WeightBracketRule(
                            Mass.ZERO,
                            Optional.empty(),
                            new IntakeFormula.FixedPerHead(Mass.ofGrams(200L), Mass.ofGrams(400L)),
                            new IntakeFormula.FixedPerHead(Mass.ofGrams(200L), Mass.ofGrams(400L)))));
            writeService.saveSellerMetricProfileVersion(
                    adLibMetric, MetricScopeType.STORE_PRODUCT, "p5-sal-adlib", null);
        }
        sellerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p5-vendedor").orElseThrow());
    }

    @Test
    void rendersInAppAlertsForSellerAndProducerWithHonestyRangesAndFilters() throws Exception {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        PackagingUnit sack30 = PackagingUnit.sack(30);
        PackagingUnit sack25 = PackagingUnit.sack(25);

        AuthenticatedUser producerAlpha =
                createProducerWithUser("p5r-prod-alpha", "Fazenda Horizonte R", "p5r-u-alpha", "p5r-alpha", true);
        createProducerWithUser("p5r-prod-beta", "Estancia Sigilosa R", "p5r-u-beta", "p5r-beta", false);

        // 1. Estoque zerado hoje (STOCK_DEPLETED)
        seedAccountWithDeliveryAndHerd(
                "p5r-sa-depleted",
                "p5r-prod-alpha",
                "p5-racao-ctrl",
                "p5r-cocho-zerado",
                5,
                2,
                nov01,
                30L,
                sack30,
                "lote-r-dep",
                10,
                "p5r-del-dep",
                "p5r-herd-dep");

        // 2. Controlado no ponto de reposição (5 dias <= 5 + 2)
        seedAccountWithDeliveryAndHerd(
                "p5r-sa-reorder-ctrl",
                "p5r-prod-alpha",
                "p5-racao-ctrl",
                "p5r-cocho-repor",
                5,
                2,
                AS_OF_DATE,
                100L,
                sack30,
                "lote-r-ctrl",
                10,
                "p5r-del-rctrl",
                "p5r-herd-rctrl");

        // 3. Ad libitum no ponto de reposição (3 a 6 dias <= 4 + 2)
        seedAccountWithDeliveryAndHerd(
                "p5r-sa-reorder-adlib",
                "p5r-prod-alpha",
                "p5-sal-adlib",
                "p5r-cocho-adlib",
                4,
                2,
                AS_OF_DATE,
                12L,
                sack25,
                "lote-r-adlib",
                10,
                "p5r-del-radlib",
                "p5r-herd-radlib");

        // 4. Inconsistência física pendente (UNRESOLVED_INCONSISTENCY)
        stockAccountRepository.saveAndFlush(new StockAccountEntity(
                "p5r-sa-inconsistency",
                "p5r-prod-alpha",
                "p5-racao-ctrl",
                "p5r-cocho-incons",
                5,
                2,
                5,
                1,
                10,
                1,
                FIXED_NOW));
        StockKey keyInc = new StockKey("p5r-prod-alpha", "p5-racao-ctrl", "p5r-cocho-incons");
        writeService.recordSellerStockEvent(
                "p5r-sa-inconsistency",
                new StockEvent.StockDelivered(
                        "p5r-del-inc", keyInc, nov01, Mass.ofKilograms(60L), sack30, EventAuthor.SELLER));
        writeService.recordProducerStockEvent(
                "p5r-prod-alpha",
                "p5r-sa-inconsistency",
                new StockEvent.PhysicalInventoryCheck(
                        "p5r-chk-inc", keyInc, AS_OF_DATE, Mass.ofKilograms(150L), EventAuthor.PRODUCER));

        // 5. Rebanho não declarado (DATA_PENDING)
        stockAccountRepository.saveAndFlush(new StockAccountEntity(
                "p5r-sa-no-herd",
                "p5r-prod-alpha",
                "p5-racao-ctrl",
                "p5r-cocho-sem-lote",
                5,
                2,
                5,
                1,
                10,
                1,
                FIXED_NOW));
        writeService.recordSellerStockEvent(
                "p5r-sa-no-herd",
                new StockEvent.StockDelivered(
                        "p5r-del-nh",
                        new StockKey("p5r-prod-alpha", "p5-racao-ctrl", "p5r-cocho-sem-lote"),
                        AS_OF_DATE,
                        Mass.ofKilograms(90L),
                        sack30,
                        EventAuthor.SELLER));

        // 6. Margem segura (30 dias > 2 + 1) -> NÃO aparece
        seedAccountWithDeliveryAndHerd(
                "p5r-sa-ok",
                "p5r-prod-alpha",
                "p5-racao-ctrl",
                "p5r-cocho-seguro",
                2,
                1,
                AS_OF_DATE,
                600L,
                sack30,
                "lote-r-ok",
                10,
                "p5r-del-ok",
                "p5r-herd-ok");

        // 7. Beta sem consentimento LGPD
        seedAccountWithDeliveryAndHerd(
                "p5r-sa-beta-secret",
                "p5r-prod-beta",
                "p5-racao-ctrl",
                "p5r-cocho-beta-sigilo",
                5,
                2,
                nov01,
                30L,
                sack30,
                "lote-r-beta",
                10,
                "p5r-del-beta",
                "p5r-herd-beta");

        String sellerAlertsHtml = mockMvc.perform(get("/vendedor/avisos").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertTrue(sellerAlertsHtml.contains("Avisos Internos no Aplicativo — Vendedor"));
        assertTrue(sellerAlertsHtml.contains("America/Sao_Paulo"));
        assertTrue(sellerAlertsHtml.contains("p5r-cocho-zerado"));
        assertTrue(sellerAlertsHtml.contains("p5r-cocho-repor"));
        assertTrue(sellerAlertsHtml.contains("p5r-cocho-adlib"));
        assertTrue(sellerAlertsHtml.contains("p5r-cocho-incons"));
        assertTrue(sellerAlertsHtml.contains("p5r-cocho-sem-lote"));
        assertFalse(sellerAlertsHtml.contains("p5r-cocho-seguro"));
        assertFalse(sellerAlertsHtml.contains("Estancia Sigilosa R"));
        assertFalse(sellerAlertsHtml.contains("p5r-cocho-beta-sigilo"));
        assertTrue(sellerAlertsHtml.contains("Projeção: entre 3 e 6 dias"));
        assertTrue(sellerAlertsHtml.contains("limite conservador de 3 dias (faixa 3–6 dias)"));
        assertTrue(sellerAlertsHtml.contains("2026-11-13"));
        assertTrue(sellerAlertsHtml.contains("2026-11-16"));
        assertTrue(sellerAlertsHtml.contains("Entrega 4 d + folga 2 d = 6 dias"));
        assertTrue(sellerAlertsHtml.contains("3 sacos e 10 kg"));
        assertTrue(sellerAlertsHtml.contains("Matéria natural"));
        assertTrue(sellerAlertsHtml.contains("Inconsistência física pendente:"));
        assertFalse(sellerAlertsHtml.contains("<script"));

        // Filtros SSR do vendedor
        String sellerOnlyInconsistency = mockMvc.perform(get("/vendedor/avisos")
                        .param("filtro", "INCONSISTENCIA")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerOnlyInconsistency.contains("p5r-cocho-incons"));
        assertFalse(sellerOnlyInconsistency.contains("p5r-cocho-repor"));

        String sellerUnknownFilter = mockMvc.perform(
                        get("/vendedor/avisos").param("filtro", "MALICIOSO").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerUnknownFilter.contains("p5r-cocho-repor"));

        // Fila e detalhe do vendedor (incluindo badge persistente no detalhe e métricas)
        String sellerQueueHtml = mockMvc.perform(get("/vendedor/fila").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerQueueHtml.contains("Avisos internos pendentes:"));
        assertTrue(sellerQueueHtml.contains("Abrir central de avisos"));

        String sellerDetailHtml = mockMvc.perform(
                        get("/vendedor/estoques/p5r-sa-reorder-ctrl").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerDetailHtml.contains("Ponto de reposição atingido"));
        assertTrue(sellerDetailHtml.contains("Registrar ciência"));
        assertTrue(sellerDetailHtml.contains("class=\"nav-badge\""));

        // Portal mobile leve do produtor (< 32 KB, sem JS) + filtros do produtor (REPOSICAO, PENDENCIAS, TODOS)
        byte[] producerAlertBytes = mockMvc.perform(get("/produtor/avisos").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertTrue(
                producerAlertBytes.length < 32 * 1024,
                "Página mobile de avisos deve permanecer leve (< 32 KB), atual: " + producerAlertBytes.length);
        String producerAlertsHtml = new String(producerAlertBytes, StandardCharsets.UTF_8);
        assertTrue(producerAlertsHtml.contains("Meus Avisos Internos"));
        assertTrue(producerAlertsHtml.contains("p5r-cocho-adlib"));
        assertTrue(producerAlertsHtml.contains("Projeção: entre 3 e 6 dias"));
        assertFalse(producerAlertsHtml.contains("p5r-cocho-seguro"));
        assertFalse(producerAlertsHtml.contains("<script"));

        String producerReorderOnly = mockMvc.perform(
                        get("/produtor/avisos").param("filtro", "REPOSICAO").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerReorderOnly.contains("p5r-cocho-repor"));
        assertTrue(producerReorderOnly.contains("p5r-cocho-zerado"));
        assertFalse(producerReorderOnly.contains("p5r-cocho-sem-lote"));

        String producerPendingOnly = mockMvc.perform(
                        get("/produtor/avisos").param("filtro", "PENDENCIAS").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerPendingOnly.contains("p5r-cocho-sem-lote"));
        assertFalse(producerPendingOnly.contains("p5r-cocho-repor"));

        String producerConsentWithBadge = mockMvc.perform(
                        get("/produtor/consentimento").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerConsentWithBadge.contains("class=\"nav-badge\">5<"));
    }

    @Test
    void supportsAppendOnlyAcknowledgementIdempotencyRoleNoteIsolationAndReTriggerOnChange() throws Exception {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        PackagingUnit sack30 = PackagingUnit.sack(30);
        PackagingUnit sack25 = PackagingUnit.sack(25);

        AuthenticatedUser producerAlpha =
                createProducerWithUser("p5a-prod-alpha", "Fazenda Ciencia A", "p5a-u-alpha", "p5a-alpha", true);

        seedAccountWithDeliveryAndHerd(
                "p5a-sa-reorder-ctrl",
                "p5a-prod-alpha",
                "p5-racao-ctrl",
                "p5a-cocho-repor",
                5,
                2,
                AS_OF_DATE,
                100L,
                sack30,
                "lote-a-ctrl",
                10,
                "p5a-del-ctrl",
                "p5a-herd-ctrl");
        seedAccountWithDeliveryAndHerd(
                "p5a-sa-reorder-adlib",
                "p5a-prod-alpha",
                "p5-sal-adlib",
                "p5a-cocho-adlib",
                4,
                2,
                AS_OF_DATE,
                12L,
                sack25,
                "lote-a-adlib",
                10,
                "p5a-del-adlib",
                "p5a-herd-adlib");
        seedAccountWithDeliveryAndHerd(
                "p5a-sa-depleted",
                "p5a-prod-alpha",
                "p5-racao-ctrl",
                "p5a-cocho-zerado",
                5,
                2,
                nov01,
                30L,
                sack30,
                "lote-a-dep",
                10,
                "p5a-del-dep",
                "p5a-herd-dep");
        seedAccountWithDeliveryAndHerd(
                "p5a-sa-ok",
                "p5a-prod-alpha",
                "p5-racao-ctrl",
                "p5a-cocho-seguro",
                2,
                1,
                AS_OF_DATE,
                600L,
                sack30,
                "lote-a-ok",
                10,
                "p5a-del-ok",
                "p5a-herd-ok");

        // Conta DATA_PENDING com ciência antiga de um ciclo anterior (recordedAt < FIXED_NOW da entrega atual)
        stockAccountRepository.saveAndFlush(new StockAccountEntity(
                "p5a-sa-no-herd",
                "p5a-prod-alpha",
                "p5-racao-ctrl",
                "p5a-cocho-sem-lote",
                5,
                2,
                5,
                1,
                10,
                1,
                FIXED_NOW));
        writeService.recordSellerStockEvent(
                "p5a-sa-no-herd",
                new StockEvent.StockDelivered(
                        "p5a-del-nh",
                        new StockKey("p5a-prod-alpha", "p5-racao-ctrl", "p5a-cocho-sem-lote"),
                        AS_OF_DATE,
                        Mass.ofKilograms(90L),
                        sack30,
                        EventAuthor.SELLER));
        acknowledgementRepository.saveAndFlush(new AlertAcknowledgementEntity(
                "p5a-sa-no-herd",
                UserRole.SELLER,
                "p5-u-seller",
                InAppAlertCategory.DATA_PENDING,
                "DP|NO_HERD|90000|N|M2v1",
                AS_OF_DATE.minusDays(5),
                "Ciclo antigo encerrado",
                FIXED_NOW.minusSeconds(120)));

        // Ciência do ciclo anterior não suprime novo evento gravado depois dela (L2-02)
        String beforeNewAck = mockMvc.perform(
                        get("/vendedor/estoques/p5a-sa-no-herd").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(beforeNewAck.contains("Condição alterada desde ciência anterior"));
        assertTrue(beforeNewAck.contains("Registrar ciência"));

        // 1. Vendedor registra ciência em p5a-sa-reorder-ctrl com payload XSS
        mockMvc.perform(post("/vendedor/avisos/p5a-sa-reorder-ctrl/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("note", "<script>alert(1)</script> Pedido separado A"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/avisos"))
                .andExpect(flash().attributeExists("successMessage"));

        String sellerAfterAck = mockMvc.perform(get("/vendedor/avisos").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerAfterAck.contains("<script>alert(1)</script>"));
        assertTrue(sellerAfterAck.contains("&lt;script&gt;alert(1)&lt;/script&gt; Pedido separado A"));
        assertTrue(sellerAfterAck.contains("Ciente em 10/11/2026"));
        assertTrue(sellerAfterAck.contains("Condição vigente"));

        // 2. Segundo POST idêntico para mesma condição não cria linha duplicada
        mockMvc.perform(post("/vendedor/avisos/p5a-sa-reorder-ctrl/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("note", "Duplicado"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/avisos"));
        List<AlertAcknowledgementEntity> sellerCtrlAcks =
                acknowledgementRepository.findByStockAccountIdAndRecipientRoleOrderByIdDesc(
                        "p5a-sa-reorder-ctrl", UserRole.SELLER);
        assertEquals(1, sellerCtrlAcks.size());

        // 3. Ciência do vendedor NÃO esconde aviso do produtor e NÃO vaza observação do vendedor
        String producerBeforeAck = mockMvc.perform(get("/produtor/avisos").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(producerBeforeAck.contains("Pedido separado A"));
        assertTrue(producerBeforeAck.contains("p5a-cocho-repor"));

        // 4. Produtor registra ciência própria (com redirectTo=detail) e nota não vaza para vendedor
        mockMvc.perform(post("/produtor/avisos/p5a-sa-reorder-ctrl/ciente")
                        .with(user(producerAlpha))
                        .with(csrf())
                        .param("redirectTo", "detail")
                        .param("note", "Vou buscar amanha na loja A"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/estoques/p5a-sa-reorder-ctrl"))
                .andExpect(flash().attributeExists("successMessage"));

        String sellerCheckNoProducerNote = mockMvc.perform(
                        get("/vendedor/avisos").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerCheckNoProducerNote.contains("Vou buscar amanha na loja A"));

        // 5. Redirect allow-list: "detail" volta ao detalhe; URL maliciosa volta para lista interna
        mockMvc.perform(post("/vendedor/avisos/p5a-sa-reorder-adlib/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("redirectTo", "detail")
                        .param("note", "Ciente no detalhe"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/estoques/p5a-sa-reorder-adlib"));

        mockMvc.perform(post("/vendedor/avisos/p5a-sa-no-herd/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("redirectTo", "https://evil.example/phish"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/avisos"));

        // 6. Validações: nota > 240 chars e estoque OK sem aviso ativo geram flash de erro sem persistir
        mockMvc.perform(post("/vendedor/avisos/p5a-sa-depleted/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("note", "x".repeat(241)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/avisos"))
                .andExpect(flash().attributeExists("errorMessage"));
        assertTrue(acknowledgementRepository
                .findByStockAccountIdAndRecipientRoleOrderByIdDesc("p5a-sa-depleted", UserRole.SELLER)
                .isEmpty());

        mockMvc.perform(post("/vendedor/avisos/p5a-sa-ok/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/avisos"))
                .andExpect(flash().attributeExists("errorMessage"));
        assertTrue(acknowledgementRepository
                .findByStockAccountIdAndRecipientRoleOrderByIdDesc("p5a-sa-ok", UserRole.SELLER)
                .isEmpty());

        // 7. Mudança real da condição (conferência física = 0 em p5a-sa-reorder-ctrl) agrava para STOCK_DEPLETED
        // e reabre o aviso como pendente para vendedor e produtor com indicação de condição alterada
        mockMvc.perform(post("/produtor/estoques/p5a-sa-reorder-ctrl/conferencia")
                        .with(user(producerAlpha))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "0")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/estoques/p5a-sa-reorder-ctrl"));

        String sellerReopenedDetail = mockMvc.perform(
                        get("/vendedor/estoques/p5a-sa-reorder-ctrl").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerReopenedDetail.contains("Estoque zerado / insuficiente hoje"));
        assertTrue(sellerReopenedDetail.contains("Condição alterada desde ciência anterior"));

        String producerReopenedDetail = mockMvc.perform(
                        get("/produtor/estoques/p5a-sa-reorder-ctrl").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerReopenedDetail.contains("Condição alterada desde ciência anterior"));
        assertTrue(producerReopenedDetail.contains("Registrar ciência"));
    }

    @Test
    void enforcesHttp404CrossIsolationLgpdRevocationRoleBoundariesAndCsrf() throws Exception {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        PackagingUnit sack30 = PackagingUnit.sack(30);

        AuthenticatedUser producerAlpha =
                createProducerWithUser("p5s-prod-alpha", "Fazenda Isolamento S", "p5s-u-alpha", "p5s-alpha", true);
        AuthenticatedUser producerBeta =
                createProducerWithUser("p5s-prod-beta", "Estancia Sigilosa S", "p5s-u-beta", "p5s-beta", false);
        AuthenticatedUser producerRev =
                createProducerWithUser("p5s-prod-rev", "Sitio Revogacao S", "p5s-u-rev", "p5s-rev", true);

        seedAccountWithDeliveryAndHerd(
                "p5s-sa-beta-secret",
                "p5s-prod-beta",
                "p5-racao-ctrl",
                "p5s-cocho-beta-sigilo",
                5,
                2,
                nov01,
                30L,
                sack30,
                "lote-s-beta",
                10,
                "p5s-del-beta",
                "p5s-herd-beta");
        seedAccountWithDeliveryAndHerd(
                "p5s-sa-rev",
                "p5s-prod-rev",
                "p5-racao-ctrl",
                "p5s-cocho-rev",
                5,
                2,
                AS_OF_DATE,
                40L,
                sack30,
                "lote-s-rev",
                10,
                "p5s-del-rev",
                "p5s-herd-rev");

        // Sem login -> redireciona para /login
        mockMvc.perform(get("/vendedor/avisos"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/avisos"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // Separação de papéis (403) e CSRF obrigatório (403)
        mockMvc.perform(get("/vendedor/avisos").with(user(producerAlpha))).andExpect(status().isForbidden());
        mockMvc.perform(post("/vendedor/avisos/p5s-sa-rev/ciente")
                        .with(user(producerAlpha))
                        .with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/avisos").with(user(sellerPrincipal))).andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/avisos/p5s-sa-rev/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/vendedor/avisos/p5s-sa-rev/ciente").with(user(sellerPrincipal)))
                .andExpect(status().isForbidden());

        // Com LGPD ativo, vendedor vê p5s-sa-rev e registra ciência
        mockMvc.perform(post("/vendedor/avisos/p5s-sa-rev/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("note", "Segredo S antes da revogacao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/vendedor/avisos"));
        String sellerWithRev = mockMvc.perform(get("/vendedor/avisos").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerWithRev.contains("Sitio Revogacao S"));
        assertTrue(sellerWithRev.contains("Segredo S antes da revogacao"));

        // Produtor Rev revoga consentimento LGPD -> aviso E histórico somem para vendedor e POST retorna 404
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerRev))
                        .with(csrf())
                        .param("status", "REVOKED")
                        .param("note", "Revogado na fase 5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/consentimento"));

        String sellerAfterRevoke = mockMvc.perform(get("/vendedor/avisos").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerAfterRevoke.contains("Sitio Revogacao S"));
        assertFalse(sellerAfterRevoke.contains("p5s-cocho-rev"));
        assertFalse(sellerAfterRevoke.contains("Segredo S antes da revogacao"));

        mockMvc.perform(post("/vendedor/avisos/p5s-sa-rev/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/vendedor/avisos/p5s-sa-beta-secret/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/vendedor/avisos/conta-inexistente/ciente")
                        .with(user(sellerPrincipal))
                        .with(csrf()))
                .andExpect(status().isNotFound());

        // Mesmo sem consentimento LGPD ou após revogação, o próprio produtor continua vendo e dando ciência
        String betaAlerts = mockMvc.perform(get("/produtor/avisos").with(user(producerBeta)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(betaAlerts.contains("p5s-cocho-beta-sigilo"));
        assertTrue(betaAlerts.contains("Desativada — apenas você visualiza estes avisos."));

        mockMvc.perform(post("/produtor/avisos/p5s-sa-beta-secret/ciente")
                        .with(user(producerBeta))
                        .with(csrf())
                        .param("note", "Ciente privado do produtor S"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/avisos"));

        // Isolamento cruzado entre produtores retorna HTTP 404 (nunca 403)
        mockMvc.perform(post("/produtor/avisos/p5s-sa-beta-secret/ciente")
                        .with(user(producerAlpha))
                        .with(csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/produtor/avisos/conta-inexistente/ciente")
                        .with(user(producerAlpha))
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    private AuthenticatedUser createProducerWithUser(
            String producerId, String label, String userId, String username, boolean grantConsent) {
        producerRepository.saveAndFlush(new ProducerEntity(producerId, label, FIXED_NOW));
        AppUserEntity user = appUserRepository.saveAndFlush(new AppUserEntity(
                userId,
                username,
                passwordEncoder.encode("senha-" + username),
                UserRole.PRODUCER,
                producerId,
                true,
                FIXED_NOW));
        if (grantConsent) {
            consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                    producerId, LgpdConsentStatus.GRANTED, EventAuthor.PRODUCER, null, FIXED_NOW));
        }
        return new AuthenticatedUser(user);
    }

    private void seedAccountWithDeliveryAndHerd(
            String stockAccountId,
            String producerId,
            String productId,
            String troughId,
            int deliveryLeadTimeDays,
            int safetyBufferDays,
            LocalDate eventDate,
            long deliveredKg,
            PackagingUnit unit,
            String lotId,
            int heads,
            String deliveryEventId,
            String herdEventId) {
        stockAccountRepository.saveAndFlush(new StockAccountEntity(
                stockAccountId,
                producerId,
                productId,
                troughId,
                deliveryLeadTimeDays,
                safetyBufferDays,
                5,
                1,
                10,
                1,
                FIXED_NOW));
        StockKey key = new StockKey(producerId, productId, troughId);
        writeService.recordSellerStockEvent(
                stockAccountId,
                new StockEvent.StockDelivered(
                        deliveryEventId, key, eventDate, Mass.ofKilograms(deliveredKg), unit, EventAuthor.SELLER));
        writeService.recordHerdEvent(
                producerId,
                new HerdEvent.LotDeclared(
                        herdEventId,
                        eventDate,
                        lotId,
                        key,
                        heads,
                        Mass.ofKilograms(320L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
    }
}
