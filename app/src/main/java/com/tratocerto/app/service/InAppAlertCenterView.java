package com.tratocerto.app.service;

import java.time.LocalDate;
import java.util.List;

/** Visão consolidada da central de avisos internos para vendedor ou produtor. */
public record InAppAlertCenterView(
        LocalDate today,
        String producerOperationalLabel,
        Boolean sellerVisibilityGranted,
        int totalActiveCount,
        int pendingCount,
        int acknowledgedCount,
        int depletedCount,
        int reorderNowCount,
        int inconsistencyCount,
        int dataPendingCount,
        List<InAppAlertView> pendingAlerts,
        List<InAppAlertView> acknowledgedAlerts,
        List<AlertAcknowledgementHistoryItem> recentAcknowledgements) {}
