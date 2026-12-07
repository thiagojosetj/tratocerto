package com.tratocerto.app.service;

import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventType;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.StockEventType;
import com.tratocerto.domain.CheckReconciliationResult;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.FormattedStock;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ProjectionResult;
import com.tratocerto.domain.ProjectionStatus;
import com.tratocerto.domain.ReorderAlertLevel;
import com.tratocerto.domain.StockKey;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Utilitários compartilhados de validação, limites operacionais, montagem de eventos de rebanho e formatação de
 * histórico entre as áreas do vendedor e do produtor.
 */
final class OperationalSupport {

    static final int MAX_ID_LENGTH = 64;
    static final int MAX_REASON_LENGTH = 160;
    static final int MAX_DESCRIPTION_LENGTH = 240;
    static final int MAX_HEAD_COUNT = 100_000;
    static final long MAX_ANIMAL_WEIGHT_GRAMS = 2_000_000L;
    static final long MAX_DAILY_WEIGHT_GAIN_GRAMS = 10_000L;
    static final long MAX_FIXED_GRAMS_PER_HEAD = 100_000L;
    static final long MAX_PAST_YEARS = 5L;
    static final long MAX_FUTURE_YEARS = 2L;

    private OperationalSupport() {}

    static void validateOperationalDate(LocalDate date, LocalDate today, String fieldLabel, boolean allowFuture) {
        if (date == null) {
            throw new OperationalValidationException("Informe " + fieldLabel + ".");
        }
        LocalDate minDate = today.minusYears(MAX_PAST_YEARS);
        if (date.isBefore(minDate)) {
            throw new OperationalValidationException(
                    fieldLabel + " não pode ser anterior a " + minDate + " (limite de " + MAX_PAST_YEARS + " anos).");
        }
        if (!allowFuture && date.isAfter(today)) {
            throw new OperationalValidationException(fieldLabel + " não pode ser futura (máximo " + today + ").");
        }
        LocalDate maxFutureDate = today.plusYears(MAX_FUTURE_YEARS);
        if (allowFuture && date.isAfter(maxFutureDate)) {
            throw new OperationalValidationException(fieldLabel + " não pode ultrapassar " + maxFutureDate + ".");
        }
    }

    static long parseBoundedAnimalWeightGrams(String raw, String fieldLabel) {
        long grams = DecimalInputParser.parseKilogramsToGrams(raw, fieldLabel, false);
        if (grams > MAX_ANIMAL_WEIGHT_GRAMS) {
            throw new OperationalValidationException(fieldLabel + " excede o limite operacional suportado (2.000 kg).");
        }
        return grams;
    }

    static long parseBoundedDailyWeightGainGrams(String raw, String fieldLabel) {
        long grams = DecimalInputParser.parseKilogramsToGrams(raw, fieldLabel, true);
        if (grams > MAX_DAILY_WEIGHT_GAIN_GRAMS) {
            throw new OperationalValidationException(
                    fieldLabel + " excede o limite operacional suportado (10 kg/dia).");
        }
        return grams;
    }

    static HerdEvent buildHerdEvent(
            String eventId,
            StockAccountEntity currentAccount,
            LocalDate today,
            EventAuthor author,
            HerdEventType eventType,
            LocalDate effectiveDate,
            String lotIdRaw,
            String targetLotIdRaw,
            String targetStockAccountIdRaw,
            Integer headCount,
            String averageWeightKgRaw,
            String dailyWeightGainKgRaw,
            String reasonRaw,
            StockAccountRepository stockAccountRepository) {
        if (eventType == null) {
            throw new OperationalValidationException("Selecione o tipo de evento de rebanho.");
        }
        validateOperationalDate(effectiveDate, today, "a data efetiva do evento de rebanho", true);
        String lotId = requireBoundedText(lotIdRaw, "Identificador do lote", MAX_ID_LENGTH);
        StockKey stockKey = DomainPersistenceMapper.toStockKey(currentAccount);

        return switch (eventType) {
            case LOT_DECLARED -> {
                int heads = requirePositiveHeads(headCount, "Quantidade de cabeças");
                long avgWeightGrams = parseBoundedAnimalWeightGrams(averageWeightKgRaw, "Peso médio (kg)");
                long gmdGrams = parseBoundedDailyWeightGainGrams(dailyWeightGainKgRaw, "GMD (kg/dia)");
                yield new HerdEvent.LotDeclared(
                        eventId,
                        effectiveDate,
                        lotId,
                        stockKey,
                        heads,
                        Mass.ofGrams(avgWeightGrams),
                        Mass.ofGrams(gmdGrams),
                        author);
            }
            case ANIMALS_ADDED -> {
                int heads = requirePositiveHeads(headCount, "Cabeças adicionadas");
                long avgWeightGrams =
                        parseBoundedAnimalWeightGrams(averageWeightKgRaw, "Peso médio das cabeças adicionadas (kg)");
                yield new HerdEvent.AnimalsAdded(
                        eventId, effectiveDate, lotId, heads, Mass.ofGrams(avgWeightGrams), author);
            }
            case ANIMALS_REMOVED -> {
                int heads = requirePositiveHeads(headCount, "Cabeças removidas");
                String reason = requireBoundedText(reasonRaw, "Motivo da saída", MAX_REASON_LENGTH);
                yield new HerdEvent.AnimalsRemoved(eventId, effectiveDate, lotId, heads, reason, author);
            }
            case ANIMALS_TRANSFERRED -> {
                String targetLotId = requireBoundedText(targetLotIdRaw, "Lote de destino", MAX_ID_LENGTH);
                if (lotId.equals(targetLotId)) {
                    throw new OperationalValidationException("O lote de destino deve ser diferente do lote de origem.");
                }
                int heads = requirePositiveHeads(headCount, "Cabeças transferidas");
                yield new HerdEvent.AnimalsTransferred(eventId, effectiveDate, lotId, targetLotId, heads, author);
            }
            case LOT_STOCK_CHANGED -> {
                String targetAccountId =
                        requireBoundedText(targetStockAccountIdRaw, "Cocho/produto de destino", MAX_ID_LENGTH);
                StockAccountEntity targetAccount = stockAccountRepository
                        .findByIdAndProducerId(targetAccountId, currentAccount.getProducerId())
                        .orElseThrow(ResourceNotFoundException::new);
                yield new HerdEvent.LotStockChanged(
                        eventId, effectiveDate, lotId, DomainPersistenceMapper.toStockKey(targetAccount), author);
            }
            case LOT_WEIGHT_UPDATED -> {
                long avgWeightGrams = parseBoundedAnimalWeightGrams(averageWeightKgRaw, "Novo peso médio (kg)");
                long gmdGrams = parseBoundedDailyWeightGainGrams(dailyWeightGainKgRaw, "Novo GMD (kg/dia)");
                yield new HerdEvent.LotWeightUpdated(
                        eventId, effectiveDate, lotId, Mass.ofGrams(avgWeightGrams), Mass.ofGrams(gmdGrams), author);
            }
        };
    }

