package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reprodutor determinístico da linha do tempo append-only de eventos de rebanho (§2.6 e §7 do AGENTS.md).
 *
 * <p>Garante crescimento diário pelo GMD entre eventos, média ponderada de peso em entradas, ordenação
 * determinística na mesma data, rejeição de {@code eventId} duplicado e transferência atômica entre lotes sem dupla
 * contagem.
 */
public final class HerdTimeline {

    private static final Comparator<HerdEvent> CHRONOLOGICAL_ORDER = Comparator.comparing(HerdEvent::effectiveDate)
            .thenComparingInt(HerdTimeline::sameDayPriority)
            .thenComparing(HerdEvent::eventId);

    private HerdTimeline() {}

    /**
     * Reconstrói o mapa de lotes ativos ({@code headCount > 0}) na data {@code asOfDate}.
     *
     * @param asOfDate data de corte inclusiva
     * @param events lista de eventos append-only
     * @return mapa imutável {@code lotId -> LotState} apenas com lotes ativos na data
     */
    public static Map<String, LotState> stateOn(LocalDate asOfDate, List<HerdEvent> events) {
        LocalDate validDate = Preconditions.requireNonNull(asOfDate, "asOfDate");
        List<HerdEvent> validEvents = Preconditions.requireNonNull(events, "events");

        Set<String> seenEventIds = new HashSet<>();
        for (HerdEvent event : validEvents) {
            Preconditions.requireNonNull(event, "event");
            if (!seenEventIds.add(event.eventId())) {
                throw new IllegalArgumentException("duplicate herd eventId: " + event.eventId());
            }
        }

        List<HerdEvent> ordered = validEvents.stream()
                .filter(event -> !event.effectiveDate().isAfter(validDate))
                .sorted(CHRONOLOGICAL_ORDER)
                .toList();

        Map<String, LotState> lots = new LinkedHashMap<>();
        for (HerdEvent event : ordered) {
            applyEvent(lots, event);
        }
        return Map.copyOf(lots);
    }

    /**
     * Lista os lotes ativos vinculados ao {@link StockKey} informado na data especificada.
     *
     * @param stockKey chave do estoque/cocho
     * @param asOfDate data de consulta
     * @param events eventos de rebanho
     * @return lista imutável de lotes ativos associados ao estoque
     */
    public static List<LotState> activeLotsForStockOn(StockKey stockKey, LocalDate asOfDate, List<HerdEvent> events) {
        StockKey validKey = Preconditions.requireNonNull(stockKey, "stockKey");
        return stateOn(asOfDate, events).values().stream()
                .filter(lot -> lot.stockKey().equals(validKey))
                .toList();
    }

    private static int sameDayPriority(HerdEvent event) {
        return switch (event) {
            case HerdEvent.LotDeclared ignored -> 0;
            case HerdEvent.LotWeightUpdated ignored -> 1;
            case HerdEvent.LotStockChanged ignored -> 2;
            case HerdEvent.AnimalsAdded ignored -> 3;
            case HerdEvent.AnimalsTransferred ignored -> 4;
            case HerdEvent.AnimalsRemoved ignored -> 5;
        };
    }

    private static void applyEvent(Map<String, LotState> lots, HerdEvent event) {
        switch (event) {
            case HerdEvent.LotDeclared declared -> applyDeclared(lots, declared);
            case HerdEvent.AnimalsAdded added -> applyAdded(lots, added);
            case HerdEvent.AnimalsRemoved removed -> applyRemoved(lots, removed);
            case HerdEvent.AnimalsTransferred transferred -> applyTransferred(lots, transferred);
            case HerdEvent.LotStockChanged stockChanged -> applyStockChanged(lots, stockChanged);
            case HerdEvent.LotWeightUpdated weightUpdated -> applyWeightUpdated(lots, weightUpdated);
        }
    }

    private static void applyDeclared(Map<String, LotState> lots, HerdEvent.LotDeclared event) {
        if (lots.containsKey(event.lotId())) {
            throw new IllegalArgumentException("lotId already active: " + event.lotId());
        }
        lots.put(
                event.lotId(),
                new LotState(
                        event.lotId(),
                        event.stockKey(),
                        event.headCount(),
                        event.averageWeight(),
                        event.dailyWeightGain(),
                        event.effectiveDate()));
    }

