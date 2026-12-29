package com.tratocerto.app.service;

import com.tratocerto.domain.InAppAlertCategory;
import java.time.LocalDate;

/** Item do histórico append-only de ciências de avisos internos sem exposição de entidades JPA. */
public record AlertAcknowledgementHistoryItem(
        Long id,
        String stockAccountId,
        String producerOperationalLabel,
        String productName,
        String troughId,
        InAppAlertCategory alertCategory,
        LocalDate asOfDate,
        String note,
        String formattedTimestampPtBr,
        boolean matchesCurrentCondition) {}
