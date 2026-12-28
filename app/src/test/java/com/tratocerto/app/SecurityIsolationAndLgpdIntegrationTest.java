package com.tratocerto.app;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import jakarta.servlet.http.HttpSession;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
class SecurityIsolationAndLgpdIntegrationTest extends AbstractPostgresIntegrationTest {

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
    private LgpdConsentEventRepository consentEventRepository;

    @Autowired
    private StockWriteService writeService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AuthenticatedUser producerAPrincipal;
    private AuthenticatedUser producerBPrincipal;
    private AuthenticatedUser sellerPrincipal;

    @BeforeEach
    void seedSecurityFixturesOnce() {
        if (!producerRepository.existsById("sec-prod-a")) {
            Instant now = AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
            LocalDate nov01 = LocalDate.of(2026, 11, 1);
            PackagingUnit sack30 = PackagingUnit.sack(30);

            producerRepository.saveAndFlush(new ProducerEntity("sec-prod-a", "Produtor Alpha", now));
            producerRepository.saveAndFlush(new ProducerEntity("sec-prod-b", "Produtor Beta", now));
            productRepository.saveAndFlush(new ProductEntity(
                    "sec-product", "Suplemento Seguranca", sack30.label(), sack30.type(), sack30.unitGrams(), now));

            AppUserEntity userA = appUserRepository.saveAndFlush(new AppUserEntity(
                    "sec-u-a",
                    "produtor-alpha",
                    passwordEncoder.encode("senha-teste-alpha"),
                    UserRole.PRODUCER,
                    "sec-prod-a",
                    true,
                    now));
            AppUserEntity userDisabled = appUserRepository.saveAndFlush(new AppUserEntity(
                    "sec-u-disabled",
                    "produtor-desabilitado",
                    passwordEncoder.encode("senha-teste-disabled"),
                    UserRole.PRODUCER,
                    "sec-prod-a",
                    false,
                    now));
            AppUserEntity userB = appUserRepository.saveAndFlush(new AppUserEntity(
                    "sec-u-b",
                    "produtor-beta",
                    passwordEncoder.encode("senha-teste-beta"),
                    UserRole.PRODUCER,
                    "sec-prod-b",
                    true,
                    now));
            AppUserEntity seller = appUserRepository.saveAndFlush(new AppUserEntity(
                    "sec-u-seller",
                    "vendedor-loja",
                    passwordEncoder.encode("senha-teste-vendedor"),
                    UserRole.SELLER,
                    null,
                    true,
                    now));

            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "sec-sa-a", "sec-prod-a", "sec-product", "cocho-alpha", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "sec-sa-a-urgent", "sec-prod-a", "sec-product", "cocho-alpha-2", 5, 2, 5, 1, 10, 1, now));
            stockAccountRepository.saveAndFlush(new StockAccountEntity(
                    "sec-sa-b", "sec-prod-b", "sec-product", "cocho-beta-segredo", 5, 2, 5, 1, 10, 1, now));

            ConsumptionMetricProfile metric =
                    ReferenceConsumptionDefaults.fixedCorePerHead("sec-prof-1", nov01, EventAuthor.SELLER, 1_000L);
            writeService.saveSellerMetricProfileVersion(metric, MetricScopeType.STORE_PRODUCT, "sec-product", null);

            StockKey keyA = new StockKey("sec-prod-a", "sec-product", "cocho-alpha");
            StockKey keyAUrgent = new StockKey("sec-prod-a", "sec-product", "cocho-alpha-2");
            StockKey keyB = new StockKey("sec-prod-b", "sec-product", "cocho-beta-segredo");
            writeService.recordSellerStockEvent(
                    "sec-sa-a",
                    new StockEvent.StockDelivered(
                            "sec-del-a", keyA, nov01, Mass.ofKilograms(300L), sack30, EventAuthor.SELLER));
            writeService.recordSellerStockEvent(
                    "sec-sa-a-urgent",
                    new StockEvent.StockDelivered(
                            "sec-del-a-urg", keyAUrgent, nov01, Mass.ofKilograms(100L), sack30, EventAuthor.SELLER));
            writeService.recordSellerStockEvent(
                    "sec-sa-b",
                    new StockEvent.StockDelivered(
                            "sec-del-b", keyB, nov01, Mass.ofKilograms(300L), sack30, EventAuthor.SELLER));

