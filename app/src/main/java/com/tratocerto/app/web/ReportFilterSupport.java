package com.tratocerto.app.web;

import java.util.Locale;

/** Normalização segura por allow-list de filtros SSR para relatórios comparativos de consumo. */
final class ReportFilterSupport {

    static final String FILTER_ALL = "TODOS";
    static final String FILTER_MEASURED = "MEDIDOS";
    static final String FILTER_INCONSISTENCY = "INCONSISTENCIAS";
    static final String FILTER_OPEN = "EM_ABERTO";
    static final String FILTER_INCOMPLETE = "INCOMPLETOS";

    private ReportFilterSupport() {}

    static String normalizeFilter(String rawFilter) {
        if (rawFilter == null) {
            return FILTER_ALL;
        }
        String candidate = rawFilter.trim().toUpperCase(Locale.ROOT);
        return switch (candidate) {
            case FILTER_MEASURED, FILTER_INCONSISTENCY, FILTER_OPEN, FILTER_INCOMPLETE -> candidate;
            default -> FILTER_ALL;
        };
    }
}
