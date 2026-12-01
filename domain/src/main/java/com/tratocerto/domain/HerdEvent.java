package com.tratocerto.domain;

import java.time.LocalDate;

/** Eventos append-only de declaração, movimentação e correção de rebanho por lote (§2.6 e §4). */
public sealed interface HerdEvent
        permits HerdEvent.LotDeclared,
                HerdEvent.AnimalsAdded,
                HerdEvent.AnimalsRemoved,
                HerdEvent.AnimalsTransferred,
                HerdEvent.LotStockChanged,
                HerdEvent.LotWeightUpdated {

    /** Identificador único do evento. */
    String eventId();

    /** Data civil efetiva do evento. */
    LocalDate effectiveDate();

    /** Autor do registro ({@link EventAuthor#SELLER} ou {@link EventAuthor#PRODUCER}). */
    EventAuthor author();

    /**
     * Declaração inicial (ou reativação após zerar) de um lote associado a um {@link StockKey}.
     */
    record LotDeclared(
            String eventId,
            LocalDate effectiveDate,
            String lotId,
            StockKey stockKey,
            int headCount,
            Mass averageWeight,
            Mass dailyWeightGain,
            EventAuthor author)
            implements HerdEvent {

        /** Valida parâmetros da declaração do lote. */
        public LotDeclared {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(effectiveDate, "effectiveDate");
            Preconditions.requireNonBlank(lotId, "lotId");
            Preconditions.requireNonNull(stockKey, "stockKey");
            Preconditions.requirePositive(headCount, "headCount");
            Preconditions.requireNonNull(averageWeight, "averageWeight");
            Preconditions.requirePositive(averageWeight.grams(), "averageWeight");
            Preconditions.requireNonNull(dailyWeightGain, "dailyWeightGain");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /** Entrada de novos animais em lote existente, recalculando o peso médio ponderado na data. */
    record AnimalsAdded(
            String eventId,
            LocalDate effectiveDate,
            String lotId,
            int addedHeads,
            Mass averageWeightOfAdded,
            EventAuthor author)
            implements HerdEvent {

        /** Valida parâmetros de entrada de animais. */
        public AnimalsAdded {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(effectiveDate, "effectiveDate");
            Preconditions.requireNonBlank(lotId, "lotId");
            Preconditions.requirePositive(addedHeads, "addedHeads");
            Preconditions.requireNonNull(averageWeightOfAdded, "averageWeightOfAdded");
            Preconditions.requirePositive(averageWeightOfAdded.grams(), "averageWeightOfAdded");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /** Saída de animais de um lote (venda, abate ou morte). */
    record AnimalsRemoved(
            String eventId, LocalDate effectiveDate, String lotId, int removedHeads, String reason, EventAuthor author)
            implements HerdEvent {

        /** Valida parâmetros de saída de animais. */
        public AnimalsRemoved {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(effectiveDate, "effectiveDate");
            Preconditions.requireNonBlank(lotId, "lotId");
            Preconditions.requirePositive(removedHeads, "removedHeads");
            Preconditions.requireNonBlank(reason, "reason");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /** Transferência atômica de cabeças entre dois lotes na mesma data, sem dupla contagem (§7 do AGENTS.md). */
    record AnimalsTransferred(
            String eventId,
            LocalDate effectiveDate,
            String fromLotId,
            String toLotId,
            int transferredHeads,
            EventAuthor author)
            implements HerdEvent {

        /** Valida origem, destino distinto e quantidade transferida. */
        public AnimalsTransferred {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(effectiveDate, "effectiveDate");
            Preconditions.requireNonBlank(fromLotId, "fromLotId");
            Preconditions.requireNonBlank(toLotId, "toLotId");
            if (fromLotId.equals(toLotId)) {
                throw new IllegalArgumentException("fromLotId and toLotId must differ");
            }
            Preconditions.requirePositive(transferredHeads, "transferredHeads");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /** Alteração do estoque/cocho associado a um lote (ex.: troca de produto ou piquete). */
    record LotStockChanged(
            String eventId, LocalDate effectiveDate, String lotId, StockKey newStockKey, EventAuthor author)
            implements HerdEvent {

        /** Valida campos obrigatórios da troca de estoque do lote. */
        public LotStockChanged {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(effectiveDate, "effectiveDate");
            Preconditions.requireNonBlank(lotId, "lotId");
            Preconditions.requireNonNull(newStockKey, "newStockKey");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /** Atualização de peso médio e/ou GMD de um lote existente (ex.: após manejo ou pesagem). */
    record LotWeightUpdated(
            String eventId,
            LocalDate effectiveDate,
            String lotId,
            Mass newAverageWeight,
            Mass newDailyWeightGain,
            EventAuthor author)
            implements HerdEvent {

        /** Valida novos parâmetros zootécnicos do lote. */
        public LotWeightUpdated {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(effectiveDate, "effectiveDate");
            Preconditions.requireNonBlank(lotId, "lotId");
            Preconditions.requireNonNull(newAverageWeight, "newAverageWeight");
            Preconditions.requirePositive(newAverageWeight.grams(), "newAverageWeight");
            Preconditions.requireNonNull(newDailyWeightGain, "newDailyWeightGain");
            Preconditions.requireNonNull(author, "author");
        }
    }
}