    static PhysicalCheckFeedback formatPhysicalCheckFeedback(
            ProjectionResult updated, LocalDate checkDate, long countedGrams, PackagingUnit unit) {
        if (updated.status() == ProjectionStatus.UNRESOLVED_INCONSISTENCY) {
            String msg = "Conferência física registrada, mas gerou inconsistência pendente de resolução: "
                    + updated.basis()
                            .lastReconciliation()
                            .map(CheckReconciliationResult::explanationPtBr)
                            .orElse(updated.summaryNotePtBr());
            return new PhysicalCheckFeedback(msg, true);
        }
        String msg = updated.basis()
                .lastReconciliation()
                .filter(rec -> rec.checkDate().equals(checkDate))
                .map(rec -> "Conferência física registrada. " + rec.explanationPtBr())
                .orElse("Conferência física registrada para "
                        + FormattedStock.from(Mass.ofGrams(countedGrams), unit).formatPtBr()
                        + ".");
        return new PhysicalCheckFeedback(msg, false);
    }

    static String stockEventTypeLabelPtBr(StockEventType eventType) {
        return switch (eventType) {
            case PURCHASE_ORDERED -> "Compra registrada (não soma saldo)";
            case STOCK_DELIVERED -> "Entrega física recebida";
            case PHYSICAL_INVENTORY_CHECK -> "Conferência física";
        };
    }

    static String herdEventTypeLabelPtBr(HerdEventType eventType) {
        return switch (eventType) {
            case LOT_DECLARED -> "Declaração de lote";
            case ANIMALS_ADDED -> "Entrada de animais";
            case ANIMALS_REMOVED -> "Saída de animais";
            case ANIMALS_TRANSFERRED -> "Transferência entre lotes";
            case LOT_STOCK_CHANGED -> "Troca de cocho/produto";
            case LOT_WEIGHT_UPDATED -> "Atualização de peso/GMD";
        };
    }

    static String describeHerdEvent(
            HerdEventEntity entity,
            Map<String, StockAccountEntity> accountsById,
            Map<String, ProductEntity> productsById) {
        return switch (entity.getEventType()) {
            case LOT_DECLARED ->
                "Lote "
                        + entity.getLotId()
                        + ": "
                        + entity.getHeadCount()
                        + " cab., peso médio "
                        + DecimalInputParser.formatGramsAsKgPtBr(entity.getAverageWeightGrams())
                        + " kg, GMD "
                        + DecimalInputParser.formatGramsAsKgPtBr(entity.getDailyWeightGainGrams())
                        + " kg/dia";
            case ANIMALS_ADDED ->
                "Lote "
                        + entity.getLotId()
                        + ": +"
                        + entity.getHeadCount()
                        + " cab. (peso médio "
                        + DecimalInputParser.formatGramsAsKgPtBr(entity.getAverageWeightGrams())
                        + " kg)";
            case ANIMALS_REMOVED ->
                "Lote " + entity.getLotId() + ": -" + entity.getHeadCount() + " cab. (" + entity.getReason() + ")";
            case ANIMALS_TRANSFERRED ->
                entity.getHeadCount() + " cab. de " + entity.getLotId() + " para " + entity.getTargetLotId();
            case LOT_STOCK_CHANGED -> {
                StockAccountEntity target = accountsById.get(entity.getStockAccountId());
                String targetLabel = target == null
                        ? entity.getStockAccountId()
                        : (productsById.containsKey(target.getProductId())
                                        ? productsById
                                                .get(target.getProductId())
                                                .getName()
                                        : target.getProductId())
                                + " ("
                                + target.getTroughId()
                                + ")";
                yield "Lote " + entity.getLotId() + " movido para " + targetLabel;
            }
            case LOT_WEIGHT_UPDATED ->
                "Lote "
                        + entity.getLotId()
                        + ": peso "
                        + DecimalInputParser.formatGramsAsKgPtBr(entity.getAverageWeightGrams())
                        + " kg, GMD "
                        + DecimalInputParser.formatGramsAsKgPtBr(entity.getDailyWeightGainGrams())
                        + " kg/dia";
        };
    }

