package com.tratocerto.app.persistence;

import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.LiveWeightRate;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ReorderPolicy;
import com.tratocerto.domain.SeasonCalendar;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import com.tratocerto.domain.WeightBracketRule;
import java.time.Instant;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Mapeador sem estado entre entidades JPA e objetos imutáveis do {@code domain}. */
public final class DomainPersistenceMapper {

    private DomainPersistenceMapper() {}

    /** Converte um produto persistido em sua unidade comercial de embalagem. */
    public static PackagingUnit toPackagingUnit(ProductEntity product) {
        Objects.requireNonNull(product, "product");
        return new PackagingUnit(
                product.getPackagingLabel(), product.getPackagingType(), product.getPackagingUnitGrams());
    }

    /** Converte uma conta de estoque persistida em {@link StockKey}. */
    public static StockKey toStockKey(StockAccountEntity account) {
        Objects.requireNonNull(account, "account");
        return new StockKey(account.getProducerId(), account.getProductId(), account.getTroughId());
    }

    /** Converte uma conta de estoque persistida em {@link ReorderPolicy}. */
    public static ReorderPolicy toReorderPolicy(StockAccountEntity account) {
        Objects.requireNonNull(account, "account");
        return new ReorderPolicy(account.getDeliveryLeadTimeDays(), account.getSafetyBufferDays());
    }

    /** Converte uma conta de estoque persistida em {@link SeasonCalendar}. */
    public static SeasonCalendar toSeasonCalendar(StockAccountEntity account) {
        Objects.requireNonNull(account, "account");
        return new SeasonCalendar(
                MonthDay.of(account.getDrySeasonStartMonth(), account.getDrySeasonStartDay()),
                MonthDay.of(account.getWatersSeasonStartMonth(), account.getWatersSeasonStartDay()));
    }

    /** Converte um registro append-only de estoque no evento de domínio correspondente. */
    public static StockEvent toStockEvent(StockEventEntity entity, StockKey stockKey) {
        Objects.requireNonNull(entity, "entity");
        Objects.requireNonNull(stockKey, "stockKey");
        return switch (entity.getEventType()) {
            case PURCHASE_ORDERED ->
                new StockEvent.PurchaseOrdered(
                        entity.getEventId(),
                        stockKey,
                        entity.getEventDate(),
                        entity.getExpectedDeliveryDate(),
                        Mass.ofGrams(entity.getMassGrams()),
                        requireEventPackaging(entity),
                        entity.getAuthor());
            case STOCK_DELIVERED ->
                new StockEvent.StockDelivered(
                        entity.getEventId(),
                        stockKey,
                        entity.getEventDate(),
                        Mass.ofGrams(entity.getMassGrams()),
                        requireEventPackaging(entity),
                        entity.getAuthor());
            case PHYSICAL_INVENTORY_CHECK ->
                new StockEvent.PhysicalInventoryCheck(
                        entity.getEventId(),
                        stockKey,
                        entity.getEventDate(),
                        Mass.ofGrams(entity.getMassGrams()),
                        entity.getAuthor());
        };
    }

