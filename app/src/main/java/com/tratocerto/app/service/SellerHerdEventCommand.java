package com.tratocerto.app.service;

import com.tratocerto.app.persistence.HerdEventType;
import java.time.LocalDate;

/** Comando estruturado para registro de eventos de rebanho pelo vendedor (autoria {@code SELLER}). */
public record SellerHerdEventCommand(
        HerdEventType eventType,
        LocalDate effectiveDate,
        String lotId,
        String targetLotId,
        String targetStockAccountId,
        Integer headCount,
        String averageWeightKgRaw,
        String dailyWeightGainKgRaw,
        String reason) {}
