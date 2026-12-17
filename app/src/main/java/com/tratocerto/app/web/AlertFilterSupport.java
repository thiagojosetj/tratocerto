package com.tratocerto.app.web;

import com.tratocerto.app.service.InAppAlertView;
import com.tratocerto.domain.InAppAlertCategory;
import java.util.List;
import java.util.Locale;

/** Normalização segura por allow-list de filtros SSR de avisos internos. */
final class AlertFilterSupport {

    static final String FILTER_ALL = "TODOS";
    static final String FILTER_REORDER = "REPOSICAO";
    static final String FILTER_INCONSISTENCY = "INCONSISTENCIA";
    static final String FILTER_DATA_PENDING = "PENDENCIAS";

    private AlertFilterSupport() {}

    static String normalizeFilter(String rawFilter) {
        if (rawFilter == null) {
            return FILTER_ALL;
        }
        String candidate = rawFilter.trim().toUpperCase(Locale.ROOT);
        return switch (candidate) {
            case FILTER_REORDER, FILTER_INCONSISTENCY, FILTER_DATA_PENDING -> candidate;
            default -> FILTER_ALL;
        };
    }

    static List<InAppAlertView> applyFilter(List<InAppAlertView> alerts, String normalizedFilter) {
        if (FILTER_ALL.equals(normalizedFilter)) {
            return alerts;
        }
        return alerts.stream()
                .filter(item -> matchesFilter(item.alert().category(), normalizedFilter))
                .toList();
    }

    private static boolean matchesFilter(InAppAlertCategory category, String normalizedFilter) {
        return switch (normalizedFilter) {
            case FILTER_REORDER -> category.isReorderTrigger();
            case FILTER_INCONSISTENCY -> category == InAppAlertCategory.UNRESOLVED_INCONSISTENCY;
            case FILTER_DATA_PENDING -> category == InAppAlertCategory.DATA_PENDING;
            default -> true;
        };
    }
}
