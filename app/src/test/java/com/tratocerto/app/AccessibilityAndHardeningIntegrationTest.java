package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

/** Verificação estrutural automatizada de acessibilidade WCAG 2.1 AA, zero JS e orçamento leve 3G. */
@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
class AccessibilityAndHardeningIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final LocalDate AS_OF_DATE = LocalDate.of(2026, 11, 10);
    private static final int PRODUCER_MOBILE_HTML_BUDGET_BYTES = 32_768;
    private static final Pattern TH_PATTERN = Pattern.compile("<th\\b(?![:a-zA-Z])([^>]*)>");
    private static final Pattern LABEL_FOR_PATTERN = Pattern.compile("<label\\b[^>]*\\bfor=\"([^\"]+)\"");
    private static final Pattern FORM_CONTROL_PATTERN =
            Pattern.compile("<(input|select|textarea)\\b([^>]*)>", Pattern.DOTALL);
    private static final Pattern ATTR_ID_PATTERN = Pattern.compile("\\bid=\"([^\"]+)\"");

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
    private LgpdConsentEventRepository consentEventRepository;

    @Autowired
    private StockWriteService writeService;

    private AuthenticatedUser producerPrincipal;
    private AuthenticatedUser sellerPrincipal;

    @BeforeEach
    void seedAccessibilityFixturesOnce() {
        if (!producerRepository.existsById("a11y-prod-1")) {
            LocalDate nov01 = LocalDate.of(2026, 11, 1);
            LocalDate nov08 = LocalDate.of(2026, 11, 8);
            Instant now = AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
            PackagingUnit sack30 = PackagingUnit.sack(30);

            producerRepository.saveAndFlush(new ProducerEntity("a11y-prod-1", "Fazenda Acessibilidade", now));
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "a11y-u-prod",
                    "a11y-produtor",
                    passwordEncoder.encode("senha-a11y-prod"),
                    UserRole.PRODUCER,
                    "a11y-prod-1",
                    true,
                    now));
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "a11y-u-seller",
                    "a11y-vendedor",
                    passwordEncoder.encode("senha-a11y-seller"),
                    UserRole.SELLER,
                    null,
                    true,
                    now));

            productRepository.saveAndFlush(new ProductEntity(
                    "a11y-prod", "Suplemento A11y", sack30.label(), sack30.type(), sack30.unitGrams(), now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "a11y-sa-1", "a11y-prod-1", "a11y-prod", "cocho-a11y", 5, 2, 5, 1, 10, 1, now));

            ConsumptionMetricProfile metric =
                    ReferenceConsumptionDefaults.fixedCorePerHead("a11y-prof", nov01, EventAuthor.SELLER, 2_000L);
            writeService.saveSellerMetricProfileVersion(metric, MetricScopeType.STORE_PRODUCT, "a11y-prod", null);

            StockKey key = new StockKey("a11y-prod-1", "a11y-prod", "cocho-a11y");
            writeService.recordSellerStockEvent(
                    "a11y-sa-1",
                    new StockEvent.StockDelivered(
                            "a11y-del-1", key, nov01, Mass.ofKilograms(300L), sack30, EventAuthor.SELLER));
            writeService.recordProducerStockEvent(
                    "a11y-prod-1",
                    "a11y-sa-1",
                    new StockEvent.PhysicalInventoryCheck(
                            "a11y-chk-1", key, nov08, Mass.ofKilograms(160L), EventAuthor.PRODUCER));
            writeService.recordHerdEvent(
                    "a11y-prod-1",
                    new HerdEvent.LotDeclared(
                            "a11y-he-1",
                            nov01,
                            "lote-a11y",
                            key,
                            10,
                            Mass.ofKilograms(300L),
                            Mass.ZERO,
                            EventAuthor.PRODUCER));

            consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                    "a11y-prod-1", LgpdConsentStatus.GRANTED, EventAuthor.PRODUCER, "A11y consentimento", now));
        }

        producerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("a11y-produtor").orElseThrow());
        sellerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("a11y-vendedor").orElseThrow());
    }

    @Test
    void enforcesStructuralAccessibilityZeroJavascriptAndMobileBudgetAcrossRenderedRoutes() throws Exception {
        String css = mockMvc.perform(get("/css/tratocerto.css"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(css.contains(".skip-link"));
        assertTrue(css.contains(".sr-only"));
        assertTrue(css.contains(":focus-visible"));
        assertTrue(css.contains("min-height: 44px"));

        assertAccessiblePage(
                mockMvc.perform(get("/"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                false,
                false);
        assertAccessiblePage(
                mockMvc.perform(get("/login"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                false,
                false);

        String loginErrorHtml = mockMvc.perform(get("/login").param("error", ""))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertAccessiblePage(loginErrorHtml, false, false);
        assertTrue(loginErrorHtml.contains("role=\"alert\""));

        String loginDisabledHtml = mockMvc.perform(get("/login").param("disabled", ""))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertAccessiblePage(loginDisabledHtml, false, false);
        assertTrue(loginDisabledHtml.contains("role=\"alert\""));

        String loginLogoutHtml = mockMvc.perform(get("/login").param("logout", ""))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertAccessiblePage(loginLogoutHtml, false, false);
        assertTrue(loginLogoutHtml.contains("role=\"status\""));

        String notFoundHtml = mockMvc.perform(
                        get("/produtor/estoques/inexistente").with(user(producerPrincipal)))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertAccessiblePage(notFoundHtml, false, false);
        assertTrue(notFoundHtml.contains("Voltar para a página inicial"));

        String badRequestErrorHtml = mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerPrincipal))
                        .with(csrf())
                        .param("status", "INVALID"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertAccessiblePage(badRequestErrorHtml, false, false);
        assertTrue(badRequestErrorHtml.contains("role=\"alert\""));
        assertTrue(badRequestErrorHtml.contains("Voltar para a página inicial"));

        org.springframework.test.web.servlet.MvcResult flashRedirect = mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerPrincipal))
                        .with(csrf())
                        .param("status", "GRANTED")
                        .param("note", "Ensaio flash a11y"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String consentFlashHtml = mockMvc.perform(get("/produtor/consentimento")
                        .with(user(producerPrincipal))
                        .flashAttrs(flashRedirect.getFlashMap()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertAccessiblePage(consentFlashHtml, true, true);
        assertTrue(consentFlashHtml.contains("role=\"status\""));

        for (String route : List.of(
                "/produtor/estoques",
                "/produtor/estoques/a11y-sa-1",
                "/produtor/avisos",
                "/produtor/relatorios",
                "/produtor/relatorios/a11y-sa-1",
                "/produtor/consentimento")) {
            String html = mockMvc.perform(get(route).with(user(producerPrincipal)))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertAccessiblePage(html, true, true);
        }

        String producerAlertsFiltered = mockMvc.perform(
                        get("/produtor/avisos").param("filtro", "REPOSICAO").with(user(producerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(producerAlertsFiltered.contains("aria-current=\"true\""));

        for (String route : List.of(
                "/vendedor/fila",
                "/vendedor/avisos",
                "/vendedor/relatorios",
                "/vendedor/relatorios/a11y-sa-1",
                "/vendedor/metricas",
                "/vendedor/metricas/produtos/a11y-prod")) {
            String html = mockMvc.perform(get(route).with(user(sellerPrincipal)))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertAccessiblePage(html, true, false);
        }

        String sellerAlertsFiltered = mockMvc.perform(
                        get("/vendedor/avisos").param("filtro", "REPOSICAO").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(sellerAlertsFiltered.contains("aria-current=\"true\""));

        for (String route : List.of("/vendedor/estoques/a11y-sa-1", "/vendedor/estoques/a11y-sa-1/metricas")) {
            String html = mockMvc.perform(get(route).with(user(sellerPrincipal)))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertAccessiblePage(html, false, false);
        }
    }

    private static void assertAccessiblePage(String html, boolean requireNavCurrent, boolean checkProducerBudget) {
        assertTrue(html.contains("<html lang=\"pt-BR\""), "Deve declarar lang=pt-BR");
        assertTrue(html.contains("<meta name=\"viewport\""), "Deve declarar viewport responsivo");
        assertTrue(html.contains("class=\"skip-link\" href=\"#conteudo-principal\""), "Deve expor skip-link");
        assertTrue(html.contains("<main id=\"conteudo-principal\" tabindex=\"-1\""), "Deve expor main focável");
        assertTrue(html.contains("<h1"), "Deve conter título h1");
        assertFalse(html.toLowerCase().contains("<script"), "Interface SSR deve manter zero tags <script>");
        assertFalse(
                html.contains("style=\""),
                "Templates SSR devem manter zero atributos style inline (CSP style-src 'self')");

        if (requireNavCurrent) {
            assertTrue(html.contains("aria-current=\"page\""), "Navegação ativa deve marcar aria-current=page");
        }
        assertAllFormControlsLabeled(html);

        Matcher thMatcher = TH_PATTERN.matcher(html);
        while (thMatcher.find()) {
            assertTrue(
                    thMatcher.group(1).contains("scope=\"col\""),
                    "Cabeçalho de tabela sem scope=col: " + thMatcher.group(0));
        }

        if (checkProducerBudget) {
            int bytes = html.getBytes(StandardCharsets.UTF_8).length;
            assertTrue(
                    bytes <= PRODUCER_MOBILE_HTML_BUDGET_BYTES,
                    "Payload HTML do produtor excedeu 32 KB: " + bytes + " bytes");
        }
        assertEquals(1, countOccurrences(html, "<h1"), "Cada página deve ter exatamente um <h1>");
    }

    private static void assertAllFormControlsLabeled(String html) {
        Set<String> labelTargets = new HashSet<>();
        Matcher labelMatcher = LABEL_FOR_PATTERN.matcher(html);
        while (labelMatcher.find()) {
            labelTargets.add(labelMatcher.group(1));
        }

        Matcher controlMatcher = FORM_CONTROL_PATTERN.matcher(html);
        while (controlMatcher.find()) {
            String attrs = controlMatcher.group(2);
            if (attrs.contains("type=\"hidden\"")) {
                continue;
            }
            boolean hasAria = attrs.contains("aria-label=") || attrs.contains("aria-labelledby=");
            Matcher idMatcher = ATTR_ID_PATTERN.matcher(attrs);
            boolean hasLabelFor = idMatcher.find() && labelTargets.contains(idMatcher.group(1));
            assertTrue(
                    hasAria || hasLabelFor,
                    "Controle de formulário sem label explícito ou aria-label: <" + controlMatcher.group(1) + attrs
                            + ">");
        }
    }

    private static int countOccurrences(String text, String token) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(token, idx)) != -1) {
            count++;
            idx += token.length();
        }
        return count;
    }
}