            writeService.recordHerdEvent(
                    "sec-prod-a",
                    new HerdEvent.LotDeclared(
                            "sec-herd-a",
                            nov01,
                            "lote-a",
                            keyA,
                            10,
                            Mass.ofKilograms(300L),
                            Mass.ZERO,
                            EventAuthor.PRODUCER));
            writeService.recordHerdEvent(
                    "sec-prod-a",
                    new HerdEvent.LotDeclared(
                            "sec-herd-a-urg",
                            nov01,
                            "lote-a-urg",
                            keyAUrgent,
                            10,
                            Mass.ofKilograms(300L),
                            Mass.ZERO,
                            EventAuthor.PRODUCER));
            writeService.recordHerdEvent(
                    "sec-prod-b",
                    new HerdEvent.LotDeclared(
                            "sec-herd-b",
                            nov01,
                            "lote-b",
                            keyB,
                            10,
                            Mass.ofKilograms(300L),
                            Mass.ZERO,
                            EventAuthor.PRODUCER));

            assertEquals("produtor-alpha", userA.getUsername());
            assertEquals("produtor-desabilitado", userDisabled.getUsername());
            assertEquals("produtor-beta", userB.getUsername());
            assertEquals("vendedor-loja", seller.getUsername());
        }
        producerAPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("produtor-alpha").orElseThrow());
        producerBPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("produtor-beta").orElseThrow());
        sellerPrincipal = new AuthenticatedUser(
                appUserRepository.findByUsername("vendedor-loja").orElseThrow());
    }

    @Test
    void enforcesAuthenticationFormLoginLogoutRoleSeparationCsrfAndHttp404CrossIsolation() throws Exception {
        // Sem autenticação -> redireciona para /login
        mockMvc.perform(get("/produtor/estoques/sec-sa-a"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/produtor/consentimento"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/vendedor/estoques/sec-sa-a"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/vendedor/fila"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // Login real via formulário com BCrypt, bloqueio de senha errada e conta desabilitada
        MvcResult loginResult = mockMvc.perform(
                        formLogin("/login").user("produtor-alpha").password("senha-teste-alpha"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();
        HttpSession authenticatedSession = loginResult.getRequest().getSession(false);
        mockMvc.perform(get("/produtor/consentimento").session((MockHttpSession) authenticatedSession))
                .andExpect(status().isOk());

        // Logout com CSRF encerra a sessão
        mockMvc.perform(post("/logout")
                        .session((MockHttpSession) authenticatedSession)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
        mockMvc.perform(get("/produtor/consentimento").session((MockHttpSession) authenticatedSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(formLogin("/login").user("produtor-alpha").password("senha-errada"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));
        mockMvc.perform(formLogin("/login").user("produtor-desabilitado").password("senha-teste-disabled"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));

        // Produtor A acessando próprio estoque -> HTTP 200
        String ownHtml = mockMvc.perform(get("/produtor/estoques/sec-sa-a").with(user(producerAPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(ownHtml.contains("Projeção"));
        assertTrue(ownHtml.contains("cocho-alpha"));

        // Acesso cruzado entre produtores DEVE retornar HTTP 404 (nunca 403!) e sem vazar dados alheios
        String crossBody = mockMvc.perform(get("/produtor/estoques/sec-sa-b").with(user(producerAPrincipal)))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(crossBody.contains("Produtor Beta"));
        assertFalse(crossBody.contains("cocho-beta-segredo"));

        mockMvc.perform(get("/produtor/estoques/sec-sa-a").with(user(producerBPrincipal)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/produtor/estoques/sec-sa-inexistente").with(user(producerAPrincipal)))
                .andExpect(status().isNotFound());

        // Rota malformada/não mapeada sob área autenticada retorna o mesmo error-404 (sem Whitelabel)
        String malformedRouteBody = mockMvc.perform(
                        get("/produtor/estoques/a/b").with(user(producerAPrincipal)))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(malformedRouteBody.contains("Recurso não encontrado"));
        assertFalse(malformedRouteBody.contains("Whitelabel Error Page"));

        // Enum inválido retorna 400 genérico em PT-BR sem stack trace/Whitelabel
        String badRequestBody = mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAPrincipal))
                        .with(csrf())
                        .param("status", "INVALID"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(badRequestBody.contains("Não foi possível concluir a solicitação"));
        assertFalse(badRequestBody.contains("MethodArgumentTypeMismatchException"));

        // Método HTTP não suportado retorna 405 genérico em PT-BR sem stack trace
        String methodNotAllowedBody = mockMvc.perform(delete("/produtor/consentimento")
                        .with(user(producerAPrincipal))
                        .with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(methodNotAllowedBody.contains("Não foi possível concluir a solicitação"));
        assertFalse(methodNotAllowedBody.contains("HttpRequestMethodNotSupportedException"));

        // Separação entre áreas de vendedor e produtor + proteção CSRF
        mockMvc.perform(get("/vendedor/fila").with(user(producerAPrincipal))).andExpect(status().isForbidden());
        mockMvc.perform(get("/vendedor/estoques/sec-sa-a").with(user(producerAPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/estoques/sec-sa-a").with(user(sellerPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/produtor/consentimento").with(user(sellerPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAPrincipal))
                        .param("status", "GRANTED"))
                .andExpect(status().isForbidden());
    }

    @Test
    void enforcesRevocableAppendOnlyLgpdConsentAndBatchQueueOrderingOnSellerViews() throws Exception {
        // Estado inicial (sem consentimento): vendedor recebe 404 e fila não expõe o produtor
        mockMvc.perform(get("/vendedor/estoques/sec-sa-a").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        String emptyQueueHtml = mockMvc.perform(get("/vendedor/fila").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(emptyQueueHtml.contains("Produtor Alpha"));
        assertFalse(emptyQueueHtml.contains("Produtor Beta"));

        // Produtor A concede consentimento LGPD incluindo payload XSS na observação
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAPrincipal))
                        .with(csrf())
                        .param("status", "GRANTED")
                        .param("note", "<script>alert(1)</script>\nAutorizado"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/consentimento"));

        String consentHtml = mockMvc.perform(get("/produtor/consentimento").with(user(producerAPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(consentHtml.contains("<script>alert(1)</script>"));
        assertTrue(consentHtml.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(consentHtml.contains("America/Sao_Paulo"));

        String sellerViewA = mockMvc.perform(get("/vendedor/estoques/sec-sa-a").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(sellerViewA.contains("Produtor Alpha"));
        assertTrue(sellerViewA.contains("Projeção"));

        String grantedQueueHtml = mockMvc.perform(get("/vendedor/fila").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(grantedQueueHtml.contains("Produtor Alpha"));
        assertTrue(grantedQueueHtml.contains("(cocho-alpha-2)"));
        assertTrue(grantedQueueHtml.contains("(cocho-alpha)"));
        assertTrue(grantedQueueHtml.indexOf("(cocho-alpha-2)") < grantedQueueHtml.indexOf("(cocho-alpha)"));
        assertFalse(grantedQueueHtml.contains("Produtor Beta"));

        // Produtor B sem consentimento permanece oculto com HTTP 404
        mockMvc.perform(get("/vendedor/estoques/sec-sa-b").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());

        // Produtor A revoga consentimento LGPD -> vendedor volta a receber HTTP 404 e sai da fila
        mockMvc.perform(post("/produtor/consentimento")
                        .with(user(producerAPrincipal))
                        .with(csrf())
                        .param("status", "REVOKED")
                        .param("note", "Revogacao pelo produtor"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produtor/consentimento"));

        mockMvc.perform(get("/vendedor/estoques/sec-sa-a").with(user(sellerPrincipal)))
                .andExpect(status().isNotFound());
        String revokedQueueHtml = mockMvc.perform(get("/vendedor/fila").with(user(sellerPrincipal)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(revokedQueueHtml.contains("Produtor Alpha"));

        // Histórico append-only preserva ambos os eventos (REVOKED mais recente + GRANTED anterior)
        List<LgpdConsentEventEntity> history = consentEventRepository.findByProducerIdOrderByIdDesc("sec-prod-a");
        assertEquals(2, history.size());
        assertEquals(LgpdConsentStatus.REVOKED, history.get(0).getStatus());
        assertEquals(LgpdConsentStatus.GRANTED, history.get(1).getStatus());
    }

    @Test
    void invalidatesActiveSessionImmediatelyWhenUserIsDisabledAndEmitsSecurityHeaders() throws Exception {
        Instant now = AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
        if (!appUserRepository.existsById("sec-u-revoke-live")) {
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "sec-u-revoke-live",
                    "produtor-revogacao-ao-vivo",
                    passwordEncoder.encode("senha-teste-revogacao"),
                    UserRole.PRODUCER,
                    "sec-prod-a",
                    true,
                    now));
        } else {
            jdbcTemplate.update("UPDATE app_users SET enabled = TRUE WHERE id = ?", "sec-u-revoke-live");
        }
        if (!appUserRepository.existsById("sec-u-seller-revoke-live")) {
            appUserRepository.saveAndFlush(new AppUserEntity(
                    "sec-u-seller-revoke-live",
                    "vendedor-revogacao-ao-vivo",
                    passwordEncoder.encode("senha-teste-seller-rev"),
                    UserRole.SELLER,
                    null,
                    true,
                    now));
        } else {
            jdbcTemplate.update("UPDATE app_users SET enabled = TRUE WHERE id = ?", "sec-u-seller-revoke-live");
        }

        // 0. Rotas públicas também emitem política CSP e cabeçalhos defensivos
        assertSecurityHeaders(mockMvc.perform(get("/")).andExpect(status().isOk()), false);
        assertSecurityHeaders(mockMvc.perform(get("/login")).andExpect(status().isOk()), false);

        // 1. Login real com usuário ativo abre sessão funcional
        MvcResult loginResult = mockMvc.perform(
                        formLogin("/login").user("produtor-revogacao-ao-vivo").password("senha-teste-revogacao"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();
        MockHttpSession activeSession =
                (MockHttpSession) loginResult.getRequest().getSession(false);

        assertSecurityHeaders(
                mockMvc.perform(get("/produtor/consentimento").session(activeSession))
                        .andExpect(status().isOk()),
                true);

        // 2. Desativar conta no banco invalida imediatamente a sessão HTTP já aberta (F2-18) — inclusive no 302
        jdbcTemplate.update("UPDATE app_users SET enabled = FALSE WHERE id = ?", "sec-u-revoke-live");

        assertSecurityHeaders(
                mockMvc.perform(get("/produtor/consentimento").session(activeSession))
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("/login?disabled")),
                true);
        assertTrue(activeSession.isInvalid());

        // Reenvio da mesma referência de sessão já invalidada exige nova autenticação
        mockMvc.perform(get("/produtor/estoques/sec-sa-a").session(activeSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // 3. Mesmo comportamento para POST com CSRF e para conta SELLER desabilitada ao vivo
        jdbcTemplate.update("UPDATE app_users SET enabled = TRUE WHERE id = ?", "sec-u-revoke-live");
        MvcResult postLogin = mockMvc.perform(
                        formLogin("/login").user("produtor-revogacao-ao-vivo").password("senha-teste-revogacao"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        MockHttpSession postSession = (MockHttpSession) postLogin.getRequest().getSession(false);
        jdbcTemplate.update("UPDATE app_users SET enabled = FALSE WHERE id = ?", "sec-u-revoke-live");
        mockMvc.perform(post("/produtor/consentimento")
                        .session(postSession)
                        .with(csrf())
                        .param("status", "GRANTED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?disabled"));
        assertTrue(postSession.isInvalid());

        MvcResult sellerLogin = mockMvc.perform(
                        formLogin("/login").user("vendedor-revogacao-ao-vivo").password("senha-teste-seller-rev"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        MockHttpSession sellerSession =
                (MockHttpSession) sellerLogin.getRequest().getSession(false);
        jdbcTemplate.update("UPDATE app_users SET enabled = FALSE WHERE id = ?", "sec-u-seller-revoke-live");
        assertSecurityHeaders(
                mockMvc.perform(get("/vendedor/fila").session(sellerSession))
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("/login?disabled")),
                true);
        assertTrue(sellerSession.isInvalid());

        String disabledLoginHtml = mockMvc.perform(get("/login").param("disabled", ""))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(disabledLoginHtml.contains("Acesso desativado"));
    }

    private static void assertSecurityHeaders(
            org.springframework.test.web.servlet.ResultActions actions, boolean expectNoStore) throws Exception {
        actions.andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("style-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", not(containsString("unsafe-inline"))))
                .andExpect(header().string("Content-Security-Policy", containsString("object-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("base-uri 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("form-action 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));
        if (expectNoStore) {
            actions.andExpect(header().string("Cache-Control", containsString("no-store")));
        }
    }
}