    private static void applyAdded(Map<String, LotState> lots, HerdEvent.AnimalsAdded event) {
        LotState existing = requireActiveLot(lots, event.lotId());
        Mass grownWeight = existing.weightOn(event.effectiveDate());
        int newHeadCount = Math.addExact(existing.headCount(), event.addedHeads());
        Mass newAvgWeight =
                weightedAverage(grownWeight, existing.headCount(), event.averageWeightOfAdded(), event.addedHeads());
        lots.put(
                existing.lotId(),
                new LotState(
                        existing.lotId(),
                        existing.stockKey(),
                        newHeadCount,
                        newAvgWeight,
                        existing.dailyWeightGain(),
                        event.effectiveDate()));
    }

    private static void applyRemoved(Map<String, LotState> lots, HerdEvent.AnimalsRemoved event) {
        LotState existing = requireActiveLot(lots, event.lotId());
        if (event.removedHeads() > existing.headCount()) {
            throw new IllegalArgumentException("cannot remove more animals than present in lot " + event.lotId());
        }
        int remaining = existing.headCount() - event.removedHeads();
        if (remaining == 0) {
            lots.remove(existing.lotId());
            return;
        }
        Mass grownWeight = existing.weightOn(event.effectiveDate());
        lots.put(
                existing.lotId(),
                new LotState(
                        existing.lotId(),
                        existing.stockKey(),
                        remaining,
                        grownWeight,
                        existing.dailyWeightGain(),
                        event.effectiveDate()));
    }

    private static void applyTransferred(Map<String, LotState> lots, HerdEvent.AnimalsTransferred event) {
        LotState fromLot = requireActiveLot(lots, event.fromLotId());
        LotState toLot = requireActiveLot(lots, event.toLotId());
        if (event.transferredHeads() > fromLot.headCount()) {
            throw new IllegalArgumentException("cannot transfer more animals than present in lot " + event.fromLotId());
        }
        Mass carriedWeight = fromLot.weightOn(event.effectiveDate());
        Mass toGrownWeight = toLot.weightOn(event.effectiveDate());

        int fromRemaining = fromLot.headCount() - event.transferredHeads();
        int toNewHeads = Math.addExact(toLot.headCount(), event.transferredHeads());
        Mass toNewWeight = weightedAverage(toGrownWeight, toLot.headCount(), carriedWeight, event.transferredHeads());

        if (fromRemaining == 0) {
            lots.remove(fromLot.lotId());
        } else {
            lots.put(
                    fromLot.lotId(),
                    new LotState(
                            fromLot.lotId(),
                            fromLot.stockKey(),
                            fromRemaining,
                            carriedWeight,
                            fromLot.dailyWeightGain(),
                            event.effectiveDate()));
        }
        lots.put(
                toLot.lotId(),
                new LotState(
                        toLot.lotId(),
                        toLot.stockKey(),
                        toNewHeads,
                        toNewWeight,
                        toLot.dailyWeightGain(),
                        event.effectiveDate()));
    }

    private static void applyStockChanged(Map<String, LotState> lots, HerdEvent.LotStockChanged event) {
        LotState existing = requireActiveLot(lots, event.lotId());
        Mass grownWeight = existing.weightOn(event.effectiveDate());
        lots.put(
                existing.lotId(),
                new LotState(
                        existing.lotId(),
                        event.newStockKey(),
                        existing.headCount(),
                        grownWeight,
                        existing.dailyWeightGain(),
                        event.effectiveDate()));
    }

    private static void applyWeightUpdated(Map<String, LotState> lots, HerdEvent.LotWeightUpdated event) {
        LotState existing = requireActiveLot(lots, event.lotId());
        lots.put(
                existing.lotId(),
                new LotState(
                        existing.lotId(),
                        existing.stockKey(),
                        existing.headCount(),
                        event.newAverageWeight(),
                        event.newDailyWeightGain(),
                        event.effectiveDate()));
    }

    private static LotState requireActiveLot(Map<String, LotState> lots, String lotId) {
        LotState lot = lots.get(lotId);
        if (lot == null) {
            throw new IllegalArgumentException("unknown or inactive lotId: " + lotId);
        }
        return lot;
    }

    private static Mass weightedAverage(Mass leftWeight, int leftHeads, Mass rightWeight, int rightHeads) {
        long totalHeads = Math.addExact((long) leftHeads, (long) rightHeads);
        long totalMass = Math.addExact(
                leftWeight.times(leftHeads).grams(),
                rightWeight.times(rightHeads).grams());
        long roundedGrams = Math.addExact(totalMass, totalHeads / 2L) / totalHeads;
        return Mass.ofGrams(roundedGrams);
    }
}