    static String findAccountIdByKey(Map<String, StockKey> stockKeysByAccountId, StockKey targetKey) {
        for (Map.Entry<String, StockKey> entry : stockKeysByAccountId.entrySet()) {
            if (entry.getValue().equals(targetKey)) {
                return entry.getKey();
            }
        }
        return null;
    }

    static String formatMonthDay(int month, int day) {
        return String.format("%02d/%02d", day, month);
    }

    static int requirePositiveHeads(Integer heads, String fieldLabel) {
        if (heads == null || heads <= 0) {
            throw new OperationalValidationException(fieldLabel + " deve ser maior que zero.");
        }
        if (heads > MAX_HEAD_COUNT) {
            throw new OperationalValidationException(
                    fieldLabel + " excede o limite operacional suportado (" + MAX_HEAD_COUNT + ").");
        }
        return heads;
    }

    static String requireBoundedText(String raw, String fieldLabel, int maxLength) {
        if (raw == null) {
            throw new OperationalValidationException("Informe " + fieldLabel + ".");
        }
        String sanitized = raw.replaceAll("[\\p{Cntrl}]+", " ").trim();
        if (sanitized.isEmpty()) {
            throw new OperationalValidationException("Informe " + fieldLabel + ".");
        }
        if (sanitized.length() > maxLength) {
            throw new OperationalValidationException(fieldLabel + " deve ter no máximo " + maxLength + " caracteres.");
        }
        return sanitized;
    }

    static String parseOptionalBoundedText(String raw, String fieldLabel, int maxLength) {
        if (raw == null) {
            return null;
        }
        String sanitized = raw.replaceAll("[\\p{Cntrl}]+", " ").trim();
        if (sanitized.isEmpty()) {
            return null;
        }
        if (sanitized.length() > maxLength) {
            throw new OperationalValidationException(fieldLabel + " deve ter no máximo " + maxLength + " caracteres.");
        }
        return sanitized;
    }

    static String translateHerdError(String message) {
        if (message == null) {
            return "Evento de rebanho inconsistente com a linha do tempo.";
        }
        if (message.contains("already active")) {
            return "Já existe um lote ativo com este identificador na linha do tempo.";
        }
        if (message.contains("unknown or inactive lotId")) {
            return "Lote não encontrado ou inativo nesta data na linha do tempo do produtor.";
        }
        if (message.contains("cannot remove more animals")) {
            return "Não é possível remover mais cabeças do que o lote possui na data informada.";
        }
        if (message.contains("cannot transfer more animals")) {
            return "Não é possível transferir mais cabeças do que o lote de origem possui na data informada.";
        }
        if (message.contains("fromLotId and toLotId must differ")) {
            return "O lote de origem e o lote de destino devem ser diferentes.";
        }
        return "Evento de rebanho inválido para a linha do tempo atual.";
    }

    static String primaryLotId(HerdEvent event) {
        return switch (event) {
            case HerdEvent.LotDeclared e -> e.lotId();
            case HerdEvent.AnimalsAdded e -> e.lotId();
            case HerdEvent.AnimalsRemoved e -> e.lotId();
            case HerdEvent.AnimalsTransferred e -> e.fromLotId();
            case HerdEvent.LotStockChanged e -> e.lotId();
            case HerdEvent.LotWeightUpdated e -> e.lotId();
        };
    }

    /** Contagem consolidada por nível de alerta para painéis do vendedor e do produtor. */
    record AlertCounts(int depleted, int reorderNow, int attention, int ok) {

        static AlertCounts from(List<StockProjectionView> views) {
            int depleted = 0;
            int reorderNow = 0;
            int attention = 0;
            int ok = 0;
            for (StockProjectionView view : views) {
                ReorderAlertLevel level = view.result().alertLevel();
                if (level == ReorderAlertLevel.DEPLETED) {
                    depleted++;
                } else if (level == ReorderAlertLevel.REORDER_NOW) {
                    reorderNow++;
                } else if (level == ReorderAlertLevel.ATTENTION_REQUIRED) {
                    attention++;
                } else {
                    ok++;
                }
            }
            return new AlertCounts(depleted, reorderNow, attention, ok);
        }
    }
}
