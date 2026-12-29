package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tratocerto.app.persistence.AlertAcknowledgementEntity;
import com.tratocerto.app.persistence.AlertAcknowledgementRepository;
import com.tratocerto.app.persistence.AppUserEntity;
import com.tratocerto.app.persistence.AppUserRepository;
import com.tratocerto.app.persistence.ConsumptionMetricBracketEntity;
import com.tratocerto.app.persistence.ConsumptionMetricBracketRepository;
import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.ConsumptionMetricProfileRepository;
import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.HerdEventType;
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
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.InAppAlertCategory;
import com.tratocerto.domain.MatterBasis;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingType;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class PostgresMigrationIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Clock businessClock;

    @Autowired
    private ProducerRepository producerRepository;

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
    private ConsumptionMetricBracketRepository metricBracketRepository;

    @Autowired
    private LgpdConsentEventRepository lgpdConsentEventRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private AlertAcknowledgementRepository alertAcknowledgementRepository;

    @Test
    void usesBusinessZoneInSpringClockBean() {
        assertEquals(BusinessTime.ZONE_ID, businessClock.getZone());
    }

    @Test
    void appliesFlywayV1V2AndV3MigrationsOnRealPostgres() {
        Boolean v1Success = jdbcTemplate.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '1'", Boolean.class);
        Boolean v2Success = jdbcTemplate.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '2'", Boolean.class);
        Boolean v3Success = jdbcTemplate.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '3'", Boolean.class);
        assertEquals(Boolean.TRUE, v1Success);
        assertEquals(Boolean.TRUE, v2Success);
        assertEquals(Boolean.TRUE, v3Success);

        Integer heartbeatCount =
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM foundation_heartbeat WHERE id = 1", Integer.class);
        assertEquals(1, heartbeatCount);
    }

    @Test
    void enforcesAppendOnlyTriggersTruncateGuardScopeAndSeasonConstraintsOnPostgres() {
        Instant now = Instant.parse("2026-11-10T15:00:00Z");
        LocalDate date = LocalDate.of(2026, 11, 10);

        producerRepository.saveAndFlush(new ProducerEntity("mig-p1", "Produtor Mig 1", now));
        producerRepository.saveAndFlush(new ProducerEntity("mig-p2", "Produtor Mig 2", now));
        productRepository.saveAndFlush(
                new ProductEntity("mig-prod", "Racao Mig", "saco 30 kg", PackagingType.SACK, 30_000L, now));
        stockAccountRepository.saveAndFlush(
                new StockAccountEntity("mig-sa1", "mig-p1", "mig-prod", "cocho-1", 5, 2, 5, 1, 10, 1, now));
        stockAccountRepository.saveAndFlush(
                new StockAccountEntity("mig-sa2", "mig-p2", "mig-prod", "cocho-1", 5, 2, 5, 1, 10, 1, now));

        stockEventRepository.saveAndFlush(new StockEventEntity(
                "mig-se1",
                "mig-sa1",
                StockEventType.STOCK_DELIVERED,
                date,
                null,
                30_000L,
                "saco 30 kg",
                PackagingType.SACK,
                30_000L,
                EventAuthor.SELLER,
                now));
        herdEventRepository.saveAndFlush(new HerdEventEntity(
                "mig-he1",
                "mig-p1",
                HerdEventType.LOT_DECLARED,
                date,
                "lote-1",
                null,
                "mig-sa1",
                10,
                300_000L,
                0L,
                null,
                EventAuthor.PRODUCER,
                now));
        ConsumptionMetricProfileEntity profile =
                metricProfileRepository.saveAndFlush(new ConsumptionMetricProfileEntity(
                        "mig-prof",
                        1,
                        MetricScopeType.STORE_PRODUCT,
                        "mig-prod",
                        null,
                        date,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "Regra migracao",
                        false,
                        MatterBasis.AS_FED,
                        0L,
                        now));
        ConsumptionMetricBracketEntity bracket =
                metricBracketRepository.saveAndFlush(new ConsumptionMetricBracketEntity(
                        profile.getId(),
                        0,
                        0L,
                        null,
                        FormulaType.FIXED_PER_HEAD,
                        1_000L,
                        1_000L,
                        FormulaType.FIXED_PER_HEAD,
                        1_000L,
                        1_000L));
        LgpdConsentEventEntity consent = lgpdConsentEventRepository.saveAndFlush(
                new LgpdConsentEventEntity("mig-p1", LgpdConsentStatus.GRANTED, EventAuthor.PRODUCER, null, now));
        appUserRepository.saveAndFlush(
                new AppUserEntity("mig-u-seller", "mig-seller", "$2a$10$hash", UserRole.SELLER, null, true, now));
        AlertAcknowledgementEntity ack = alertAcknowledgementRepository.saveAndFlush(new AlertAcknowledgementEntity(
                "mig-sa1",
                UserRole.SELLER,
                "mig-u-seller",
                InAppAlertCategory.REORDER_POINT_REACHED,
                "REORDER_POINT_REACHED|CTRL|2026-11-15|2026-11-15|2026-11-08|5+2",
                date,
                "Ciente de migracao",
                now));

        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("UPDATE stock_events SET mass_grams = 1 WHERE event_id = ?", "mig-se1"));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM stock_events WHERE event_id = ?", "mig-se1"));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.execute("TRUNCATE TABLE stock_events"));

        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("UPDATE herd_events SET head_count = 99 WHERE event_id = ?", "mig-he1"));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM herd_events WHERE event_id = ?", "mig-he1"));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.execute("TRUNCATE TABLE herd_events"));

        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update(
                        "UPDATE consumption_metric_profiles SET rule_description = 'x' WHERE id = ?", profile.getId()));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM consumption_metric_profiles WHERE id = ?", profile.getId()));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.execute("TRUNCATE TABLE consumption_metric_profiles CASCADE"));

        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update(
                        "UPDATE consumption_metric_brackets SET waters_min_value = 99 WHERE id = ?", bracket.getId()));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM consumption_metric_brackets WHERE id = ?", bracket.getId()));
        assertThrows(
                DataAccessException.class, () -> jdbcTemplate.execute("TRUNCATE TABLE consumption_metric_brackets"));

        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update(
                        "UPDATE lgpd_consent_events SET status = 'REVOKED' WHERE id = ?", consent.getId()));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM lgpd_consent_events WHERE id = ?", consent.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.execute("TRUNCATE TABLE lgpd_consent_events"));

        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("UPDATE alert_acknowledgements SET note = 'x' WHERE id = ?", ack.getId()));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM alert_acknowledgements WHERE id = ?", ack.getId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.execute("TRUNCATE TABLE alert_acknowledgements"));

        // Chave estrangeira composta impede ciência gravada como PRODUCER usando usuário SELLER
        assertThrows(
                DataAccessException.class,
                () -> alertAcknowledgementRepository.saveAndFlush(new AlertAcknowledgementEntity(
                        "mig-sa1",
                        UserRole.PRODUCER,
                        "mig-u-seller",
                        InAppAlertCategory.REORDER_POINT_REACHED,
                        "fp-invalid-role",
                        date,
                        null,
                        now)));

        // Chave estrangeira composta impede herd_event de produtor P1 referenciar conta de estoque de P2
        assertThrows(
                DataAccessException.class,
                () -> herdEventRepository.saveAndFlush(new HerdEventEntity(
                        "mig-he-cross",
                        "mig-p1",
                        HerdEventType.LOT_DECLARED,
                        date,
                        "lote-cross",
                        null,
                        "mig-sa2",
                        5,
                        250_000L,
                        0L,
                        null,
                        EventAuthor.PRODUCER,
                        now)));

        // Datas sazonais inválidas (30/02) são rejeitadas tanto na entidade Java quanto na constraint SQL
        assertThrows(
                DateTimeException.class,
                () -> new StockAccountEntity("mig-bad-date", "mig-p1", "mig-prod", "cocho-x", 5, 2, 2, 30, 10, 1, now));
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("""
                        INSERT INTO stock_accounts (
                            id, producer_id, product_id, trough_id,
                            delivery_lead_time_days, safety_buffer_days,
                            dry_season_start_month, dry_season_start_day,
                            waters_season_start_month, waters_season_start_day, created_at
                        ) VALUES (?, ?, ?, ?, 5, 2, 2, 30, 10, 1, ?)
                        """, "mig-bad-sql", "mig-p1", "mig-prod", "cocho-bad", Timestamp.from(now)));

        // STORE_PRODUCT não aceita MEASURED_CHECK no banco (isolamento entre clientes)
        assertThrows(
                DataAccessException.class,
                () -> jdbcTemplate.update("""
                        INSERT INTO consumption_metric_profiles (
                            profile_id, version, scope_type, product_id, stock_account_id,
                            effective_date, author, metric_source, rule_description,
                            ad_libitum, matter_basis, default_daily_weight_gain_grams, recorded_at
                        ) VALUES (
                            ?, 1, 'STORE_PRODUCT', ?, NULL, ?, 'SELLER', 'MEASURED_CHECK',
                            'Invalido', FALSE, 'AS_FED', 0, ?
                        )
                        """, "mig-bad-scope", "mig-prod", date, Timestamp.from(now)));
    }

    @Test
    void rendersServerSideStatusPageWithBusinessZone() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertTrue(html.contains("America/Sao_Paulo"));
    }
}
