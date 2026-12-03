package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.ConsumptionMetricProfileRepository;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.service.StockProjectionApplicationService;
import com.tratocerto.app.service.StockProjectionView;
import com.tratocerto.app.service.StockWriteService;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.CheckReconciliationStatus;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.LiveWeightRate;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ProjectionResult;
import com.tratocerto.domain.ProjectionStatus;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import com.tratocerto.domain.ReorderAlertLevel;
import com.tratocerto.domain.ReorderPolicy;
import com.tratocerto.domain.SeasonCalendar;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import com.tratocerto.domain.StockProjectionEngine;
import com.tratocerto.domain.WeightBracketRule;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
class PersistenceRoundTripIntegrationTest extends AbstractPostgresIntegrationTest {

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
    private ProducerRepository producerRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockAccountRepository stockAccountRepository;

    @Autowired
    private HerdEventRepository herdEventRepository;

    @Autowired
    private ConsumptionMetricProfileRepository metricProfileRepository;

    @Autowired
    private StockWriteService writeService;

    @Autowired
    private StockProjectionApplicationService projectionService;

    @Test
    void persistsEventsVersionedMetricsTransfersChecksAndRejectsDuplicatesOrInvalidTimeline() {
        Instant now = AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);

        producerRepository.saveAndFlush(new ProducerEntity("rt-prod", "Fazenda Teste RoundTrip", now));

        PackagingUnit sack40 = PackagingUnit.sack(40);
        PackagingUnit sack30 = PackagingUnit.sack(30);
        productRepository.saveAndFlush(new ProductEntity(
                "rt-racao", "Racao Crescimento", sack40.label(), sack40.type(), sack40.unitGrams(), now));
        productRepository.saveAndFlush(
                new ProductEntity("rt-prot", "Proteico Aguas", sack30.label(), sack30.type(), sack30.unitGrams(), now));

        stockAccountRepository.saveAndFlush(
                new StockAccountEntity("rt-sa-racao", "rt-prod", "rt-racao", "cocho-1", 4, 2, 5, 1, 10, 1, now));
        stockAccountRepository.saveAndFlush(
                new StockAccountEntity("rt-sa-prot", "rt-prod", "rt-prot", "cocho-2", 5, 2, 5, 1, 10, 1, now));
        stockAccountRepository.saveAndFlush(
                new StockAccountEntity("rt-sa-inc", "rt-prod", "rt-racao", "cocho-inc", 3, 2, 5, 1, 10, 1, now));

        StockKey feedKey = new StockKey("rt-prod", "rt-racao", "cocho-1");
        StockKey protKey = new StockKey("rt-prod", "rt-prot", "cocho-2");
        StockKey incKey = new StockKey("rt-prod", "rt-racao", "cocho-inc");

