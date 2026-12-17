package com.tratocerto.domain;

import java.util.Optional;

/**
 * Consumo real medido por conferência física em um intervalo fechado da linha do tempo (§2.4 e §2.5).
 */
public record MeasuredConsumption(
        PillarAvailability availability,
        Mass startingAnchorMass,
        Mass deliveriesInPeriodMass,
        Mass availableMass,
        Optional<Mass> countedMass,
        Optional<Mass> consumedMass,
        Optional<FormattedStock> formattedConsumed,
        Optional<Long> avgGramsPerHeadPerDay,
        Optional<EventAuthor> checkAuthor,
        String explanationPtBr) {

    /** Valida invariantes do bloco de medição física. */
    public MeasuredConsumption {
        Preconditions.requireNonNull(availability, "availability");
        Preconditions.requireNonNull(startingAnchorMass, "startingAnchorMass");
        Preconditions.requireNonNull(deliveriesInPeriodMass, "deliveriesInPeriodMass");
        Preconditions.requireNonNull(availableMass, "availableMass");
        Preconditions.requireNonNull(countedMass, "countedMass");
        Preconditions.requireNonNull(consumedMass, "consumedMass");
        Preconditions.requireNonNull(formattedConsumed, "formattedConsumed");
        Preconditions.requireNonNull(avgGramsPerHeadPerDay, "avgGramsPerHeadPerDay");
        Preconditions.requireNonNull(checkAuthor, "checkAuthor");
        Preconditions.requireNonBlank(explanationPtBr, "explanationPtBr");
    }

    /**
     * Formata o total real medido na unidade comercial ou o estado explícito quando indisponível.
     *
     * @return texto legível sem mascarar ausência de medição
     */
    public String formatConsumedPtBr() {
        if (availability != PillarAvailability.AVAILABLE) {
            return availability.labelPtBr();
        }
        return formattedConsumed.orElseThrow().formatPtBr();
    }

    /**
     * Formata a média real medida por cabeça/dia ou {@code "—"} quando não há medição válida.
     *
     * @return consumo médio diário por cabeça
     */
    public String formatPerHeadPtBr() {
        if (availability != PillarAvailability.AVAILABLE) {
            return "—";
        }
        return MetricPillarConsumption.formatGramsPerHead(avgGramsPerHeadPerDay.orElseThrow()) + "/cab/dia";
    }
}