    /** Converte um evento de estoque do domínio em entidade append-only. */
    public static StockEventEntity toStockEventEntity(String stockAccountId, StockEvent event, Instant recordedAt) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(recordedAt, "recordedAt");
        return switch (event) {
            case StockEvent.PurchaseOrdered ordered ->
                new StockEventEntity(
                        ordered.eventId(),
                        stockAccountId,
                        StockEventType.PURCHASE_ORDERED,
                        ordered.eventDate(),
                        ordered.expectedDeliveryDate(),
                        ordered.orderedMass().grams(),
                        ordered.packagingUnit().label(),
                        ordered.packagingUnit().type(),
                        ordered.packagingUnit().unitGrams(),
                        ordered.author(),
                        recordedAt);
            case StockEvent.StockDelivered delivered ->
                new StockEventEntity(
                        delivered.eventId(),
                        stockAccountId,
                        StockEventType.STOCK_DELIVERED,
                        delivered.eventDate(),
                        null,
                        delivered.deliveredMass().grams(),
                        delivered.packagingUnit().label(),
                        delivered.packagingUnit().type(),
                        delivered.packagingUnit().unitGrams(),
                        delivered.author(),
                        recordedAt);
            case StockEvent.PhysicalInventoryCheck check ->
                new StockEventEntity(
                        check.eventId(),
                        stockAccountId,
                        StockEventType.PHYSICAL_INVENTORY_CHECK,
                        check.eventDate(),
                        null,
                        check.countedMass().grams(),
                        null,
                        null,
                        null,
                        check.author(),
                        recordedAt);
        };
    }

    /** Converte um registro append-only de rebanho no evento de domínio correspondente. */
    public static HerdEvent toHerdEvent(HerdEventEntity entity, Map<String, StockKey> stockKeysByAccountId) {
        Objects.requireNonNull(entity, "entity");
        Objects.requireNonNull(stockKeysByAccountId, "stockKeysByAccountId");
        return switch (entity.getEventType()) {
            case LOT_DECLARED ->
                new HerdEvent.LotDeclared(
                        entity.getEventId(),
                        entity.getEffectiveDate(),
                        entity.getLotId(),
                        requireStockKey(entity.getStockAccountId(), stockKeysByAccountId),
                        requireInt(entity.getHeadCount(), "headCount"),
                        Mass.ofGrams(requireLong(entity.getAverageWeightGrams(), "averageWeightGrams")),
                        Mass.ofGrams(requireLong(entity.getDailyWeightGainGrams(), "dailyWeightGainGrams")),
                        entity.getAuthor());
            case ANIMALS_ADDED ->
                new HerdEvent.AnimalsAdded(
                        entity.getEventId(),
                        entity.getEffectiveDate(),
                        entity.getLotId(),
                        requireInt(entity.getHeadCount(), "headCount"),
                        Mass.ofGrams(requireLong(entity.getAverageWeightGrams(), "averageWeightGrams")),
                        entity.getAuthor());
            case ANIMALS_REMOVED ->
                new HerdEvent.AnimalsRemoved(
                        entity.getEventId(),
                        entity.getEffectiveDate(),
                        entity.getLotId(),
                        requireInt(entity.getHeadCount(), "headCount"),
                        entity.getReason(),
                        entity.getAuthor());
            case ANIMALS_TRANSFERRED ->
                new HerdEvent.AnimalsTransferred(
                        entity.getEventId(),
                        entity.getEffectiveDate(),
                        entity.getLotId(),
                        entity.getTargetLotId(),
                        requireInt(entity.getHeadCount(), "headCount"),
                        entity.getAuthor());
            case LOT_STOCK_CHANGED ->
                new HerdEvent.LotStockChanged(
                        entity.getEventId(),
                        entity.getEffectiveDate(),
                        entity.getLotId(),
                        requireStockKey(entity.getStockAccountId(), stockKeysByAccountId),
                        entity.getAuthor());
            case LOT_WEIGHT_UPDATED ->
                new HerdEvent.LotWeightUpdated(
                        entity.getEventId(),
                        entity.getEffectiveDate(),
                        entity.getLotId(),
                        Mass.ofGrams(requireLong(entity.getAverageWeightGrams(), "averageWeightGrams")),
                        Mass.ofGrams(requireLong(entity.getDailyWeightGainGrams(), "dailyWeightGainGrams")),
                        entity.getAuthor());
        };
    }

    /** Converte um evento de rebanho do domínio em entidade append-only vinculada ao produtor. */
    public static HerdEventEntity toHerdEventEntity(
            String producerId, HerdEvent event, Map<StockKey, String> accountIdsByKey, Instant recordedAt) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(accountIdsByKey, "accountIdsByKey");
        Objects.requireNonNull(recordedAt, "recordedAt");
        return switch (event) {
            case HerdEvent.LotDeclared declared -> {
                if (!declared.stockKey().clientId().equals(producerId)) {
                    throw new IllegalArgumentException("StockKey clientId does not match producerId");
                }
                String accountId = requireAccountId(declared.stockKey(), accountIdsByKey);
                yield new HerdEventEntity(
                        declared.eventId(),
                        producerId,
                        HerdEventType.LOT_DECLARED,
                        declared.effectiveDate(),
                        declared.lotId(),
                        null,
                        accountId,
                        declared.headCount(),
                        declared.averageWeight().grams(),
                        declared.dailyWeightGain().grams(),
                        null,
                        declared.author(),
                        recordedAt);
            }
            case HerdEvent.AnimalsAdded added ->
                new HerdEventEntity(
                        added.eventId(),
                        producerId,
                        HerdEventType.ANIMALS_ADDED,
                        added.effectiveDate(),
                        added.lotId(),
                        null,
                        null,
                        added.addedHeads(),
                        added.averageWeightOfAdded().grams(),
                        null,
                        null,
                        added.author(),
                        recordedAt);
            case HerdEvent.AnimalsRemoved removed ->
                new HerdEventEntity(
                        removed.eventId(),
                        producerId,
                        HerdEventType.ANIMALS_REMOVED,
                        removed.effectiveDate(),
                        removed.lotId(),
                        null,
                        null,
                        removed.removedHeads(),
                        null,
                        null,
                        removed.reason(),
                        removed.author(),
                        recordedAt);
            case HerdEvent.AnimalsTransferred transferred ->
                new HerdEventEntity(
                        transferred.eventId(),
                        producerId,
                        HerdEventType.ANIMALS_TRANSFERRED,
                        transferred.effectiveDate(),
                        transferred.fromLotId(),
                        transferred.toLotId(),
                        null,
                        transferred.transferredHeads(),
                        null,
                        null,
                        null,
                        transferred.author(),
                        recordedAt);
            case HerdEvent.LotStockChanged changed -> {
                if (!changed.newStockKey().clientId().equals(producerId)) {
                    throw new IllegalArgumentException("StockKey clientId does not match producerId");
                }
                String accountId = requireAccountId(changed.newStockKey(), accountIdsByKey);
                yield new HerdEventEntity(
                        changed.eventId(),
                        producerId,
                        HerdEventType.LOT_STOCK_CHANGED,
                        changed.effectiveDate(),
                        changed.lotId(),
                        null,
                        accountId,
                        null,
                        null,
                        null,
                        null,
                        changed.author(),
                        recordedAt);
            }
            case HerdEvent.LotWeightUpdated updated ->
                new HerdEventEntity(
                        updated.eventId(),
                        producerId,
                        HerdEventType.LOT_WEIGHT_UPDATED,
                        updated.effectiveDate(),
                        updated.lotId(),
                        null,
                        null,
                        null,
                        updated.newAverageWeight().grams(),
                        updated.newDailyWeightGain().grams(),
                        null,
                        updated.author(),
                        recordedAt);
        };
    }

    /** Reconstrói um {@link ConsumptionMetricProfile} completo a partir de sua versão e faixas persistidas. */
    public static ConsumptionMetricProfile toMetricProfile(
            ConsumptionMetricProfileEntity profileEntity, List<ConsumptionMetricBracketEntity> bracketEntities) {
        Objects.requireNonNull(profileEntity, "profileEntity");
        Objects.requireNonNull(bracketEntities, "bracketEntities");
        List<WeightBracketRule> brackets = new ArrayList<>(bracketEntities.size());
        for (ConsumptionMetricBracketEntity bracket : bracketEntities) {
            Optional<Mass> maxExclusive = bracket.getMaxWeightExclusiveGrams() == null
                    ? Optional.empty()
                    : Optional.of(Mass.ofGrams(bracket.getMaxWeightExclusiveGrams()));
            IntakeFormula watersFormula = toIntakeFormula(
                    bracket.getWatersFormulaType(), bracket.getWatersMinValue(), bracket.getWatersMaxValue());
            IntakeFormula dryFormula =
                    toIntakeFormula(bracket.getDryFormulaType(), bracket.getDryMinValue(), bracket.getDryMaxValue());
            brackets.add(new WeightBracketRule(
                    Mass.ofGrams(bracket.getMinWeightGrams()), maxExclusive, watersFormula, dryFormula));
        }
        return new ConsumptionMetricProfile(
                profileEntity.getProfileId(),
                profileEntity.getVersion(),
                profileEntity.getEffectiveDate(),
                profileEntity.getAuthor(),
                profileEntity.getMetricSource(),
                profileEntity.getRuleDescription(),
                profileEntity.isAdLibitum(),
                profileEntity.getMatterBasis(),
                Mass.ofGrams(profileEntity.getDefaultDailyWeightGainGrams()),
                brackets);
    }

    /** Converte um perfil de domínio em entidade cabeçalho versionada. */
    public static ConsumptionMetricProfileEntity toMetricProfileEntity(
            ConsumptionMetricProfile profile,
            MetricScopeType scopeType,
            String productId,
            String stockAccountId,
            Instant recordedAt) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(scopeType, "scopeType");
        Objects.requireNonNull(productId, "productId");
        Objects.requireNonNull(recordedAt, "recordedAt");
        return new ConsumptionMetricProfileEntity(
                profile.profileId(),
                profile.version(),
                scopeType,
                productId,
                stockAccountId,
                profile.effectiveDate(),
                profile.author(),
                profile.source(),
                profile.ruleDescription(),
                profile.adLibitum(),
                profile.matterBasis(),
                profile.defaultDailyWeightGain().grams(),
                recordedAt);
    }

    /** Converte as faixas do perfil de domínio em entidades append-only vinculadas ao ID gerado do cabeçalho. */
    public static List<ConsumptionMetricBracketEntity> toMetricBracketEntities(
            long metricProfileRowId, ConsumptionMetricProfile profile) {
        Objects.requireNonNull(profile, "profile");
        List<WeightBracketRule> rules = profile.brackets();
        List<ConsumptionMetricBracketEntity> entities = new ArrayList<>(rules.size());
        for (int index = 0; index < rules.size(); index++) {
            WeightBracketRule rule = rules.get(index);
            EncodedFormula waters = encodeFormula(rule.watersFormula());
            EncodedFormula dry = encodeFormula(rule.dryFormula());
            entities.add(new ConsumptionMetricBracketEntity(
                    metricProfileRowId,
                    index,
                    rule.minWeightInclusive().grams(),
                    rule.maxWeightExclusive().map(Mass::grams).orElse(null),
                    waters.type(),
                    waters.minValue(),
                    waters.maxValue(),
                    dry.type(),
                    dry.minValue(),
                    dry.maxValue()));
        }
        return entities;
    }

    private static PackagingUnit requireEventPackaging(StockEventEntity entity) {
        if (entity.getPackagingLabel() == null
                || entity.getPackagingType() == null
                || entity.getPackagingUnitGrams() == null) {
            throw new IllegalStateException("Incomplete packaging metadata on stock_event " + entity.getEventId());
        }
        return new PackagingUnit(entity.getPackagingLabel(), entity.getPackagingType(), entity.getPackagingUnitGrams());
    }

    private static StockKey requireStockKey(String stockAccountId, Map<String, StockKey> stockKeysByAccountId) {
        if (stockAccountId == null) {
            throw new IllegalStateException("Expected non-null stockAccountId");
        }
        StockKey key = stockKeysByAccountId.get(stockAccountId);
        if (key == null) {
            throw new IllegalStateException("Missing StockKey mapping for stockAccountId " + stockAccountId);
        }
        return key;
    }

    private static String requireAccountId(StockKey stockKey, Map<StockKey, String> accountIdsByKey) {
        String accountId = accountIdsByKey.get(stockKey);
        if (accountId == null) {
            throw new IllegalArgumentException("Unknown stock account for key " + stockKey);
        }
        return accountId;
    }

    private static int requireInt(Integer value, String field) {
        if (value == null) {
            throw new IllegalStateException("Missing required integer column " + field);
        }
        return value;
    }

    private static long requireLong(Long value, String field) {
        if (value == null) {
            throw new IllegalStateException("Missing required bigint column " + field);
        }
        return value;
    }

    private static IntakeFormula toIntakeFormula(FormulaType type, long minValue, long maxValue) {
        return switch (type) {
            case PROPORTIONAL_TO_WEIGHT ->
                new IntakeFormula.ProportionalToWeight(
                        LiveWeightRate.ofMgPerKg(minValue), LiveWeightRate.ofMgPerKg(maxValue));
            case FIXED_PER_HEAD -> new IntakeFormula.FixedPerHead(Mass.ofGrams(minValue), Mass.ofGrams(maxValue));
        };
    }

    private static EncodedFormula encodeFormula(IntakeFormula formula) {
        return switch (formula) {
            case IntakeFormula.ProportionalToWeight prop ->
                new EncodedFormula(
                        FormulaType.PROPORTIONAL_TO_WEIGHT,
                        prop.minRate().mgPerKgPerDay(),
                        prop.maxRate().mgPerKgPerDay());
            case IntakeFormula.FixedPerHead fixed ->
                new EncodedFormula(
                        FormulaType.FIXED_PER_HEAD,
                        fixed.minMass().grams(),
                        fixed.maxMass().grams());
        };
    }

    private record EncodedFormula(FormulaType type, long minValue, long maxValue) {}
}
