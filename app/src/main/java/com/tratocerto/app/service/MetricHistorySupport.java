package com.tratocerto.app.service;

import com.tratocerto.app.persistence.ConsumptionMetricBracketEntity;
import com.tratocerto.app.persistence.ConsumptionMetricBracketRepository;
import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.domain.ConsumptionMetricProfile;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Utilitário compartilhado de hidratação de perfis versionados e conversão para histórico auditável SSR. */
final class MetricHistorySupport {

    private MetricHistorySupport() {}

    static List<ConsumptionMetricProfile> hydrateProfiles(
            List<ConsumptionMetricProfileEntity> entities, ConsumptionMetricBracketRepository bracketRepository) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ConsumptionMetricBracketEntity>> byRowId = groupBracketsByRowId(entities, bracketRepository);
        return entities.stream()
                .map(entity -> DomainPersistenceMapper.toMetricProfile(
                        entity, byRowId.getOrDefault(entity.getId(), List.of())))
                .toList();
    }

    static Map<Long, List<ConsumptionMetricBracketEntity>> groupBracketsByRowId(
            List<ConsumptionMetricProfileEntity> entities, ConsumptionMetricBracketRepository bracketRepository) {
        if (entities.isEmpty()) {
            return Map.of();
        }
        List<Long> rowIds =
                entities.stream().map(ConsumptionMetricProfileEntity::getId).toList();
        List<ConsumptionMetricBracketEntity> brackets =
                bracketRepository.findByMetricProfileRowIdInOrderByMetricProfileRowIdAscBracketOrderAsc(rowIds);
        Map<Long, List<ConsumptionMetricBracketEntity>> byRowId = new HashMap<>(entities.size());
        for (ConsumptionMetricBracketEntity bracket : brackets) {
            byRowId.computeIfAbsent(bracket.getMetricProfileRowId(), ignored -> new ArrayList<>())
                    .add(bracket);
        }
        return byRowId;
    }

    static List<SellerMetricHistoryItem> toHistoryItems(
            List<ConsumptionMetricProfileEntity> entities, List<ConsumptionMetricProfile> profiles, LocalDate today) {
        List<SellerMetricHistoryItem> items = new ArrayList<>(profiles.size());
        for (int i = 0; i < profiles.size(); i++) {
            ConsumptionMetricProfileEntity entity = entities.get(i);
            ConsumptionMetricProfile profile = profiles.get(i);
            List<String> bracketSummaries = profile.brackets().stream()
                    .map(DecimalInputParser::formatBracketSummaryPtBr)
                    .toList();
            items.add(new SellerMetricHistoryItem(
                    profile.profileId(),
                    profile.version(),
                    entity.getScopeType(),
                    profile.effectiveDate(),
                    profile.effectiveDate().isAfter(today),
                    profile.source(),
                    profile.source().labelPtBr(),
                    profile.author().labelPtBr(),
                    profile.matterBasis().labelPtBr(),
                    profile.adLibitum(),
                    DecimalInputParser.formatGramsAsKgPtBr(
                                    profile.defaultDailyWeightGain().grams())
                            + " kg/dia",
                    profile.ruleDescription(),
                    bracketSummaries));
        }
        return items;
    }
}
