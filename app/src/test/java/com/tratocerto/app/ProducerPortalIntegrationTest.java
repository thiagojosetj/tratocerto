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
import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventRepository;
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
import com.tratocerto.app.persistence.StockEventEntity;
import com.tratocerto.app.persistence.StockEventRepository;
import com.tratocerto.app.persistence.StockEventType;
import com.tratocerto.app.persistence.UserRole;
import com.tratocerto.app.security.AuthenticatedUser;
import com.tratocerto.app.service.SellerMetricFormCommand;
import com.tratocerto.app.service.SellerOperationsService;
import com.tratocerto.app.service.StockWriteService;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.MatterBasis;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
class ProducerPortalIntegrationTest extends AbstractPostgresIntegrationTest {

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
    private LgpdConsentEventRepository consentEventRepository;

    @Autowired
    private StockWriteService writeService;

    @Autowired
    private SellerOperationsService sellerOperationsService;

    private AuthenticatedUser producerAlphaPrincipal;
    private AuthenticatedUser producerEmptyPrincipal;
    private AuthenticatedUser sellerPrincipal;

    @BeforeEach
    void seedProducerPortalFixturesOnce() {
        if (!producerRepository.existsById("p4-prod-alpha")) {
            Instant now = AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
            LocalDate nov01 = LocalDate.of(2026, 11, 1);
            LocalDate nov05 = LocalDate.of(2026, 11, 5);
            PackagingUnit sack30 = PackagingUnit.sack(30);
            PackagingUnit sack25 = PackagingUnit.sack(25);

            producerRepository.saveAndFlush(new ProducerEntity("p4-prod-alpha", "Fazenda Campo Limpo", now));
            producerRepository.saveAndFlush(new ProducerEntity("p4-prod-beta", "Sitio Segredo Beta", now));
            producerRepository.saveAndFlush(new ProducerEntity("p4-prod-empty", "Fazenda Sem Estoques", now));

            productRepository.saveAndFlush(new ProductEntity(
                    "p4-racao", "Racao Engorda P4", sack30.label(), sack30.type(), sack30.unitGrams(), now));
            productRepository.saveAndFlush(new ProductEntity(
                    "p4-sal", "Sal Mineral P4", sack25.label(), sack25.type(), sack25.unitGrams(), now));
            productRepository.saveAndFlush(new ProductEntity(
                    "p4-recal", "Nucleo Recalibravel P4", sack30.label(), sack30.type(), sack30.unitGrams(), now));

            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p4-u-alpha",
                    "p4-alpha",
                    passwordEncoder.encode("segredo-p4-alpha"),
                    UserRole.PRODUCER,
                    "p4-prod-alpha",
                    true,
                    now));
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p4-u-empty",
                    "p4-empty",
                    passwordEncoder.encode("segredo-p4-empty"),
                    UserRole.PRODUCER,
                    "p4-prod-empty",
                    true,
                    now));
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "p4-u-seller",
                    "p4-vendedor",
                    passwordEncoder.encode("segredo-p4-seller"),
                    UserRole.SELLER,
                    null,
                    true,
                    now));

            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p4-sa-alpha-racao", "p4-prod-alpha", "p4-racao", "cocho-engorda", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p4-sa-alpha-sal", "p4-prod-alpha", "p4-sal", "cocho-sal-pasto", 4, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p4-sa-alpha-reserva", "p4-prod-alpha", "p4-racao", "cocho-reserva", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p4-sa-alpha-recal", "p4-prod-alpha", "p4-recal", "cocho-recal", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "p4-sa-beta-racao", "p4-prod-beta", "p4-racao", "cocho-beta-privado", 5, 2, 5, 1, 10, 1, now));

            ConsumptionMetricProfile racaoMetric = ReferenceConsumptionDefaults.growthFeedPercentLiveWeight(
                    "p4-prof-racao", nov01, EventAuthor.SELLER);
            ConsumptionMetricProfile salMetric =
                    ReferenceConsumptionDefaults.mineralSaltAdLibitum("p4-prof-sal", nov01, EventAuthor.SELLER);
            ConsumptionMetricProfile recalMetric =
                    ReferenceConsumptionDefaults.fixedCorePerHead("sp-p4-recal", nov01, EventAuthor.SELLER, 1_000L);
            writeService.saveSellerMetricProfileVersion(racaoMetric, MetricScopeType.STORE_PRODUCT, "p4-racao", null);
            writeService.saveSellerMetricProfileVersion(salMetric, MetricScopeType.STORE_PRODUCT, "p4-sal", null);
            writeService.saveSellerMetricProfileVersion(recalMetric, MetricScopeType.STORE_PRODUCT, "p4-recal", null);

            StockKey keyAlphaRacao = new StockKey("p4-prod-alpha", "p4-racao", "cocho-engorda");
            StockKey keyAlphaSal = new StockKey("p4-prod-alpha", "p4-sal", "cocho-sal-pasto");
            StockKey keyAlphaRecal = new StockKey("p4-prod-alpha", "p4-recal", "cocho-recal");
            StockKey keyBetaRacao = new StockKey("p4-prod-beta", "p4-racao", "cocho-beta-privado");

            // 12 sacos (30 kg) + 12 kg = 372 kg entregues hoje -> "12 sacos e 12 kg" (ADR-008)
            writeService.recordSellerStockEvent(
                    "p4-sa-alpha-racao",
                    new StockEvent.StockDelivered(
                            "p4-del-a1",
                            keyAlphaRacao,
                            AS_OF_DATE,
                            Mass.ofGrams(372_000L),
                            sack30,
                            EventAuthor.SELLER));
            // 2 sacos (25 kg) entregues em 05/11 para consumo ad libitum
            writeService.recordSellerStockEvent(
                    "p4-sa-alpha-sal",
                    new StockEvent.StockDelivered(
                            "p4-del-a2", keyAlphaSal, nov05, Mass.ofKilograms(50L), sack25, EventAuthor.SELLER));
            // 10 sacos (300 kg) entregues em 05/11 para testar recalibração e colisão de versão (L2-01/L2-02)
            writeService.recordSellerStockEvent(
                    "p4-sa-alpha-recal",
                    new StockEvent.StockDelivered(
                            "p4-del-a3", keyAlphaRecal, nov05, Mass.ofKilograms(300L), sack30, EventAuthor.SELLER));
            // Beta recebe entrega (nunca deve vazar na área do produtor Alpha)
            writeService.recordSellerStockEvent(
                    "p4-sa-beta-racao",
                    new StockEvent.StockDelivered(
                            "p4-del-b1", keyBetaRacao, AS_OF_DATE, Mass.ofKilograms(300L), sack30, EventAuthor.SELLER));

            writeService.recordHerdEvent(
                    "p4-prod-alpha",
                    new HerdEvent.LotDeclared(
                            "p4-herd-sal",
                            nov05,
                            "lote-pasto",
                            keyAlphaSal,
                            30,
                            Mass.ofKilograms(300L),
                            Mass.ofGrams(400L),
                            EventAuthor.SELLER));
            writeService.recordHerdEvent(
                    "p4-prod-alpha",
                    new HerdEvent.LotDeclared(
                            "p4-herd-recal",
                            nov05,
                            "lote-recal",
                            keyAlphaRecal,
                            10,
                            Mass.ofKilograms(200L),
                            Mass.ZERO,
                            EventAuthor.SELLER));
            writeService.recordHerdEvent(
                    "p4-prod-alpha",
                    new HerdEvent.LotDeclared(
                            "p4-herd-reserva",
                            AS_OF_DATE,
                            "lote-reserva",
                            new StockKey("p4-prod-alpha", "p4-racao", "cocho-reserva"),
                            4,
                            Mass.ofKilograms(280L),
                            Mass.ofGrams(500L),
                            EventAuthor.SELLER));
            writeService.recordHerdEvent(
                    "p4-prod-beta",
                    new HerdEvent.LotDeclared(
                            "p4-herd-beta",
                            AS_OF_DATE,
                            "lote-beta",
                            keyBetaRacao,
                            20,
                            Mass.ofKilograms(300L),
                            Mass.ofGrams(600L),
                            EventAuthor.SELLER));
        }

        producerAlphaPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p4-alpha").orElseThrow());
        producerEmptyPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p4-empty").orElseThrow());
        sellerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("p4-vendedor").orElseThrow());
    }

    @Test
    void supportsFullLightweightMobileProducerWorkflowWithPremisesChecksHerdEventsAndLgpd() throws Exception {
        // 1. Entrada /produtor redireciona para /produtor/estoques; página inicial "/" exibe atalho contextual
        mockMvc.perform(get("/produtor").with(user(producerAlphaPrincipal)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/estoques"));

        String homeProducerHtml = mockMvc.perform(get("/").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(homeProducerHtml.contains("America/Sao_Paulo"));
        assertTrue(homeProducerHtml.contains("/produtor/estoques"));
        assertFalse(homeProducerHtml.contains("/vendedor/fila"));

        String homeSellerHtml = mockMvc.perform(get("/").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(homeSellerHtml.contains("/vendedor/fila"));
        assertFalse(homeSellerHtml.contains("/produtor/estoques"));

        // 2. Produtor declara lote inicial em cocho-engorda (autoria PRODUCER)
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-engorda")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "10")
                        .param("averageWeightKgRaw", "220")
                        .param("dailyWeightGainKgRaw", "0,8"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/estoques/p4-sa-alpha-racao"))
                .andExpect(flash().attributeExists("successMessage"));

        // 3. Mesmo com LGPD inicialmente desativado, produtor vê seus estoques completos em layout 3G leve sem JS
        String listHtml = mockMvc.perform(get("/produtor/estoques").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(listHtml.getBytes(StandardCharsets.UTF_8).length < 32_768);
        assertFalse(listHtml.contains("<script"));
        assertTrue(listHtml.contains("Fazenda Campo Limpo"));
        assertTrue(listHtml.contains("12 sacos e 12 kg"));
        assertTrue(listHtml.contains("Projeção: entre "));
        assertTrue(listHtml.contains("Padrão de referência (aceito) v1"));
        assertTrue(listHtml.contains("Conferência rápida"));
        assertTrue(listHtml.contains("Desativado — apenas você visualiza seus estoques."));
        assertFalse(listHtml.contains("Sitio Segredo Beta"));
        assertFalse(listHtml.contains("cocho-beta-privado"));

        // Vendedor continua recebendo 404 antes do consentimento LGPD
        mockMvc.perform(get("/vendedor/estoques/p4-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());

        // 4. Detalhe do produtor exibe todas as premissas explícitas à vista (inclusive datas de esgotamento ad
        // libitum)
        String detailHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-racao").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(detailHtml.contains("<script"));
        assertTrue(detailHtml.contains("Projeção: ≈"));
        assertTrue(detailHtml.contains("12 sacos e 12 kg"));
        assertTrue(detailHtml.contains("10 cabeças"));
        assertTrue(detailHtml.contains("Padrão de referência (aceito)"));
        assertTrue(detailHtml.contains("Entrega: <span>5d</span>"));
        assertTrue(detailHtml.contains("Folga: <span>2d</span>"));
        assertTrue(detailHtml.contains("Matéria natural"));
        assertTrue(detailHtml.contains("GMD padrão da regra:"));
        assertTrue(detailHtml.contains("01/05"));
        assertTrue(detailHtml.contains("01/10"));
        assertTrue(detailHtml.contains("lote-engorda"));

        String salDetailHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-sal").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(salDetailHtml.contains("Esgotamento previsto"));

        // 5. Demais eventos de rebanho pelo produtor (entrada, saída com XSS escapado, peso, transferência, troca de
        // cocho)
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_ADDED")
                        .param("lotId", "lote-engorda")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "2")
                        .param("averageWeightKgRaw", "230"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_REMOVED")
                        .param("lotId", "lote-engorda")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "1")
                        .param("reason", "Venda <script>alert(1)</script>"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // Erro de validação não persiste evento (incluindo limites L1-01/L1-02 e campos ausentes L3-04)
        int herdCountBeforeError = herdEventRepository
                .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p4-prod-alpha")
                .size();
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_REMOVED")
                        .param("lotId", "lote-engorda")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "999")
                        .param("reason", "Excesso"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-invalido")
                        .param("effectiveDate", "0001-01-01")
                        .param("headCount", "10")
                        .param("averageWeightKgRaw", "220")
                        .param("dailyWeightGainKgRaw", "0,8"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-excesso-cab")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "200000")
                        .param("averageWeightKgRaw", "220")
                        .param("dailyWeightGainKgRaw", "0,8"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-excesso-peso")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "10")
                        .param("averageWeightKgRaw", "999999999")
                        .param("dailyWeightGainKgRaw", "0,8"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        assertEquals(
                herdCountBeforeError,
                herdEventRepository
                        .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p4-prod-alpha")
                        .size());

        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_WEIGHT_UPDATED")
                        .param("lotId", "lote-engorda")
                        .param("effectiveDate", "2026-11-10")
                        .param("averageWeightKgRaw", "225")
                        .param("dailyWeightGainKgRaw", "0,9"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "ANIMALS_TRANSFERRED")
                        .param("lotId", "lote-engorda")
                        .param("targetLotId", "lote-reserva")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-reserva/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_STOCK_CHANGED")
                        .param("lotId", "lote-reserva")
                        .param("effectiveDate", "2026-11-10")
                        .param("targetStockAccountId", "p4-sa-alpha-racao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        List<HerdEventEntity> alphaHerdEvents =
                herdEventRepository.findByProducerIdOrderByEffectiveDateAscEventIdAsc("p4-prod-alpha");
        long producerAuthoredHerdEvents = alphaHerdEvents.stream()
                .filter(e -> e.getAuthor() == EventAuthor.PRODUCER)
                .count();
        assertEquals(6, producerAuthoredHerdEvents);

        String afterHerdHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-racao").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(afterHerdHtml.contains("<script>alert(1)</script>"));
        assertTrue(afterHerdHtml.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(afterHerdHtml.contains("<td>Produtor</td>"));

        // 6. Conferência física rápida pelo produtor: limites (L1-01/L1-02/L3-04), zero, inconsistência
        // (warningMessage)
        // e recalibração (L2-01/L2-02)
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "10")
                        .param("extraKgRaw", "1e10000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "-1")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "1000000000")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "0001-01-01")
                        .param("wholePackages", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-15")
                        .param("wholePackages", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("wholePackages", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        // Recalibração real em p4-sa-alpha-recal: 300 kg entregues em 05/11; 7 sacos (210 kg) em 09/11 -> 2250
        // g/cab/dia
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-recal/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-09")
                        .param("wholePackages", "7")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        String recalHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-recal").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(recalHtml.contains("Medido por conferência física"));
        assertTrue(recalHtml.contains("(v2)"));
        assertTrue(recalHtml.contains("2250 g/cab/dia"));

        // Segunda conferência no mesmo dia (09/11) gera NO_ELAPSED_CONSUMPTION_WINDOW, mas preserva faixas medidas
        // (L2-02)
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-recal/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-09")
                        .param("wholePackages", "7")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));
        String afterSameDayCheckHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-recal").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(afterSameDayCheckHtml.contains("Medido por conferência física"));
        assertTrue(afterSameDayCheckHtml.contains("2250 g/cab/dia"));

        // Vendedor salva métrica personalizada v2 no mesmo profileId (sp-p4-recal) com vigência posterior (10/11):
        // exibição no detalhe deve refletir a nova regra SELLER_METRIC (1500 g/cab/dia), não o MEASURED_CHECK antigo
        // (L2-01)
        sellerOperationsService.saveStoreCustomMetric(
                "p4-recal",
                new SellerMetricFormCommand(
                        AS_OF_DATE,
                        "Ajuste posterior da loja P4",
                        false,
                        MatterBasis.AS_FED,
                        "0",
                        1,
                        List.of(new SellerMetricFormCommand.MetricBracketInput(
                                "0",
                                "",
                                FormulaType.FIXED_PER_HEAD,
                                "1500",
                                "",
                                FormulaType.FIXED_PER_HEAD,
                                "1500",
                                ""))));
        String afterSellerUpdateHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-recal").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(afterSellerUpdateHtml.contains("Métrica do vendedor"));
        assertTrue(afterSellerUpdateHtml.contains("1500 g/cab/dia"));
        assertFalse(afterSellerUpdateHtml.contains("2250 g/cab/dia"));

        // Conferência com cocho zerado (0 sacos e 0 kg) é aceita no sal
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-sal/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "0")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        List<StockEventEntity> salEvents =
                stockEventRepository.findByStockAccountIdOrderByEventDateAscEventIdAsc("p4-sa-alpha-sal");
        assertTrue(salEvents.stream()
                .anyMatch(e -> e.getEventType() == StockEventType.PHYSICAL_INVENTORY_CHECK
                        && e.getAuthor() == EventAuthor.PRODUCER
                        && e.getMassGrams() == 0L));

        // Conferência acima do máximo possível (15 sacos = 450 kg > 372 kg entregues) revela UNRESOLVED_INCONSISTENCY
        // com warningMessage (L2-05)
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "15")
                        .param("extraKgRaw", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("warningMessage"));

        String listInconsistentHtml = mockMvc.perform(get("/produtor/estoques").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(listInconsistentHtml.contains("Inconsistência física pendente"));

        String detailInconsistentHtml = mockMvc.perform(
                        get("/produtor/estoques/p4-sa-alpha-racao").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(detailInconsistentHtml.contains("Inconsistência Física Pendente (Projeção Suspensa)"));
        assertTrue(detailInconsistentHtml.contains("<td>Produtor</td>"));

        // 7. Consentimento LGPD pelo produtor: concessão, GET com XSS escapado e revogação com reflexo no vendedor
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("status", "GRANTED")
                        .param("note", "Liberado <script>xss</script>"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/consentimento"))
                .andExpect(flash().attributeExists("successMessage"));

        String consentGrantedHtml = mockMvc.perform(
                        get("/produtor/consentimento").with(user(producerAlphaPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(consentGrantedHtml.contains("Consentimento concedido (GRANTED)"));
        assertTrue(consentGrantedHtml.contains("America/Sao_Paulo"));
        assertFalse(consentGrantedHtml.contains("<script>xss</script>"));
        assertTrue(consentGrantedHtml.contains("&lt;script&gt;xss&lt;/script&gt;"));

        mockMvc.perform(get("/vendedor/estoques/p4-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("status", "REVOKED")
                        .param("note", "Revogado na Fase 4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/consentimento"))
                .andExpect(flash().attributeExists("successMessage"));

        mockMvc.perform(get("/vendedor/estoques/p4-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());

        List<LgpdConsentEventEntity> consentHistory =
                consentEventRepository.findByProducerIdOrderByIdDesc("p4-prod-alpha");
        assertEquals(2, consentHistory.size());
        assertEquals(LgpdConsentStatus.REVOKED, consentHistory.get(0).getStatus());
        assertEquals(LgpdConsentStatus.GRANTED, consentHistory.get(1).getStatus());

        // 8. Produtor sem contas de estoque renderiza estado vazio limpo (HTTP 200)
        String emptyHtml = mockMvc.perform(get("/produtor/estoques").with(user(producerEmptyPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(emptyHtml.contains("Nenhum estoque cadastrado para a sua propriedade no momento."));

        // 9. Login real via formulário e logout com CSRF para produtor
        MvcResult producerLogin = mockMvc.perform(
                        formLogin("/login").user("p4-alpha").password("segredo-p4-alpha"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();
        HttpSession producerSession = producerLogin.getRequest().getSession(false);
        mockMvc.perform(get("/produtor/estoques").session((MockHttpSession) producerSession))
                .andExpect(status().isOk());
        mockMvc.perform(post("/logout")
                        .session((MockHttpSession) producerSession)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
        mockMvc.perform(get("/produtor/estoques").session((MockHttpSession) producerSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void enforcesHttp404CrossIsolationRoleSeparationAndCsrfAcrossAllProducerEndpoints() throws Exception {
        // Anônimo -> redireciona para /login em GETs
        mockMvc.perform(get("/produtor")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/estoques"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/estoques/p4-sa-alpha-racao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/consentimento"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // ROLE_SELLER não acessa /produtor/** (incluindo /produtor/consentimento) -> HTTP 403
        mockMvc.perform(get("/produtor").with(user(sellerPrincipal))).andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/estoques").with(user(sellerPrincipal))).andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/estoques/p4-sa-alpha-racao").with(user(sellerPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/consentimento").with(user(sellerPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("status", "GRANTED"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(sellerPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-x")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "5")
                        .param("averageWeightKgRaw", "200")
                        .param("dailyWeightGainKgRaw", "0"))
                .andExpect(status().isForbidden());

        // Acesso cruzado de Produtor Alpha em conta de Produtor Beta ou inexistente -> sempre HTTP 404!
        int betaStockCountBefore = stockEventRepository
                .findByStockAccountIdOrderByEventDateAscEventIdAsc("p4-sa-beta-racao")
                .size();
        int betaHerdCountBefore = herdEventRepository
                .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p4-prod-beta")
                .size();

        for (String foreignOrMissing : List.of("p4-sa-beta-racao", "conta-inexistente-p4")) {
            String getBody = mockMvc.perform(
                            get("/produtor/estoques/" + foreignOrMissing).with(user(producerAlphaPrincipal)))
                    .andExpect(status().isNotFound())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertFalse(getBody.contains("Sitio Segredo Beta"));
            assertFalse(getBody.contains("cocho-beta-privado"));

            mockMvc.perform(post("/produtor/estoques/" + foreignOrMissing + "/conferencia")
                            .with(user(producerAlphaPrincipal))
                            .with(csrf())
                            .param("checkDate", "2026-11-10")
                            .param("wholePackages", "1"))
                    .andExpect(status().isNotFound());

            mockMvc.perform(post("/produtor/estoques/" + foreignOrMissing + "/rebanho")
                            .with(user(producerAlphaPrincipal))
                            .with(csrf())
                            .param("eventType", "LOT_DECLARED")
                            .param("lotId", "lote-invasor")
                            .param("effectiveDate", "2026-11-10")
                            .param("headCount", "5")
                            .param("averageWeightKgRaw", "200")
                            .param("dailyWeightGainKgRaw", "0"))
                    .andExpect(status().isNotFound());
        }

        // LOT_STOCK_CHANGED tentando mover lote próprio para conta de outro produtor -> HTTP 404
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .with(csrf())
                        .param("eventType", "LOT_STOCK_CHANGED")
                        .param("lotId", "lote-qualquer")
                        .param("effectiveDate", "2026-11-10")
                        .param("targetStockAccountId", "p4-sa-beta-racao"))
                .andExpect(status().isNotFound());

        assertEquals(
                betaStockCountBefore,
                stockEventRepository
                        .findByStockAccountIdOrderByEventDateAscEventIdAsc("p4-sa-beta-racao")
                        .size());
        assertEquals(
                betaHerdCountBefore,
                herdEventRepository
                        .findByProducerIdOrderByEffectiveDateAscEventIdAsc("p4-prod-beta")
                        .size());

        // Falta de token CSRF nos POSTs do produtor -> HTTP 403
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/conferencia")
                        .with(user(producerAlphaPrincipal))
                        .param("checkDate", "2026-11-10")
                        .param("wholePackages", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/estoques/p4-sa-alpha-racao/rebanho")
                        .with(user(producerAlphaPrincipal))
                        .param("eventType", "LOT_DECLARED")
                        .param("lotId", "lote-sem-csrf")
                        .param("effectiveDate", "2026-11-10")
                        .param("headCount", "5")
                        .param("averageWeightKgRaw", "200")
                        .param("dailyWeightGainKgRaw", "0"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAlphaPrincipal))
                        .param("status", "GRANTED"))
                .andExpect(status().isForbidden());
    }
}
