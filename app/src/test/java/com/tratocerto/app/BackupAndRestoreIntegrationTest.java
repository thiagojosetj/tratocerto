package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import com.tratocerto.app.service.StockWriteService;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.InAppAlertCategory;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Ensaio automatizado da Fase 7 (TRATO-3): gera backup real via pg_dump a partir do banco de
 * origem com massa sintética e restaura em um container PostgreSQL descartável separado via
 * pg_restore, validando integridade, Flyway, triggers append-only e preservação da origem.
 */
@SpringBootTest
class BackupAndRestoreIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final List<String> ALL_TABLES = List.of(
            "flyway_schema_history",
            "foundation_heartbeat",
            "producers",
            "app_users",
            "products",
            "stock_accounts",
            "stock_events",
            "herd_events",
            "consumption_metric_profiles",
            "consumption_metric_brackets",
            "lgpd_consent_events",
            "alert_acknowledgements");

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    private AlertAcknowledgementRepository alertAcknowledgementRepository;

    @Autowired
    private StockWriteService writeService;

    @TempDir
    Path tempDir;

    @Test
    void backsUpSyntheticDatabaseAndRestoresIntoDisposablePostgresPreservingOrigin() throws Exception {
        seedSyntheticDatasetOnce();

        Map<String, Long> originCountsBefore = captureOriginTableCounts();
        assertTrue(originCountsBefore.get("producers") >= 1L);
        assertTrue(originCountsBefore.get("stock_events") >= 2L);
        assertTrue(originCountsBefore.get("herd_events") >= 1L);
        assertTrue(originCountsBefore.get("consumption_metric_profiles") >= 1L);
        assertTrue(originCountsBefore.get("consumption_metric_brackets") >= 1L);
        assertTrue(originCountsBefore.get("lgpd_consent_events") >= 1L);
        assertTrue(originCountsBefore.get("alert_acknowledgements") >= 1L);

        String uniqueSuffix = UUID.randomUUID().toString();
        String originContainerDumpPath = "/tmp/tratocerto-origin-" + uniqueSuffix + ".dump";
        Path hostDumpPath = tempDir.resolve("tratocerto-synthetic.dump");

        try {
            ExecResult dumpResult = POSTGRES.execInContainer(
                    "env",
                    "PGPASSWORD=" + POSTGRES.getPassword(),
                    "pg_dump",
                    "-U",
                    POSTGRES.getUsername(),
                    "-d",
                    POSTGRES.getDatabaseName(),
                    "--format=custom",
                    "--no-owner",
                    "--no-privileges",
                    "-f",
                    originContainerDumpPath);
            assertEquals(0, dumpResult.getExitCode(), dumpResult.getStderr());

            POSTGRES.copyFileFromContainer(originContainerDumpPath, hostDumpPath.toString());
        } finally {
            POSTGRES.execInContainer("rm", "-f", originContainerDumpPath);
        }

        byte[] dumpBytes = Files.readAllBytes(hostDumpPath);
        assertTrue(dumpBytes.length > 0);
        String sha256 =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dumpBytes));
        assertEquals(64, sha256.length());

        try (PostgreSQLContainer disposableTarget = new PostgreSQLContainer("postgres:17-alpine")) {
            disposableTarget.start();
            String targetDumpPath = "/tmp/tratocerto-restore.dump";
            disposableTarget.copyFileToContainer(MountableFile.forHostPath(hostDumpPath), targetDumpPath);

            ExecResult shaResult = disposableTarget.execInContainer("sha256sum", targetDumpPath);
            assertEquals(0, shaResult.getExitCode(), shaResult.getStderr());
            assertTrue(shaResult.getStdout().startsWith(sha256), "Digest SHA-256 divergiu dentro do container destino");

            ExecResult listResult = disposableTarget.execInContainer("pg_restore", "--list", targetDumpPath);
            assertEquals(0, listResult.getExitCode(), listResult.getStderr());
            assertTrue(listResult.getStdout().contains("stock_events"));
            assertTrue(listResult.getStdout().contains("lgpd_consent_events"));
            assertTrue(listResult.getStdout().contains("alert_acknowledgements"));
            assertTrue(listResult.getStdout().contains("flyway_schema_history"));

            ExecResult restoreResult = disposableTarget.execInContainer(
                    "env",
                    "PGPASSWORD=" + disposableTarget.getPassword(),
                    "pg_restore",
                    "-U",
                    disposableTarget.getUsername(),
                    "-d",
                    disposableTarget.getDatabaseName(),
                    "--exit-on-error",
                    "--single-transaction",
                    "--no-owner",
                    "--no-privileges",
                    targetDumpPath);
            assertEquals(0, restoreResult.getExitCode(), restoreResult.getStderr());

            Flyway.configure()
                    .dataSource(
                            disposableTarget.getJdbcUrl(),
                            disposableTarget.getUsername(),
                            disposableTarget.getPassword())
                    .locations("classpath:db/migration")
                    .load()
                    .validate();

            try (Connection conn = DriverManager.getConnection(
                    disposableTarget.getJdbcUrl(), disposableTarget.getUsername(), disposableTarget.getPassword())) {
                for (String table : ALL_TABLES) {
                    long restoredCount = querySingleLong(conn, "SELECT COUNT(*) FROM " + table);
                    assertEquals(
                            originCountsBefore.get(table),
                            restoredCount,
                            "Contagem divergente na tabela restaurada: " + table);
                }

                assertEquals(
                        3L, querySingleLong(conn, "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE"));
                assertEquals(
                        12L,
                        querySingleLong(
                                conn,
                                "SELECT COUNT(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid "
                                        + "WHERE NOT t.tgisinternal AND c.relname IN ("
                                        + "'stock_events','herd_events','consumption_metric_profiles',"
                                        + "'consumption_metric_brackets','lgpd_consent_events',"
                                        + "'alert_acknowledgements')"));

                assertRestoredSyntheticValues(conn);
                assertAppendOnlyTriggersStillRejectMutations(conn);
            }
        }

        // Ambiente de origem permanece intacto após o ensaio completo no banco descartável
        Map<String, Long> originCountsAfter = captureOriginTableCounts();
        assertEquals(originCountsBefore, originCountsAfter);
    }

    private void seedSyntheticDatasetOnce() {
        if (producerRepository.existsById("bkp-prod-1")) {
            return;
        }
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        Instant now = nov05.atTime(10, 0).atZone(BusinessTime.ZONE_ID).toInstant();
        PackagingUnit sack30 = PackagingUnit.sack(30);

        producerRepository.saveAndFlush(new ProducerEntity("bkp-prod-1", "Fazenda Ensaio Backup", now));
        appUserRepository.saveAndFlush(new AppUserEntity(
                "bkp-u-prod",
                "bkp-produtor",
                passwordEncoder.encode("senha-sintetica-prod"),
                UserRole.PRODUCER,
                "bkp-prod-1",
                true,
                now));
        appUserRepository.saveAndFlush(new AppUserEntity(
                "bkp-u-disabled",
                "bkp-produtor-inativo",
                passwordEncoder.encode("senha-sintetica-inativo"),
                UserRole.PRODUCER,
                "bkp-prod-1",
                false,
                now));
        appUserRepository.saveAndFlush(new AppUserEntity(
                "bkp-u-seller",
                "bkp-vendedor",
                passwordEncoder.encode("senha-sintetica-vendedor"),
                UserRole.SELLER,
                null,
                true,
                now));

        productRepository.saveAndFlush(new ProductEntity(
                "bkp-product", "Suplemento Ensaio", sack30.label(), sack30.type(), sack30.unitGrams(), now));
        stockAccountRepository.saveAndFlush(new StockAccountEntity(
                "bkp-sa-1", "bkp-prod-1", "bkp-product", "cocho-ensaio", 5, 2, 5, 1, 10, 1, now));

        ConsumptionMetricProfile metric =
                ReferenceConsumptionDefaults.fixedCorePerHead("bkp-prof-1", nov01, EventAuthor.SELLER, 1_500L);
        writeService.saveSellerMetricProfileVersion(metric, MetricScopeType.STORE_PRODUCT, "bkp-product", null);

        StockKey key = new StockKey("bkp-prod-1", "bkp-product", "cocho-ensaio");
        writeService.recordSellerStockEvent(
                "bkp-sa-1",
                new StockEvent.StockDelivered(
                        "bkp-ev-del", key, nov01, Mass.ofKilograms(600L), sack30, EventAuthor.SELLER));
        writeService.recordProducerStockEvent(
                "bkp-prod-1",
                "bkp-sa-1",
                new StockEvent.PhysicalInventoryCheck(
                        "bkp-ev-chk", key, nov05, Mass.ofKilograms(540L), EventAuthor.PRODUCER));
        writeService.recordHerdEvent(
                "bkp-prod-1",
                new HerdEvent.LotDeclared(
                        "bkp-he-1",
                        nov01,
                        "lote-ensaio",
                        key,
                        20,
                        Mass.ofKilograms(320L),
                        Mass.ofGrams(800L),
                        EventAuthor.PRODUCER));

        consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                "bkp-prod-1", LgpdConsentStatus.GRANTED, EventAuthor.PRODUCER, "Consentimento sintético", now));
        consentEventRepository.saveAndFlush(new LgpdConsentEventEntity(
                "bkp-prod-1",
                LgpdConsentStatus.REVOKED,
                EventAuthor.PRODUCER,
                "Revogação sintética posterior",
                now.plusSeconds(60)));
        alertAcknowledgementRepository.saveAndFlush(new AlertAcknowledgementEntity(
                "bkp-sa-1",
                UserRole.SELLER,
                "bkp-u-seller",
                InAppAlertCategory.REORDER_POINT_REACHED,
                "BKP-FP-01",
                nov05,
                "Ciência sintética de ensaio",
                now));
    }

    private Map<String, Long> captureOriginTableCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String table : ALL_TABLES) {
            Long value = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
            counts.put(table, value == null ? 0L : value);
        }
        return counts;
    }

    private static long querySingleLong(Connection conn, String sql) throws SQLException {
        try (Statement stmt = conn.createStatement();
                ResultSet rs = stmt.executeQuery(sql)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    private static void assertRestoredSyntheticValues(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT operational_label FROM producers WHERE id = ?")) {
            ps.setString(1, "bkp-prod-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("Fazenda Ensaio Backup", rs.getString(1));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT mass_grams FROM stock_events WHERE event_id = ?")) {
            ps.setString(1, "bkp-ev-chk");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(540_000L, rs.getLong(1));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT enabled FROM app_users WHERE id = ?")) {
            ps.setString(1, "bkp-u-disabled");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(false, rs.getBoolean(1));
            }
        }
        try (PreparedStatement ps =
                conn.prepareStatement("SELECT name, packaging_unit_grams FROM products WHERE id = ?")) {
            ps.setString(1, "bkp-product");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("Suplemento Ensaio", rs.getString(1));
                assertEquals(30_000L, rs.getLong(2));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT trough_id FROM stock_accounts WHERE id = ?")) {
            ps.setString(1, "bkp-sa-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("cocho-ensaio", rs.getString(1));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT head_count, daily_weight_gain_grams FROM herd_events WHERE event_id = ?")) {
            ps.setString(1, "bkp-he-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(20, rs.getInt(1));
                assertEquals(800L, rs.getLong(2));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT version, metric_source FROM consumption_metric_profiles WHERE profile_id = ?")) {
            ps.setString(1, "bkp-prof-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(1, rs.getInt(1));
                assertEquals("REFERENCE_DEFAULT_ACCEPTED", rs.getString(2));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM consumption_metric_brackets b "
                + "JOIN consumption_metric_profiles p ON p.id = b.metric_profile_row_id "
                + "WHERE p.profile_id = ?")) {
            ps.setString(1, "bkp-prof-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(1L, rs.getLong(1));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT status FROM lgpd_consent_events WHERE producer_id = ? ORDER BY id DESC")) {
            ps.setString(1, "bkp-prod-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("REVOKED", rs.getString(1));
                assertTrue(rs.next());
                assertEquals("GRANTED", rs.getString(1));
            }
        }
        try (PreparedStatement ps =
                conn.prepareStatement("SELECT note FROM alert_acknowledgements WHERE stock_account_id = ?")) {
            ps.setString(1, "bkp-sa-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("Ciência sintética de ensaio", rs.getString(1));
            }
        }
    }

    private static void assertAppendOnlyTriggersStillRejectMutations(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            assertAppendOnlyRejected(
                    () -> stmt.executeUpdate("UPDATE stock_events SET mass_grams = 1 WHERE event_id = 'bkp-ev-chk'"));
            assertAppendOnlyRejected(
                    () -> stmt.executeUpdate("DELETE FROM stock_events WHERE event_id = 'bkp-ev-chk'"));
            assertAppendOnlyRejected(() -> stmt.execute("TRUNCATE TABLE stock_events"));

            assertAppendOnlyRejected(
                    () -> stmt.executeUpdate("UPDATE herd_events SET head_count = 99 WHERE event_id = 'bkp-he-1'"));
            assertAppendOnlyRejected(() -> stmt.executeUpdate("DELETE FROM herd_events WHERE event_id = 'bkp-he-1'"));
            assertAppendOnlyRejected(() -> stmt.execute("TRUNCATE TABLE herd_events"));

            assertAppendOnlyRejected(() -> stmt.executeUpdate(
                    "UPDATE consumption_metric_profiles SET rule_description = 'x' WHERE profile_id = 'bkp-prof-1'"));
            assertAppendOnlyRejected(() ->
                    stmt.executeUpdate("DELETE FROM consumption_metric_profiles WHERE profile_id = 'bkp-prof-1'"));
            assertAppendOnlyRejected(() -> stmt.execute("TRUNCATE TABLE consumption_metric_profiles CASCADE"));

            assertAppendOnlyRejected(
                    () -> stmt.executeUpdate("UPDATE consumption_metric_brackets SET waters_min_value = 99"));
            assertAppendOnlyRejected(() -> stmt.executeUpdate("DELETE FROM consumption_metric_brackets"));
            assertAppendOnlyRejected(() -> stmt.execute("TRUNCATE TABLE consumption_metric_brackets"));

            assertAppendOnlyRejected(() -> stmt.executeUpdate(
                    "UPDATE lgpd_consent_events SET status = 'REVOKED' WHERE producer_id = 'bkp-prod-1'"));
            assertAppendOnlyRejected(
                    () -> stmt.executeUpdate("DELETE FROM lgpd_consent_events WHERE producer_id = 'bkp-prod-1'"));
            assertAppendOnlyRejected(() -> stmt.execute("TRUNCATE TABLE lgpd_consent_events"));

            assertAppendOnlyRejected(() -> stmt.executeUpdate(
                    "UPDATE alert_acknowledgements SET note = 'x' WHERE stock_account_id = 'bkp-sa-1'"));
            assertAppendOnlyRejected(
                    () -> stmt.executeUpdate("DELETE FROM alert_acknowledgements WHERE stock_account_id = 'bkp-sa-1'"));
            assertAppendOnlyRejected(() -> stmt.execute("TRUNCATE TABLE alert_acknowledgements"));
        }
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private static void assertAppendOnlyRejected(SqlAction action) {
        SQLException ex = assertThrows(SQLException.class, action::run);
        assertTrue(ex.getMessage() != null && ex.getMessage().contains("append-only"), ex.getMessage());
    }
}
