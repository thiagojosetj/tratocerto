package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class ConsumptionHistoryReportIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final LocalDate AS_OF_DATE = LocalDate.of(2026, 11, 10);
    private static final Instant FIXED_NOW =
            AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
    private static final int MAX_MOBILE_PAYLOAD_BYTES = 32_768;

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
    private StockWriteService writeService;

    private AuthenticatedUser sellerPrincipal;

    @BeforeEach
    void ensureSharedCatalogAndSellerExist() {
        if (!productRepository.existsById("p6-racao-ctrl")) {
            LocalDate nov01 = LocalDate.of(2026, 11, 1);
            PackagingUnit sack30 = PackagingUnit.sack(30);
            PackagingUnit sack25 = PackagingUnit.sack(25);

            productRepository.saveAndFlush(new ProductEntity(
                    "p6-racao-ctrl",
                    "Racao Controle 30",
                    sack30.label(),
                    sack30.type(),
                    sack30.unitGrams(),
                    FIXED_NOW));
            productRepository.saveAndFlush(new ProductEntity(
                    "p6-sal-adlib", "Mineral AdLib 25", sack25.label(), sack25.type(), sack25.unitGrams(), FIXED_NOW));
            productRepository.saveAndFlush(new ProductEntity(
                    "p6-sem-metrica",
                    "Concentrado Sem Metrica 30",
                    sack30.label(),
                    sack30.type(),
                    sack30.unitGrams(),
                    FIXED_NOW));
            productRepository.saveAndFlush(new ProductEntity(
                    "p6-sigiloso",
                    "Produto Exclusivo Sigiloso 30",
                    sack30.label(),
                    sack30.type(),
                    sack30.unitGrams(),
                    FIXED_NOW));

            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p6-u-seller",
                    "p6-vendedor",
                    passwordEncoder.encode("senha-vendedor-p6"),
                    UserRole.SELLER,
                    null,
                    true,
                    FIXED_NOW));

            ConsumptionMetricProfile ctrlStore =
                    ReferenceConsumptionDefaults.fixedCorePerHead("p6-prof-ctrl", nov01, EventAuthor.SELLER, 2_000L);
            writeService.saveSellerMetricProfileVersion(
                    ctrlStore, MetricScopeType.STORE_PRODUCT, "p6-racao-ctrl", null);

            ConsumptionMetricProfile adLibStore = new ConsumptionMetricProfile(
                    "p6-prof-adlib",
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
                    adLibStore, MetricScopeType.STORE_PRODUCT, "p6-sal-adlib", null);
        }
        sellerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p6-vendedor").orElseThrow());
    }

    @Test
    void rendersComparativeReportsAcrossThreeSourcesAdLibitumInconsistencyAndIncompleteData() throws Exception {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov06 = LocalDate.of(2026, 11, 6);
        PackagingUnit sack30 = PackagingUnit.sack(30);
        PackagingUnit sack25 = PackagingUnit.sack(25);

        AuthenticatedUser producerAlpha =
                createProducerWithUser("p6c-prod-alpha", "Fazenda Boa Vista P6", "p6c-u-alpha", "p6c-alpha", true);

        // 1. Conta controlada com 3 fontes: loja 2 kg/cab/dia (100 kg), cliente 2,5 kg/cab/dia (125 kg), medido 100 kg
        saveStockAccount("p6c-sa-ctrl", "p6c-prod-alpha", "p6-racao-ctrl", "p6c-cocho-ctrl");
        StockKey keyCtrl = new StockKey("p6c-prod-alpha", "p6-racao-ctrl", "p6c-cocho-ctrl");
        ConsumptionMetricProfile clientOverride = new ConsumptionMetricProfile(
                "p6c-ov-ctrl",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "Sobrescrita cliente 2,5 kg/cab/dia",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_500L)))));
        writeService.saveSellerMetricProfileVersion(
                clientOverride, MetricScopeType.CLIENT_STOCK, "p6-racao-ctrl", "p6c-sa-ctrl");
        writeService.recordHerdEvent(
                "p6c-prod-alpha",
                new HerdEvent.LotDeclared(
                        "p6c-h-ctrl",
                        nov01,
                        "p6c-lote-ctrl",
                        keyCtrl,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
        writeService.recordSellerStockEvent(
                "p6c-sa-ctrl",
                new StockEvent.StockDelivered(
                        "p6c-d-ctrl", keyCtrl, nov01, Mass.ofKilograms(200L), sack30, EventAuthor.SELLER));
        writeService.recordProducerStockEvent(
                "p6c-prod-alpha",
                "p6c-sa-ctrl",
                new StockEvent.PhysicalInventoryCheck(
                        "p6c-c-ctrl", keyCtrl, nov06, Mass.ofKilograms(100L), EventAuthor.PRODUCER));

        // 2. Conta ad libitum (200-400 g/cab/dia -> 10 a 20 kg em 50 cab-dia; medido 15 kg -> dentro da faixa)
        saveStockAccount("p6c-sa-adlib", "p6c-prod-alpha", "p6-sal-adlib", "p6c-cocho-adlib");
        StockKey keyAdLib = new StockKey("p6c-prod-alpha", "p6-sal-adlib", "p6c-cocho-adlib");
        writeService.recordHerdEvent(
                "p6c-prod-alpha",
                new HerdEvent.LotDeclared(
                        "p6c-h-adlib",
                        nov01,
                        "p6c-lote-adlib",
                        keyAdLib,
                        10,
                        Mass.ofKilograms(350L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
        writeService.recordSellerStockEvent(
                "p6c-sa-adlib",
                new StockEvent.StockDelivered(
                        "p6c-d-adlib", keyAdLib, nov01, Mass.ofKilograms(50L), sack25, EventAuthor.SELLER));
        writeService.recordProducerStockEvent(
                "p6c-prod-alpha",
                "p6c-sa-adlib",
                new StockEvent.PhysicalInventoryCheck(
                        "p6c-c-adlib", keyAdLib, nov06, Mass.ofKilograms(35L), EventAuthor.PRODUCER));

        // 3. Conta com inconsistência física (contagem maior que entregue)
        saveStockAccount("p6c-sa-inc", "p6c-prod-alpha", "p6-racao-ctrl", "p6c-cocho-inc");
        StockKey keyInc = new StockKey("p6c-prod-alpha", "p6-racao-ctrl", "p6c-cocho-inc");
        writeService.recordSellerStockEvent(
                "p6c-sa-inc",
                new StockEvent.StockDelivered(
                        "p6c-d-inc", keyInc, nov01, Mass.ofKilograms(60L), sack30, EventAuthor.SELLER));
        writeService.recordProducerStockEvent(
                "p6c-prod-alpha",
                "p6c-sa-inc",
                new StockEvent.PhysicalInventoryCheck(
                        "p6c-c-inc", keyInc, nov06, Mass.ofKilograms(120L), EventAuthor.PRODUCER));

        // 4. Conta sem métrica e sem conferência física (dados incompletos / em aberto)
        saveStockAccount("p6c-sa-open", "p6c-prod-alpha", "p6-sem-metrica", "p6c-cocho-open");
        StockKey keyOpen = new StockKey("p6c-prod-alpha", "p6-sem-metrica", "p6c-cocho-open");
        writeService.recordHerdEvent(
                "p6c-prod-alpha",
                new HerdEvent.LotDeclared(
                        "p6c-h-open",
                        nov01,
                        "p6c-lote-open",
                        keyOpen,
                        5,
                        Mass.ofKilograms(280L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
        writeService.recordSellerStockEvent(
                "p6c-sa-open",
                new StockEvent.StockDelivered(
                        "p6c-d-open", keyOpen, nov01, Mass.ofKilograms(90L), sack30, EventAuthor.SELLER));

        // Vendedor — lista consolidada e filtros SSR
        String sellerReportsHtml = mockMvc.perform(get("/vendedor/relatorios").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerReportsHtml.contains("<script"));
        assertTrue(sellerReportsHtml.contains("nav-badge"));
        assertTrue(sellerReportsHtml.contains("Fazenda Boa Vista P6"));
        assertTrue(sellerReportsHtml.contains("Exatamente no projetado (0%)"));
        assertTrue(sellerReportsHtml.contains("-20% abaixo do projetado (-25 kg)"));
        assertTrue(sellerReportsHtml.contains("Dentro da faixa projetada ad libitum"));
        assertTrue(sellerReportsHtml.contains("Projeção: entre 10 kg e 20 kg"));
        assertTrue(sellerReportsHtml.contains("Inconsistência física pendente"));
        assertTrue(sellerReportsHtml.contains("Aguardando conferência física"));
        assertTrue(sellerReportsHtml.contains("/vendedor/relatorios/p6c-sa-ctrl"));

        String filteredInconsHtml = mockMvc.perform(get("/vendedor/relatorios")
                        .param("produtor", "p6c-prod-alpha")
                        .param("situacao", "INCONSISTENCIAS")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(filteredInconsHtml.contains("p6c-cocho-inc"));
        assertFalse(filteredInconsHtml.contains("p6c-cocho-ctrl"));

        String filteredInvalidFallback = mockMvc.perform(get("/vendedor/relatorios")
                        .param("produtor", "p6c-prod-alpha")
                        .param("situacao", "INVALIDO")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(filteredInvalidFallback.contains("p6c-cocho-ctrl"));
        assertTrue(filteredInvalidFallback.contains("p6c-cocho-inc"));

        String filteredMeasuredHtml = mockMvc.perform(get("/vendedor/relatorios")
                        .param("produtor", "p6c-prod-alpha")
                        .param("produto", "p6-sal-adlib")
                        .param("situacao", "MEDIDOS")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(filteredMeasuredHtml.contains("Mineral AdLib 25"));
        assertFalse(filteredMeasuredHtml.contains("p6c-cocho-inc"));
        assertFalse(filteredMeasuredHtml.contains("p6c-cocho-open"));

        // Vendedor — detalhe por períodos e link no detalhe de estoque
        String sellerDetailHtml = mockMvc.perform(
                        get("/vendedor/relatorios/p6c-sa-ctrl").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerDetailHtml.contains("<script"));
        assertTrue(sellerDetailHtml.contains("Período 1: 2026-11-01 → 2026-11-06"));
        assertTrue(sellerDetailHtml.contains("Período Atual em Aberto"));
        assertTrue(sellerDetailHtml.contains("Sobrescrita cliente 2,5 kg/cab/dia"));

        String sellerStockDetailHtml = mockMvc.perform(
                        get("/vendedor/estoques/p6c-sa-ctrl").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerStockDetailHtml.contains("/vendedor/relatorios/p6c-sa-ctrl"));

        // Produtor — lista mobile leve (< 32 KB, zero JS) e filtro SSR
        String producerReportsHtml = mockMvc.perform(get("/produtor/relatorios").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(producerReportsHtml.contains("<script"));
        assertTrue(producerReportsHtml.getBytes(StandardCharsets.UTF_8).length < MAX_MOBILE_PAYLOAD_BYTES);
        assertTrue(producerReportsHtml.contains("Fazenda Boa Vista P6"));
        assertTrue(producerReportsHtml.contains("Projeção: entre 10 kg e 20 kg"));
        assertTrue(producerReportsHtml.contains("/produtor/relatorios/p6c-sa-ctrl"));

        String producerFilteredOpen = mockMvc.perform(get("/produtor/relatorios")
                        .param("produto", "p6-sem-metrica")
                        .param("situacao", "EM_ABERTO")
                        .with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerFilteredOpen.contains("Concentrado Sem Metrica 30"));
        assertTrue(producerFilteredOpen.contains("Aguardando conferência física"));
        assertFalse(producerFilteredOpen.contains("p6c-cocho-ctrl"));

        // Produtor — detalhe mobile leve (< 32 KB) e link no detalhe de estoque
        String producerDetailHtml = mockMvc.perform(
                        get("/produtor/relatorios/p6c-sa-inc").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(producerDetailHtml.contains("<script"));
        assertTrue(producerDetailHtml.getBytes(StandardCharsets.UTF_8).length < MAX_MOBILE_PAYLOAD_BYTES);
        assertTrue(producerDetailHtml.contains("Inconsistência Física Pendente no Histórico"));
        assertTrue(producerDetailHtml.contains("Suspenso por inconsistência física"));

        String producerStockDetailHtml = mockMvc.perform(
                        get("/produtor/estoques/p6c-sa-ctrl").with(user(producerAlpha)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerStockDetailHtml.contains("/produtor/relatorios/p6c-sa-ctrl"));
    }

    @Test
    void enforcesStrictHttp404IsolationLgpdRevocationAndRoleBoundaries() throws Exception {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        PackagingUnit sack30 = PackagingUnit.sack(30);

        AuthenticatedUser producerA =
                createProducerWithUser("p6s-prod-a", "Fazenda A P6", "p6s-u-a", "p6s-alpha", true);
        AuthenticatedUser producerB =
                createProducerWithUser("p6s-prod-b", "Estancia Sigilosa P6", "p6s-u-b", "p6s-beta", false);

        saveStockAccount("p6s-sa-a", "p6s-prod-a", "p6-racao-ctrl", "p6s-cocho-a");
        saveStockAccount("p6s-sa-b", "p6s-prod-b", "p6-sigiloso", "p6s-cocho-b");
        StockKey keyB = new StockKey("p6s-prod-b", "p6-sigiloso", "p6s-cocho-b");
        writeService.recordSellerStockEvent(
                "p6s-sa-b",
                new StockEvent.StockDelivered(
                        "p6s-d-b", keyB, nov01, Mass.ofKilograms(90L), sack30, EventAuthor.SELLER));

        // 1. Anônimo -> 302 para /login (listas e detalhes)
        mockMvc.perform(get("/vendedor/relatorios"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/vendedor/relatorios/p6s-sa-b"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/relatorios"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/relatorios/p6s-sa-b"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // 2. Separação de papéis -> 403
        mockMvc.perform(get("/vendedor/relatorios").with(user(producerA))).andExpect(status().isForbidden());
        mockMvc.perform(get("/vendedor/relatorios/p6s-sa-a").with(user(producerA)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/relatorios").with(user(sellerPrincipal))).andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/relatorios/p6s-sa-a").with(user(sellerPrincipal)))
                .andExpect(status().isForbidden());

        // 3. Isolamento cruzado e IDs inexistentes -> HTTP 404 sem vazar dados alheios
        mockMvc.perform(get("/produtor/relatorios/p6s-sa-b").with(user(producerA)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/produtor/relatorios/nao-existe").with(user(producerA)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/vendedor/relatorios/nao-existe").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        String producerAFilteredByBProduct = mockMvc.perform(get("/produtor/relatorios")
                        .param("produto", "p6-sigiloso")
                        .with(user(producerA)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(producerAFilteredByBProduct.contains("Estancia Sigilosa P6"));
        assertFalse(producerAFilteredByBProduct.contains("Produto Exclusivo Sigiloso 30"));

        // 4. Sem consentimento LGPD: vendedor recebe 404 no detalhe e não vê B na lista (nem filtrando ?produtor= ou
        // ?produto=)
        mockMvc.perform(get("/vendedor/relatorios/p6s-sa-b").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        String sellerBeforeGrant = mockMvc.perform(get("/vendedor/relatorios")
                        .param("produtor", "p6s-prod-b")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerBeforeGrant.contains("Estancia Sigilosa P6"));
        assertFalse(sellerBeforeGrant.contains("p6s-sa-b"));
        String sellerBeforeGrantByProduct = mockMvc.perform(get("/vendedor/relatorios")
                        .param("produto", "p6-sigiloso")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerBeforeGrantByProduct.contains("Estancia Sigilosa P6"));
        assertFalse(sellerBeforeGrantByProduct.contains("Produto Exclusivo Sigiloso 30"));

        // 5. Produtor B concede LGPD -> vendedor enxerga relatório e detalhe
        consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                "p6s-prod-b", LgpdConsentStatus.GRANTED, EventAuthor.PRODUCER, "Autorizado P6", FIXED_NOW));
        String sellerAfterGrant = mockMvc.perform(
                        get("/vendedor/relatorios/p6s-sa-b").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerAfterGrant.contains("Estancia Sigilosa P6"));

        // 6. Produtor B revoga LGPD -> oculto imediatamente para vendedor (HTTP 404), mas visível para Produtor B!
        consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                "p6s-prod-b",
                LgpdConsentStatus.REVOKED,
                EventAuthor.PRODUCER,
                "Revogado P6",
                FIXED_NOW.plusSeconds(10)));
        mockMvc.perform(get("/vendedor/relatorios/p6s-sa-b").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        String sellerAfterRevoke = mockMvc.perform(get("/vendedor/relatorios")
                        .param("produtor", "p6s-prod-b")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertFalse(sellerAfterRevoke.contains("Estancia Sigilosa P6"));

        String producerBAfterRevoke = mockMvc.perform(
                        get("/produtor/relatorios/p6s-sa-b").with(user(producerB)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerBAfterRevoke.contains("Oculto para o vendedor"));
        assertTrue(producerBAfterRevoke.contains("Produto Exclusivo Sigiloso 30"));
    }

    @Test
    void enforcesMobilePaginationLimitPartialComparabilityDisclosureInsufficientDataAndHerdTransfers()
            throws Exception {
        LocalDate oct01 = LocalDate.of(2026, 10, 1);
        PackagingUnit sack30 = PackagingUnit.sack(30);

        AuthenticatedUser producerP =
                createProducerWithUser("p6p-prod", "Fazenda Paginada P6", "p6p-u", "p6p-user", true);

        // 1. Conta com 13 conferências físicas, sobrescrita do cliente vigente apenas nos últimos períodos (L2-01 +
        // L3-05)
        saveStockAccount("p6p-sa-long", "p6p-prod", "p6-racao-ctrl", "p6p-cocho-long");
        saveStockAccount("p6p-sa-dest", "p6p-prod", "p6-sal-adlib", "p6p-cocho-dest");
        saveStockAccount("p6p-sa-insuf", "p6p-prod", "p6-sem-metrica", "p6p-cocho-insuf");

        StockKey keyLong = new StockKey("p6p-prod", "p6-racao-ctrl", "p6p-cocho-long");
        StockKey keyDest = new StockKey("p6p-prod", "p6-sal-adlib", "p6p-cocho-dest");
        StockKey keyInsuf = new StockKey("p6p-prod", "p6-sem-metrica", "p6p-cocho-insuf");

        writeService.recordHerdEvent(
                "p6p-prod",
                new HerdEvent.LotDeclared(
                        "p6p-h-long",
                        oct01,
                        "p6p-lote-1",
                        keyLong,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
        writeService.recordHerdEvent(
                "p6p-prod",
                new HerdEvent.LotDeclared(
                        "p6p-h-dest",
                        oct01,
                        "p6p-lote-2",
                        keyDest,
                        2,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
        // Transferência de 5 cabeças em oct15 sem dupla contagem
        writeService.recordHerdEvent(
                "p6p-prod",
                new HerdEvent.AnimalsTransferred(
                        "p6p-h-trf", oct01.plusDays(14L), "p6p-lote-1", "p6p-lote-2", 5, EventAuthor.PRODUCER));

        // Sobrescrita do cliente entra em vigor apenas em oct25 -> comparabilidade parcial no agregado de cliente
        ConsumptionMetricProfile lateClientOverride = new ConsumptionMetricProfile(
                "p6p-ov-late",
                1,
                oct01.plusDays(24L),
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "Sobrescrita tardia",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_000L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_000L)))));
        writeService.saveSellerMetricProfileVersion(
                lateClientOverride, MetricScopeType.CLIENT_STOCK, "p6-racao-ctrl", "p6p-sa-long");

        writeService.recordSellerStockEvent(
                "p6p-sa-long",
                new StockEvent.StockDelivered(
                        "p6p-d-long", keyLong, oct01, Mass.ofKilograms(1_500L), sack30, EventAuthor.SELLER));
        long remainingKg = 1_500L;
        for (int i = 1; i <= 13; i++) {
            remainingKg -= 20L;
            writeService.recordProducerStockEvent(
                    "p6p-prod",
                    "p6p-sa-long",
                    new StockEvent.PhysicalInventoryCheck(
                            "p6p-c-" + i,
                            keyLong,
                            oct01.plusDays(i * 2L),
                            Mass.ofKilograms(remainingKg),
                            EventAuthor.PRODUCER));
        }

        // 2. Conta apenas com PurchaseOrdered (INSUFFICIENT_DATA)
        writeService.recordSellerStockEvent(
                "p6p-sa-insuf",
                new StockEvent.PurchaseOrdered(
                        "p6p-po-1",
                        keyInsuf,
                        oct01,
                        oct01.plusDays(5L),
                        Mass.ofKilograms(120L),
                        sack30,
                        EventAuthor.SELLER));

        // Filtro INCOMPLETOS no produtor e na lista do vendedor exibe INSUFFICIENT_DATA
        String producerIncompleteHtml = mockMvc.perform(get("/produtor/relatorios")
                        .param("situacao", "INCOMPLETOS")
                        .with(user(producerP)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerIncompleteHtml.contains("p6p-cocho-insuf"));
        assertTrue(producerIncompleteHtml.contains("Dados insuficientes para comparação"));
        assertFalse(producerIncompleteHtml.contains("p6p-cocho-long"));

        // Lista exibe base comparável quando há cobertura parcial do cliente (L2-01)
        String producerListHtml = mockMvc.perform(get("/produtor/relatorios").with(user(producerP)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(producerListHtml.contains("Medido comparável:"));
        assertTrue(producerListHtml.contains("Comparável em"));

        // Detalhe mobile padrão exibe somente 10 períodos mais recentes de 13 e respeita < 32 KB (L3-05)
        String mobileDefaultHtml = mockMvc.perform(
                        get("/produtor/relatorios/p6p-sa-long").with(user(producerP)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(mobileDefaultHtml.getBytes(StandardCharsets.UTF_8).length < MAX_MOBILE_PAYLOAD_BYTES);
        assertTrue(mobileDefaultHtml.contains("Exibindo os 10 períodos mais recentes de 13"));
        assertTrue(mobileDefaultHtml.contains("Medido nos mesmos períodos:"));
        assertTrue(mobileDefaultHtml.contains("Período 13:"));
        assertFalse(mobileDefaultHtml.contains("Período 1:"));

        // ?completo=true exibe todo o histórico de períodos
        String sellerCompleteHtml = mockMvc.perform(get("/vendedor/relatorios/p6p-sa-long")
                        .param("completo", "true")
                        .with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sellerCompleteHtml.contains("Período 1:"));
        assertTrue(sellerCompleteHtml.contains("Período 13:"));
    }

    private AuthenticatedUser createProducerWithUser(
            String producerId, String label, String userId, String username, boolean grantLgpd) {
        producerRepository.saveAndFlush(new ProducerEntity(producerId, label, FIXED_NOW));
        AppUserEntity userEntity = appUserRepository.saveAndFlush(new AppUserEntity(
                userId,
                username,
                passwordEncoder.encode("senha-" + username),
                UserRole.PRODUCER,
                producerId,
                true,
                FIXED_NOW));
        if (grantLgpd) {
            consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                    producerId, LgpdConsentStatus.GRANTED, EventAuthor.PRODUCER, "Consentimento inicial", FIXED_NOW));
        }
        return new AuthenticatedUser(userEntity);
    }

    private void saveStockAccount(String stockAccountId, String producerId, String productId, String troughId) {
        stockAccountRepository.saveAndFlush(
                new StockAccountEntity(stockAccountId, producerId, productId, troughId, 5, 2, 5, 1, 10, 1, FIXED_NOW));
    }
}