        // Métricas versionadas: loja v1 -> loja v2 (imutável!) + sobrescrita no cliente v1 -> v2 + ad libitum
        ConsumptionMetricProfile storeV1 =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("rt-prof-racao", nov01, EventAuthor.SELLER);
        ConsumptionMetricProfile storeV2 = storeV1.customizeBySeller(
                nov01,
                EventAuthor.SELLER,
                "Regra loja ajustada por faixa de peso",
                Mass.ofGrams(800L),
                List.of(
                        new WeightBracketRule(
                                Mass.ZERO,
                                Mass.ofKilograms(220L),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L)),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L))),
                        WeightBracketRule.openEnded(
                                Mass.ofKilograms(220L),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(140L)),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(140L)))));
        ConsumptionMetricProfile clientOverride = new ConsumptionMetricProfile(
                "rt-prof-cli",
                1,
                nov05,
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "Sobrescrita cliente 2,0% PV",
                false,
                storeV2.matterBasis(),
                Mass.ofGrams(800L),
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(200L)),
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(200L)))));
        ConsumptionMetricProfile protAdLib =
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum("rt-prof-prot", nov01, EventAuthor.SELLER);

        writeService.saveSellerMetricProfileVersion(storeV1, MetricScopeType.STORE_PRODUCT, "rt-racao", null);
        writeService.saveSellerMetricProfileVersion(storeV2, MetricScopeType.STORE_PRODUCT, "rt-racao", null);
        writeService.saveSellerMetricProfileVersion(
                clientOverride, MetricScopeType.CLIENT_STOCK, "rt-racao", "rt-sa-racao");
        writeService.saveSellerMetricProfileVersion(protAdLib, MetricScopeType.STORE_PRODUCT, "rt-prot", null);

        // Guardas de integridade de métricas: MEASURED_CHECK em loja, troca de escopo e data retroativa rejeitados
        ConsumptionMetricProfile invalidMeasuredOnStore = new ConsumptionMetricProfile(
                "rt-prof-bad-store",
                1,
                nov05,
                EventAuthor.SELLER,
                MetricSource.MEASURED_CHECK,
                "Medição individual não pode vazar para loja",
                false,
                storeV2.matterBasis(),
                Mass.ofGrams(800L),
                storeV2.brackets());
        assertThrows(
                IllegalArgumentException.class,
                () -> writeService.saveSellerMetricProfileVersion(
                        invalidMeasuredOnStore, MetricScopeType.STORE_PRODUCT, "rt-racao", null));
        ConsumptionMetricProfile backwardsStoreV3 = storeV2.customizeBySeller(
                nov01.minusDays(1L),
                EventAuthor.SELLER,
                "Data retroativa inválida",
                Mass.ofGrams(800L),
                storeV2.brackets());
        assertThrows(
                IllegalArgumentException.class,
                () -> writeService.saveSellerMetricProfileVersion(
                        backwardsStoreV3, MetricScopeType.STORE_PRODUCT, "rt-racao", null));
        assertThrows(
                IllegalArgumentException.class,
                () -> writeService.saveSellerMetricProfileVersion(
                        storeV2.customizeBySeller(
                                nov05, EventAuthor.SELLER, "Troca de produto inválida", Mass.ZERO, storeV2.brackets()),
                        MetricScopeType.STORE_PRODUCT,
                        "rt-prot",
                        null));

        List<ConsumptionMetricProfileEntity> persistedStoreVersions =
                metricProfileRepository.findByProfileIdOrderByVersionAsc("rt-prof-racao");
        assertEquals(2, persistedStoreVersions.size());
        assertEquals(1, persistedStoreVersions.get(0).getVersion());
        assertEquals(2, persistedStoreVersions.get(1).getVersion());

        // Eventos de estoque: compra não soma, entrega em nov01, conferência física em nov05
        StockEvent feedPurchase = new StockEvent.PurchaseOrdered(
                "rt-se-1", feedKey, nov01, nov05, Mass.ofKilograms(500L), sack40, EventAuthor.SELLER);
        StockEvent feedDelivery = new StockEvent.StockDelivered(
                "rt-se-2", feedKey, nov01, Mass.ofKilograms(200L), sack40, EventAuthor.SELLER);
        StockEvent feedCheck = new StockEvent.PhysicalInventoryCheck(
                "rt-se-3", feedKey, nov05, Mass.ofKilograms(100L), EventAuthor.PRODUCER);
        StockEvent protDelivery = new StockEvent.StockDelivered(
                "rt-se-4", protKey, nov01, Mass.ofKilograms(150L), sack30, EventAuthor.SELLER);
        StockEvent incDelivery = new StockEvent.StockDelivered(
                "rt-se-5", incKey, nov01, Mass.ofKilograms(50L), sack40, EventAuthor.SELLER);
        StockEvent incCheck = new StockEvent.PhysicalInventoryCheck(
                "rt-se-6", incKey, nov05, Mass.ofKilograms(90L), EventAuthor.PRODUCER);

        writeService.recordSellerStockEvent("rt-sa-racao", feedPurchase);
        writeService.recordSellerStockEvent("rt-sa-racao", feedDelivery);
        writeService.recordProducerStockEvent("rt-prod", "rt-sa-racao", feedCheck);
        writeService.recordSellerStockEvent("rt-sa-prot", protDelivery);
        writeService.recordSellerStockEvent("rt-sa-inc", incDelivery);
        writeService.recordProducerStockEvent("rt-prod", "rt-sa-inc", incCheck);

        // Rejeição estrita de eventId duplicado mesmo com payload idêntico (Persistable sem merge silencioso)
        assertThrows(
                IllegalArgumentException.class, () -> writeService.recordSellerStockEvent("rt-sa-racao", feedDelivery));
        assertThrows(
                IllegalArgumentException.class,
                () -> writeService.recordProducerStockEvent("rt-prod", "rt-sa-racao", feedCheck));

        // Eventos de rebanho com transferência entre lotes sem dupla contagem
        List<HerdEvent> herdEvents = List.of(
                new HerdEvent.LotDeclared(
                        "rt-he-1",
                        nov01,
                        "lote-a",
                        feedKey,
                        10,
                        Mass.ofKilograms(200L),
                        Mass.ofGrams(800L),
                        EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "rt-he-2",
                        nov01,
                        "lote-b",
                        protKey,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER),
                new HerdEvent.AnimalsTransferred("rt-he-3", nov05, "lote-a", "lote-b", 4, EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "rt-he-4",
                        nov01,
                        "lote-inc",
                        incKey,
                        5,
                        Mass.ofKilograms(250L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER));
        for (HerdEvent herdEvent : herdEvents) {
            writeService.recordHerdEvent("rt-prod", herdEvent);
        }

        // Rejeição de eventId duplicado em herd_events e de evento inválido para a HerdTimeline sem corromper histórico
        assertThrows(IllegalArgumentException.class, () -> writeService.recordHerdEvent("rt-prod", herdEvents.get(0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> writeService.recordHerdEvent(
                        "rt-prod",
                        new HerdEvent.AnimalsRemoved(
                                "rt-he-bad-excess", nov05, "lote-a", 99, "erro digitação", EventAuthor.PRODUCER)));
        assertEquals(
                4,
                herdEventRepository
                        .findByProducerIdOrderByEffectiveDateAscEventIdAsc("rt-prod")
                        .size());

        StockProjectionView feedView = projectionService.projectForProducer("rt-prod", "rt-sa-racao");
        ProjectionResult expectedFeed = StockProjectionEngine.project(
                feedKey,
                AS_OF_DATE,
                sack40,
                List.of(feedPurchase, feedDelivery, feedCheck),
                herdEvents,
                List.of(storeV1, storeV2, clientOverride),
                SeasonCalendar.centralBrazilDefault(),
                new ReorderPolicy(4, 2),
                StockProjectionApplicationService.DEFAULT_HORIZON_DAYS);
        assertEquals(expectedFeed, feedView.result());
        assertEquals(6, feedView.result().basis().totalHeadCount());
        assertEquals(
                MetricSource.MEASURED_CHECK,
                feedView.result().basis().metricSource().orElseThrow());

        // Nova versão v2 de CLIENT_OVERRIDE em 06/11 (após conferência de 05/11) assume precedência preservando v1
        LocalDate nov06 = LocalDate.of(2026, 11, 6);
        ConsumptionMetricProfile clientOverrideV2 = clientOverride.overrideForClient(
                nov06,
                EventAuthor.SELLER,
                "Sobrescrita cliente v2 apos conferencia",
                Mass.ofGrams(800L),
                clientOverride.brackets());
        writeService.saveSellerMetricProfileVersion(
                clientOverrideV2, MetricScopeType.CLIENT_STOCK, "rt-racao", "rt-sa-racao");
        List<ConsumptionMetricProfileEntity> persistedClientVersions =
                metricProfileRepository.findByProfileIdOrderByVersionAsc("rt-prof-cli");
        assertEquals(2, persistedClientVersions.size());
        assertEquals(1, persistedClientVersions.get(0).getVersion());
        assertEquals(2, persistedClientVersions.get(1).getVersion());

        StockProjectionView feedViewAfterClientV2 = projectionService.projectForProducer("rt-prod", "rt-sa-racao");
        ProjectionResult expectedFeedAfterClientV2 = StockProjectionEngine.project(
                feedKey,
                AS_OF_DATE,
                sack40,
                List.of(feedPurchase, feedDelivery, feedCheck),
                herdEvents,
                List.of(storeV1, storeV2, clientOverride, clientOverrideV2),
                SeasonCalendar.centralBrazilDefault(),
                new ReorderPolicy(4, 2),
                StockProjectionApplicationService.DEFAULT_HORIZON_DAYS);
        assertEquals(expectedFeedAfterClientV2, feedViewAfterClientV2.result());
        assertEquals(
                MetricSource.CLIENT_OVERRIDE,
                feedViewAfterClientV2.result().basis().metricSource().orElseThrow());
        assertEquals(2, feedViewAfterClientV2.result().basis().metricVersion().orElseThrow());

        StockProjectionView protView = projectionService.projectForProducer("rt-prod", "rt-sa-prot");
        ProjectionResult expectedProt = StockProjectionEngine.project(
                protKey,
                AS_OF_DATE,
                sack30,
                List.of(protDelivery),
                herdEvents,
                List.of(protAdLib),
                SeasonCalendar.centralBrazilDefault(),
                new ReorderPolicy(5, 2),
                StockProjectionApplicationService.DEFAULT_HORIZON_DAYS);
        assertEquals(expectedProt, protView.result());
        assertTrue(protView.result().adLibitum());
        assertEquals(14, protView.result().basis().totalHeadCount());
        assertTrue(protView.result().maxDaysRemaining().isPresent());

        // Conferência física acima do estoque disponível gera inconsistência visível (nunca clamp silencioso)
        StockProjectionView inconsistentView = projectionService.projectForProducer("rt-prod", "rt-sa-inc");
        assertEquals(
                ProjectionStatus.UNRESOLVED_INCONSISTENCY,
                inconsistentView.result().status());
        assertEquals(
                ReorderAlertLevel.ATTENTION_REQUIRED, inconsistentView.result().alertLevel());
        assertEquals(
                CheckReconciliationStatus.INCONSISTENT_STOCK_INCREASE,
                inconsistentView
                        .result()
                        .basis()
                        .lastReconciliation()
                        .orElseThrow()
                        .status());
    }
}
